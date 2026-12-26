package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.CompletionItem;
import net.thevpc.nlsp.api.CompletionSupport;
import net.thevpc.nlsp.api.Diagnostic;
import net.thevpc.nlsp.api.DiagnosticSeverity;
import net.thevpc.nlsp.api.FormatSupport;
import net.thevpc.nlsp.api.Hover;
import net.thevpc.nlsp.api.HoverSupport;
import net.thevpc.nlsp.api.Position;
import net.thevpc.nlsp.api.Range;
import net.thevpc.nlsp.api.TextDocument;
import net.thevpc.nuts.artifact.NDependency;
import net.thevpc.nuts.artifact.NDescriptorFlag;
import net.thevpc.nuts.artifact.NId;
import net.thevpc.nuts.elem.NArrayElement;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;
import net.thevpc.nuts.elem.NObjectElement;
import net.thevpc.nuts.elem.NPairElement;
import net.thevpc.nuts.elem.NNamedElement;
import net.thevpc.nuts.runtime.standalone.format.tson.parser.NElementTokenImpl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Nuts {@code .nuts} descriptor support: schema validation plus completion and hover
 * on top of the TSON syntax support.
 */
public class NutsDescriptorSupport implements FormatSupport, CompletionSupport, HoverSupport {

    @Override
    public List<String> languageIds() {
        return List.of("nuts");
    }

    @Override
    public List<String> filePatterns() {
        return List.of("*.nuts");
    }

    @Override
    public String displayName() {
        return "Nuts descriptor";
    }

    @Override
    public List<Diagnostic> diagnose(TextDocument document) {
        String text = document.text();
        if (text == null || text.isBlank()) {
            return Collections.emptyList();
        }
        NElement parsed;
        try {
            parsed = NElementReader.ofTson().read(text);
        } catch (Throwable error) {
            // TSON syntax diagnostics are handled by TsonFormatSupport.
            return Collections.emptyList();
        }
        if (parsed == null) {
            return Collections.emptyList();
        }
        if (parsed.isErrorTree() || !parsed.treeDiagnostics().isEmpty()) {
            return Collections.emptyList();
        }
        if (!parsed.isObject()) {
            Range range = document.range(0, Math.min(1, document.length()));
            return List.of(new Diagnostic(range, DiagnosticSeverity.ERROR, "E_DESCRIPTOR_ROOT",
                    "nlsp-nuts", "descriptor root must be an object"));
        }
        NObjectElement root = parsed.asObject().orNull();
        if (root == null) {
            return Collections.emptyList();
        }
        DescriptorSourceMap.Node source = DescriptorSourceMap.parse(text);
        Validator validator = new Validator(document, source);
        validator.validateRoot(root, source);
        return validator.diagnostics;
    }

    @Override
    public List<CompletionItem> complete(TextDocument document, Position position) {
        String text = document.text();
        int offset = document.offsetAt(position);
        String prefix = wordPrefix(text, offset);
        String context = contextAt(text, offset);
        return DescriptorVocabulary.complete(context, prefix);
    }

    @Override
    public Hover hover(TextDocument document, Position position) {
        String text = document.text();
        int offset = document.offsetAt(position);
        String word = wordAt(text, offset);
        if (word.isEmpty()) {
            return null;
        }
        String doc = DescriptorVocabulary.documentation(word);
        if (doc == null) {
            return null;
        }
        return new Hover("**" + word + "** — " + doc, wordRange(document, offset));
    }

    private static final class Validator {
        final TextDocument document;
        final DescriptorSourceMap.Node rootSource;
        final List<Diagnostic> diagnostics = new ArrayList<>();

        Validator(TextDocument document, DescriptorSourceMap.Node rootSource) {
            this.document = document;
            this.rootSource = rootSource;
        }

        void validateRoot(NObjectElement root, DescriptorSourceMap.Node source) {
            Set<String> seen = new HashSet<>();
            int index = 0;
            for (NElement member : root.children()) {
                String name = nameOf(member);
                NElement value = valueOf(member);
                DescriptorSourceMap.Node src = source == null ? null : source.childAt(index);
                if (name == null) {
                    error("E_DESCRIPTOR_NAME", "descriptor member has no name", keyRange(src, document), null);
                } else {
                    if (!seen.add(name)) {
                        error("E_DUP_KEY", "descriptor member '" + name + "' is given more than once",
                                keyRange(src, document), null);
                    }
                    if (!DescriptorVocabulary.TOP_KEYS.contains(name)) {
                        error("E_UNKNOWN_PROPERTY", "unknown descriptor property '" + name + "'",
                                keyRange(src, document), null);
                    } else {
                        validateTopField(name, value, src);
                    }
                }
                index++;
            }
            if (!seen.contains("id")) {
                Range range = rootSource != null && rootSource.start >= 0
                        ? clamp(rootSource.start, rootSource.end)
                        : document.range(0, Math.min(1, document.length()));
                error("E_MISSING_ID", "descriptor must declare an 'id'", range, null);
            }
        }

        private void validateTopField(String name, NElement value, DescriptorSourceMap.Node src) {
            switch (name) {
                case "id" -> {
                    String s = expectString(name, value, src);
                    if (s != null) {
                        NId id = NId.get(s).orNull();
                        if (id == null || id.artifactId() == null || id.artifactId().isBlank()
                                || id.groupId() == null || id.groupId().isBlank()
                                || id.version() == null || id.version().isBlank()) {
                            error("E_INVALID_ID",
                                    "invalid descriptor id '" + s + "': expected groupId:artifactId#version",
                                    valueRange(src, document), null);
                        }
                    }
                }
                case "name", "genericName", "description", "idType", "packaging", "solver" -> {
                    String s = expectString(name, value, src);
                    if (s != null && (name.equals("packaging") || name.equals("solver")) && s.isBlank()) {
                        error("E_TYPE", "'" + name + "' must not be blank", valueRange(src, document), null);
                    }
                }
                case "blank", "executable", "nutsApplication", "platformApplication", "noContent" -> {
                    if (value.asBooleanValue().orNull() == null) {
                        error("E_TYPE", "'" + name + "' must be a boolean", valueRange(src, document), null);
                    }
                }
                case "parents" -> validateIdArray(name, value, src);
                case "dependencies", "standardDependencies" -> validateDependencyArray(name, value, src);
                case "flags" -> validateFlags(value, src);
                case "icons", "categories" -> validateStringArray(name, value, src, false);
                case "properties" -> validateProperties(value, src);
                case "condition" -> validateCondition(value, src);
                case "executor", "installer" -> validateArtifactCall(name, value, src);
                case "locations" -> validateLocations(value, src);
                case "contributors", "developers" -> validateContributorArray(name, value, src);
                case "licenses" -> validateLicenseArray(value, src);
                case "mailingLists" -> validateMailingListArray(value, src);
                case "organization" -> validateOrganization(value, src);
                default -> {
                    // allowed compatibility key already checked
                }
            }
        }

        private String expectString(String name, NElement value, DescriptorSourceMap.Node src) {
            String s = stringValue(value);
            if (s == null) {
                error("E_TYPE", "'" + name + "' must be a string", valueRange(src, document), null);
            }
            return s;
        }

        private void validateStringArray(String name, NElement value, DescriptorSourceMap.Node src,
                                         boolean nonBlank) {
            NArrayElement arr = value.asArray().orNull();
            if (arr == null) {
                error("E_TYPE", "'" + name + "' must be an array of strings", valueRange(src, document), null);
                return;
            }
            int i = 0;
            for (NElement item : arr.children()) {
                DescriptorSourceMap.Node itemSrc = arrayChild(src, i);
                String s = stringValue(item);
                if (s == null) {
                    error("E_TYPE", "'" + name + "[" + i + "]' must be a string",
                            valueRange(itemSrc, src, document), null);
                } else if (nonBlank && s.isBlank()) {
                    error("E_TYPE", "'" + name + "[" + i + "]' must not be blank",
                            valueRange(itemSrc, src, document), null);
                }
                i++;
            }
        }

        private void validateIdArray(String name, NElement value, DescriptorSourceMap.Node src) {
            NArrayElement arr = value.asArray().orNull();
            if (arr == null) {
                error("E_TYPE", "'" + name + "' must be an array of identifiers", valueRange(src, document), null);
                return;
            }
            int i = 0;
            for (NElement item : arr.children()) {
                DescriptorSourceMap.Node itemSrc = arrayChild(src, i);
                String s = stringValue(item);
                if (s == null) {
                    error("E_TYPE", "'" + name + "[" + i + "]' must be a string",
                            valueRange(itemSrc, src, document), null);
                } else if (NId.get(s).isError() || NId.get(s).orNull() == null) {
                    error("E_INVALID_ID", "invalid identifier '" + s + "' in '" + name + "'",
                            valueRange(itemSrc, src, document), null);
                }
                i++;
            }
        }

        private void validateDependencyArray(String name, NElement value, DescriptorSourceMap.Node src) {
            NArrayElement arr = value.asArray().orNull();
            if (arr == null) {
                error("E_TYPE", "'" + name + "' must be an array of dependency strings",
                        valueRange(src, document), null);
                return;
            }
            int i = 0;
            for (NElement item : arr.children()) {
                DescriptorSourceMap.Node itemSrc = arrayChild(src, i);
                String s = stringValue(item);
                if (s == null) {
                    error("E_TYPE", "'" + name + "[" + i + "]' must be a string",
                            valueRange(itemSrc, src, document), null);
                } else if (NDependency.get(s).isError() || NDependency.get(s).orNull() == null) {
                    error("E_INVALID_DEPENDENCY",
                            "invalid dependency '" + s + "': expected groupId:artifactId#version?scope=...",
                            valueRange(itemSrc, src, document), null);
                }
                i++;
            }
        }

        private void validateFlags(NElement value, DescriptorSourceMap.Node src) {
            NArrayElement arr = value.asArray().orNull();
            if (arr == null) {
                error("E_TYPE", "'flags' must be an array of strings", valueRange(src, document), null);
                return;
            }
            int i = 0;
            for (NElement item : arr.children()) {
                DescriptorSourceMap.Node itemSrc = arrayChild(src, i);
                String s = stringValue(item);
                if (s == null) {
                    error("E_TYPE", "'flags[" + i + "]' must be a string",
                            valueRange(itemSrc, src, document), null);
                } else if (NDescriptorFlag.parse(s).orNull() == null
                        && NDescriptorFlag.parse(s).isError()) {
                    error("E_INVALID_FLAG", "unknown descriptor flag '" + s
                                    + "': expected exec, nuts-app, platform-app, term or gui",
                            valueRange(itemSrc, src, document), null);
                } else if (NDescriptorFlag.parse(s).orNull() == null) {
                    error("E_INVALID_FLAG", "unknown descriptor flag '" + s
                                    + "': expected exec, nuts-app, platform-app, term or gui",
                            valueRange(itemSrc, src, document), null);
                }
                i++;
            }
        }

        private void validateProperties(NElement value, DescriptorSourceMap.Node src) {
            NArrayElement arr = value.asArray().orNull();
            if (arr == null) {
                error("E_TYPE", "'properties' must be an array of property objects",
                        valueRange(src, document), null);
                return;
            }
            int i = 0;
            for (NElement item : arr.children()) {
                DescriptorSourceMap.Node itemSrc = arrayChild(src, i);
                NObjectElement obj = item.asObject().orNull();
                if (obj == null) {
                    error("E_TYPE", "'properties[" + i + "]' must be an object",
                            valueRange(itemSrc, src, document), null);
                    i++;
                    continue;
                }
                validatePropertyObject(obj, itemSrc);
                i++;
            }
        }

        private void validatePropertyObject(NObjectElement obj, DescriptorSourceMap.Node src) {
            Set<String> seen = new HashSet<>();
            int i = 0;
            for (NElement member : obj.children()) {
                String name = nameOf(member);
                NElement value = valueOf(member);
                DescriptorSourceMap.Node memberSrc = src == null ? null : src.childAt(i);
                if (name == null) {
                    error("E_DESCRIPTOR_NAME", "descriptor property member has no name",
                            keyRange(memberSrc, document), null);
                } else {
                    if (!seen.add(name)) {
                        error("E_DUP_KEY", "descriptor property member '" + name + "' is given more than once",
                                keyRange(memberSrc, document), null);
                    }
                    if (!DescriptorVocabulary.PROPERTY_KEYS.contains(name)) {
                        error("E_UNKNOWN_PROPERTY", "unknown descriptor property field '" + name + "'",
                                keyRange(memberSrc, document), null);
                    } else if (name.equals("name")) {
                        String s = stringValue(value);
                        if (s == null || s.isBlank()) {
                            error("E_TYPE", "property 'name' must be a non-blank string",
                                    valueRange(memberSrc, document), null);
                        }
                    } else if (name.equals("value")) {
                        if (value == null) {
                            error("E_TYPE", "property 'value' must not be empty",
                                    valueRange(memberSrc, document), null);
                        }
                    } else if (name.equals("condition")) {
                        validateCondition(value, memberSrc);
                    } else if (name.equals("blank") && value.asBooleanValue().orNull() == null) {
                        error("E_TYPE", "'blank' must be a boolean",
                                valueRange(memberSrc, document), null);
                    }
                }
                i++;
            }
            if (!seen.contains("name")) {
                Range range = src != null && src.start >= 0 ? clamp(src.start, src.end)
                        : document.range(0, Math.min(1, document.length()));
                error("E_MISSING_PROPERTY", "descriptor property must declare a 'name'", range, null);
            }
            if (!seen.contains("value")) {
                Range range = src != null && src.start >= 0 ? clamp(src.start, src.end)
                        : document.range(0, Math.min(1, document.length()));
                error("E_MISSING_PROPERTY", "descriptor property must declare a 'value'", range, null);
            }
        }

        private void validateCondition(NElement value, DescriptorSourceMap.Node src) {
            NObjectElement obj = value.asObject().orNull();
            if (obj == null) {
                error("E_TYPE", "'condition' must be an object", valueRange(src, document), null);
                return;
            }
            Set<String> seen = new HashSet<>();
            int i = 0;
            for (NElement member : obj.children()) {
                String name = nameOf(member);
                NElement v = valueOf(member);
                DescriptorSourceMap.Node memberSrc = src == null ? null : src.childAt(i);
                if (name == null) {
                    error("E_DESCRIPTOR_NAME", "condition member has no name",
                            keyRange(memberSrc, document), null);
                } else {
                    if (!seen.add(name)) {
                        error("E_DUP_KEY", "condition member '" + name + "' is given more than once",
                                keyRange(memberSrc, document), null);
                    }
                    if (!DescriptorVocabulary.CONDITION_KEYS.contains(name)) {
                        error("E_UNKNOWN_PROPERTY", "unknown condition property '" + name + "'",
                                keyRange(memberSrc, document), null);
                    } else if (name.equals("profiles") || name.equals("arch") || name.equals("os")
                            || name.equals("osDist") || name.equals("platform")
                            || name.equals("desktopEnvironment")) {
                        validateStringArray("condition." + name, v, memberSrc, false);
                    } else if (name.equals("platformPreference")) {
                        if (stringValue(v) == null) {
                            error("E_TYPE", "'condition.platformPreference' must be a string",
                                    valueRange(memberSrc, document), null);
                        }
                    } else if (name.equals("properties")) {
                        if (v.asObject().orNull() == null && v.asArray().orNull() == null) {
                            error("E_TYPE", "'condition.properties' must be an object or array",
                                    valueRange(memberSrc, document), null);
                        }
                    } else if (name.equals("blank") && v.asBooleanValue().orNull() == null) {
                        error("E_TYPE", "'condition.blank' must be a boolean",
                                valueRange(memberSrc, document), null);
                    }
                }
                i++;
            }
        }

        private void validateArtifactCall(String field, NElement value, DescriptorSourceMap.Node src) {
            NObjectElement obj = value.asObject().orNull();
            if (obj == null) {
                error("E_TYPE", "'" + field + "' must be an object", valueRange(src, document), null);
                return;
            }
            validateFields(field, obj, src, DescriptorVocabulary.ARTIFACT_CALL_KEYS, (name, v, memberSrc) -> {
                switch (name) {
                    case "id" -> {
                        String s = stringValue(v);
                        if (s == null || NId.get(s).isError() || NId.get(s).orNull() == null) {
                            error("E_INVALID_ID", "invalid " + field + ".id", valueRange(memberSrc, document), null);
                        }
                    }
                    case "arguments" -> validateStringArray(field + ".arguments", v, memberSrc, false);
                    case "scriptName", "scriptContent" -> {
                        if (stringValue(v) == null) {
                            error("E_TYPE", "'" + field + "." + name + "' must be a string",
                                    valueRange(memberSrc, document), null);
                        }
                    }
                    case "blank" -> {
                        if (v.asBooleanValue().orNull() == null) {
                            error("E_TYPE", "'" + field + ".blank' must be a boolean",
                                    valueRange(memberSrc, document), null);
                        }
                    }
                    default -> {
                    }
                }
            });
        }

        private void validateLocations(NElement value, DescriptorSourceMap.Node src) {
            NArrayElement arr = value.asArray().orNull();
            if (arr == null) {
                error("E_TYPE", "'locations' must be an array", valueRange(src, document), null);
                return;
            }
            int i = 0;
            for (NElement item : arr.children()) {
                DescriptorSourceMap.Node itemSrc = arrayChild(src, i);
                if (stringValue(item) != null) {
                    i++;
                    continue;
                }
                NObjectElement obj = item.asObject().orNull();
                if (obj == null) {
                    error("E_TYPE", "'locations[" + i + "]' must be a string or object",
                            valueRange(itemSrc, src, document), null);
                } else {
                    validateFields("location", obj, itemSrc, DescriptorVocabulary.LOCATION_KEYS,
                            (name, v, memberSrc) -> {
                                if (name.equals("blank")) {
                                    if (v.asBooleanValue().orNull() == null) {
                                        error("E_TYPE", "'location.blank' must be a boolean",
                                                valueRange(memberSrc, document), null);
                                    }
                                } else if (stringValue(v) == null) {
                                    error("E_TYPE", "'location." + name + "' must be a string",
                                            valueRange(memberSrc, document), null);
                                }
                            });
                }
                i++;
            }
        }

        private void validateContributorArray(String field, NElement value, DescriptorSourceMap.Node src) {
            NArrayElement arr = value.asArray().orNull();
            if (arr == null) {
                error("E_TYPE", "'" + field + "' must be an array of objects", valueRange(src, document), null);
                return;
            }
            int i = 0;
            for (NElement item : arr.children()) {
                DescriptorSourceMap.Node itemSrc = arrayChild(src, i);
                NObjectElement obj = item.asObject().orNull();
                if (obj == null) {
                    error("E_TYPE", "'" + field + "[" + i + "]' must be an object",
                            valueRange(itemSrc, src, document), null);
                    i++;
                    continue;
                }
                validateFields(field + "[" + i + "]", obj, itemSrc,
                        DescriptorVocabulary.CONTRIBUTOR_KEYS, (name, v, memberSrc) -> {
                            switch (name) {
                                case "roles", "icons" -> validateStringArray(
                                        field + "." + name, v, memberSrc, false);
                                case "properties" -> {
                                    if (v.asObject().orNull() == null) {
                                        error("E_TYPE", "'" + field + ".properties' must be an object",
                                                valueRange(memberSrc, document), null);
                                    }
                                }
                                case "organization" -> validateOrganization(v, memberSrc);
                                case "blank" -> {
                                    if (v.asBooleanValue().orNull() == null) {
                                        error("E_TYPE", "'" + field + ".blank' must be a boolean",
                                                valueRange(memberSrc, document), null);
                                    }
                                }
                                default -> {
                                    if (stringValue(v) == null) {
                                        error("E_TYPE", "'" + field + "." + name + "' must be a string",
                                                valueRange(memberSrc, document), null);
                                    }
                                }
                            }
                        });
                i++;
            }
        }

        private void validateLicenseArray(NElement value, DescriptorSourceMap.Node src) {
            NArrayElement arr = value.asArray().orNull();
            if (arr == null) {
                error("E_TYPE", "'licenses' must be an array of objects", valueRange(src, document), null);
                return;
            }
            int i = 0;
            for (NElement item : arr.children()) {
                DescriptorSourceMap.Node itemSrc = arrayChild(src, i);
                NObjectElement obj = item.asObject().orNull();
                if (obj == null) {
                    error("E_TYPE", "'licenses[" + i + "]' must be an object",
                            valueRange(itemSrc, src, document), null);
                    i++;
                    continue;
                }
                validateFields("licenses[" + i + "]", obj, itemSrc, DescriptorVocabulary.LICENSE_KEYS,
                        (name, v, memberSrc) -> {
                            if (name.equals("properties")) {
                                if (v.asObject().orNull() == null) {
                                    error("E_TYPE", "'license.properties' must be an object",
                                            valueRange(memberSrc, document), null);
                                }
                            } else if (name.equals("blank")) {
                                if (v.asBooleanValue().orNull() == null) {
                                    error("E_TYPE", "'license.blank' must be a boolean",
                                            valueRange(memberSrc, document), null);
                                }
                            } else if (stringValue(v) == null) {
                                error("E_TYPE", "'license." + name + "' must be a string",
                                        valueRange(memberSrc, document), null);
                            }
                        });
                i++;
            }
        }

        private void validateMailingListArray(NElement value, DescriptorSourceMap.Node src) {
            NArrayElement arr = value.asArray().orNull();
            if (arr == null) {
                error("E_TYPE", "'mailingLists' must be an array of objects", valueRange(src, document), null);
                return;
            }
            int i = 0;
            for (NElement item : arr.children()) {
                DescriptorSourceMap.Node itemSrc = arrayChild(src, i);
                NObjectElement obj = item.asObject().orNull();
                if (obj == null) {
                    error("E_TYPE", "'mailingLists[" + i + "]' must be an object",
                            valueRange(itemSrc, src, document), null);
                    i++;
                    continue;
                }
                validateFields("mailingLists[" + i + "]", obj, itemSrc,
                        DescriptorVocabulary.MAILING_LIST_KEYS, (name, v, memberSrc) -> {
                            if (name.equals("otherArchives")) {
                                validateStringArray("mailingList.otherArchives", v, memberSrc, false);
                            } else if (name.equals("properties")) {
                                if (v.asObject().orNull() == null) {
                                    error("E_TYPE", "'mailingList.properties' must be an object",
                                            valueRange(memberSrc, document), null);
                                }
                            } else if (name.equals("blank")) {
                                if (v.asBooleanValue().orNull() == null) {
                                    error("E_TYPE", "'mailingList.blank' must be a boolean",
                                            valueRange(memberSrc, document), null);
                                }
                            } else if (stringValue(v) == null) {
                                error("E_TYPE", "'mailingList." + name + "' must be a string",
                                        valueRange(memberSrc, document), null);
                            }
                        });
                i++;
            }
        }

        private void validateOrganization(NElement value, DescriptorSourceMap.Node src) {
            NObjectElement obj = value.asObject().orNull();
            if (obj == null) {
                error("E_TYPE", "'organization' must be an object", valueRange(src, document), null);
                return;
            }
            validateFields("organization", obj, src, DescriptorVocabulary.ORGANIZATION_KEYS,
                    (name, v, memberSrc) -> {
                        if (name.equals("properties")) {
                            if (v.asObject().orNull() == null) {
                                error("E_TYPE", "'organization.properties' must be an object",
                                        valueRange(memberSrc, document), null);
                            }
                        } else if (name.equals("blank")) {
                            if (v.asBooleanValue().orNull() == null) {
                                error("E_TYPE", "'organization.blank' must be a boolean",
                                        valueRange(memberSrc, document), null);
                            }
                        } else if (stringValue(v) == null) {
                            error("E_TYPE", "'organization." + name + "' must be a string",
                                    valueRange(memberSrc, document), null);
                        }
                    });
        }

        private void validateFields(String context, NObjectElement obj, DescriptorSourceMap.Node src,
                                    Set<String> allowed, FieldHandler handler) {
            Set<String> seen = new HashSet<>();
            int i = 0;
            for (NElement member : obj.children()) {
                String name = nameOf(member);
                NElement value = valueOf(member);
                DescriptorSourceMap.Node memberSrc = src == null ? null : src.childAt(i);
                if (name == null) {
                    error("E_DESCRIPTOR_NAME", context + " member has no name",
                            keyRange(memberSrc, document), null);
                } else {
                    if (!seen.add(name)) {
                        error("E_DUP_KEY", context + " member '" + name + "' is given more than once",
                                keyRange(memberSrc, document), null);
                    }
                    if (!allowed.contains(name)) {
                        error("E_UNKNOWN_PROPERTY", "unknown " + context + " field '" + name + "'",
                                keyRange(memberSrc, document), null);
                    } else {
                        handler.handle(name, value, memberSrc);
                    }
                }
                i++;
            }
        }

        private DescriptorSourceMap.Node arrayChild(DescriptorSourceMap.Node arraySource, int index) {
            return arraySource == null ? null : arraySource.childByIndex(index);
        }

        private void error(String code, String message, Range range, Throwable error) {
            String msg = message;
            if (msg == null || msg.isBlank()) {
                msg = error == null ? code : String.valueOf(error);
            }
            diagnostics.add(new Diagnostic(range, DiagnosticSeverity.ERROR, code, "nlsp-nuts", msg));
        }

        private Range keyRange(DescriptorSourceMap.Node src, TextDocument document) {
            if (src != null && src.keyStart >= 0) {
                return clamp(src.keyStart, src.keyEnd);
            }
            if (rootSource != null && rootSource.start >= 0) {
                return clamp(rootSource.start, rootSource.end);
            }
            return document.range(0, Math.min(1, document.length()));
        }

        private Range valueRange(DescriptorSourceMap.Node src, DescriptorSourceMap.Node fallback,
                                 TextDocument document) {
            if (src != null && src.start >= 0) {
                return clamp(src.start, src.end);
            }
            if (fallback != null && fallback.start >= 0) {
                return clamp(fallback.start, fallback.end);
            }
            return document.range(0, Math.min(1, document.length()));
        }

        private Range valueRange(DescriptorSourceMap.Node src, TextDocument document) {
            return valueRange(src, null, document);
        }

        private Range clamp(int start, int end) {
            int len = document.length();
            int s = Math.max(0, Math.min(start, len));
            int e = Math.max(s, Math.min(end, len));
            if (e <= s) {
                e = Math.min(len, s + 1);
                if (e <= s) {
                    return document.range(0, 0);
                }
            }
            return document.range(s, e);
        }
    }

    private interface FieldHandler {
        void handle(String name, NElement value, DescriptorSourceMap.Node memberSrc);
    }

    private static String nameOf(NElement element) {
        if (element == null) {
            return null;
        }
        NPairElement pair = element.asPair().orNull();
        if (pair != null) {
            return stringValue(pair.key());
        }
        NNamedElement named = element.asNamed().orNull();
        if (named != null) {
            return named.name().orNull();
        }
        return null;
    }

    private static NElement valueOf(NElement element) {
        if (element == null) {
            return null;
        }
        NPairElement pair = element.asPair().orNull();
        if (pair != null) {
            return pair.value();
        }
        return element;
    }

    private static String stringValue(NElement element) {
        if (element == null) {
            return null;
        }
        if (!element.type().isAnyStringOrName()) {
            return null;
        }
        String s = element.asStringValue().orNull();
        if (s != null) {
            return s;
        }
        return String.valueOf(element);
    }

    private static String contextAt(String text, int offset) {
        List<NElementTokenImpl> tokens = DescriptorSourceMap.tokens(text);
        java.util.Deque<Frame> stack = new java.util.ArrayDeque<>();
        for (int i = 0; i < tokens.size(); i++) {
            NElementTokenImpl token = tokens.get(i);
            if (token.startOffset() >= offset) {
                break;
            }
            String type = token.type().name();
            if (type.equals("LBRACE") || type.equals("LBRACK") || type.equals("LPAREN")) {
                String key = (type.equals("LPAREN")) ? "" : keyForOpen(tokens, i);
                stack.addLast(new Frame(type, key));
            } else if (type.equals("RBRACE") || type.equals("RBRACK") || type.equals("RPAREN")) {
                String open = switch (type) {
                    case "RBRACE" -> "LBRACE";
                    case "RBRACK" -> "LBRACK";
                    default -> "LPAREN";
                };
                while (!stack.isEmpty()) {
                    Frame top = stack.removeLast();
                    if (top.type.equals(open)) {
                        break;
                    }
                }
            }
        }
        boolean inCondition = false;
        boolean inProperties = false;
        boolean inFlags = false;
        boolean inOrganization = false;
        boolean inContributor = false;
        boolean inLicense = false;
        boolean inMailing = false;
        boolean inCall = false;
        boolean inLocation = false;
        for (Frame f : stack) {
            switch (f.key) {
                case "condition" -> inCondition = true;
                case "properties" -> inProperties = true;
                case "flags" -> inFlags = true;
                case "organization" -> inOrganization = true;
                case "contributors", "developers" -> inContributor = true;
                case "licenses" -> inLicense = true;
                case "mailingLists" -> inMailing = true;
                case "executor", "installer" -> inCall = true;
                case "locations" -> inLocation = true;
                default -> {
                }
            }
        }
        if (inCondition) return "condition";
        if (inOrganization) return "organization";
        if (inFlags) return "flags";
        if (inContributor) return "contributor";
        if (inLicense) return "license";
        if (inMailing) return "mailing";
        if (inCall) return "call";
        if (inLocation) return "location";
        if (inProperties) return "properties";
        return "root";
    }

    private static String keyForOpen(List<NElementTokenImpl> tokens, int openIndex) {
        int p = openIndex - 1;
        if (p < 0) {
            return "";
        }
        String pt = tokens.get(p).type().name();
        if (pt.equals("COLON")) {
            if (p - 1 >= 0 && isNameLike(tokens.get(p - 1).type().name())) {
                return DescriptorSourceMap.tokenText(tokens.get(p - 1));
            }
            return "";
        }
        if (pt.equals("RPAREN")) {
            int depth = 0;
            for (int i = p; i >= 0; i--) {
                String t = tokens.get(i).type().name();
                if (t.equals("RPAREN")) {
                    depth++;
                } else if (t.equals("LPAREN")) {
                    depth--;
                    if (depth == 0) {
                        if (i > 0 && isNameLike(tokens.get(i - 1).type().name())) {
                            return DescriptorSourceMap.tokenText(tokens.get(i - 1));
                        }
                        break;
                    }
                }
            }
            return "";
        }
        if (isNameLike(pt)) {
            return DescriptorSourceMap.tokenText(tokens.get(p));
        }
        return "";
    }

    private static boolean isNameLike(String type) {
        return type.equals("NAME") || type.startsWith("DOUBLE_QUOTED") || type.startsWith("SINGLE_QUOTED")
                || type.startsWith("BACKTICK") || type.startsWith("TRIPLE_");
    }

    private static String wordAt(String text, int offset) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int at = Math.max(0, Math.min(offset, text.length()));
        int start = at;
        while (start > 0 && isWordChar(text.charAt(start - 1))) {
            start--;
        }
        int end = at;
        while (end < text.length() && isWordChar(text.charAt(end))) {
            end++;
        }
        return text.substring(start, end);
    }

    private static Range wordRange(TextDocument document, int offset) {
        String text = document.text();
        int at = Math.max(0, Math.min(offset, text.length()));
        int start = at;
        while (start > 0 && isWordChar(text.charAt(start - 1))) {
            start--;
        }
        int end = at;
        while (end < text.length() && isWordChar(text.charAt(end))) {
            end++;
        }
        return document.range(start, end);
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '$';
    }

    private static String wordPrefix(String text, int offset) {
        int at = Math.max(0, Math.min(offset, text.length()));
        int start = at;
        while (start > 0 && isWordChar(text.charAt(start - 1))) {
            start--;
        }
        return text.substring(start, at);
    }

    private static final class Frame {
        final String type;
        final String key;

        Frame(String type, String key) {
            this.type = type;
            this.key = key;
        }
    }
}
