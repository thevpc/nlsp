package net.thevpc.nlsp.tson;

import net.thevpc.nlsp.api.CompletionItem;
import net.thevpc.nlsp.api.CompletionItemKind;
import net.thevpc.nuts.artifact.NDescriptorFlag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Schema metadata for Nuts {@code .nuts} descriptor files.
 */
final class DescriptorVocabulary {

    static final Set<String> TOP_KEYS = new LinkedHashSet<>();
    static final Set<String> PROPERTY_KEYS = new LinkedHashSet<>();
    static final Set<String> CONDITION_KEYS = new LinkedHashSet<>();
    static final Set<String> CONTRIBUTOR_KEYS = new LinkedHashSet<>();
    static final Set<String> LICENSE_KEYS = new LinkedHashSet<>();
    static final Set<String> ORGANIZATION_KEYS = new LinkedHashSet<>();
    static final Set<String> MAILING_LIST_KEYS = new LinkedHashSet<>();
    static final Set<String> ARTIFACT_CALL_KEYS = new LinkedHashSet<>();
    static final Set<String> LOCATION_KEYS = new LinkedHashSet<>();

    static final Map<String, String> DOCS = new LinkedHashMap<>();
    static final Map<String, String> FLAG_DOCS = new LinkedHashMap<>();
    private static final Map<String, String> FLAG_DETAILS = new LinkedHashMap<>();

    static {
        describe(TOP_KEYS, "id", "Artifact identifier (`groupId:artifactId#version`); required.");
        describe(TOP_KEYS, "parents", "Parent descriptor identifiers inherited by this descriptor.");
        describe(TOP_KEYS, "idType", "Identifier role (`regular`, `api`, `runtime`).");
        describe(TOP_KEYS, "packaging", "Artifact packaging, usually `jar`, `pom`, `war`, `zip` or `tar.gz`.");
        describe(TOP_KEYS, "executor", "Artifact call used to execute this artifact (`id`, `arguments`, `scriptName`, `scriptContent`).");
        describe(TOP_KEYS, "installer", "Artifact call used to install this artifact.");
        describe(TOP_KEYS, "name", "User-friendly artifact name.");
        describe(TOP_KEYS, "icons", "Icon URLs (`classpath://…`, `https://…`, …).");
        describe(TOP_KEYS, "categories", "Slash-separated category paths.");
        describe(TOP_KEYS, "genericName", "Generic artifact name, such as `Text Editor` or `Package Manager`.");
        describe(TOP_KEYS, "description", "Long human-readable artifact description.");
        describe(TOP_KEYS, "solver", "Dependency solver, defaults to `maven`.");
        describe(TOP_KEYS, "condition", "Environment condition (`platform`, `os`, `arch`, `osDist`, `desktopEnvironment`, `profiles`, `platformPreference`, `properties`).");
        describe(TOP_KEYS, "locations", "Mirror locations (`url`, optional `region` and `classifier`).");
        describe(TOP_KEYS, "dependencies", "Immediate dependencies written as `groupId:artifactId#version?scope=…`.");
        describe(TOP_KEYS, "standardDependencies", "Dependency management entries (versions used when a dependency omits its version).");
        describe(TOP_KEYS, "flags", "Descriptor flags: `exec`, `nuts-app`, `platform-app`, `term`, `gui`.");
        describe(TOP_KEYS, "properties", "Descriptor properties: array of `{ name, value, condition }` objects.");
        describe(TOP_KEYS, "contributors", "Contributor objects.");
        describe(TOP_KEYS, "developers", "Developer objects.");
        describe(TOP_KEYS, "licenses", "License objects.");
        describe(TOP_KEYS, "mailingLists", "Mailing-list objects.");
        describe(TOP_KEYS, "organization", "Organization object (`id`, `name`, `url`, `comments`, `properties`).");
        // Compatibility aliases written by some Nuts versions
        describe(TOP_KEYS, "blank", "Boolean compatibility field (ignored by validation).");
        describe(TOP_KEYS, "executable", "Compatibility alias for the `exec` flag.");
        describe(TOP_KEYS, "nutsApplication", "Compatibility alias for the `nuts-app` flag.");
        describe(TOP_KEYS, "platformApplication", "Compatibility alias for the `platform-app` flag.");
        describe(TOP_KEYS, "noContent", "Compatibility flag for descriptors without artifact content.");

        describe(PROPERTY_KEYS, "name", "Property name.");
        describe(PROPERTY_KEYS, "value", "Property value.");
        describe(PROPERTY_KEYS, "condition", "Optional environment condition for this property.");
        describe(PROPERTY_KEYS, "blank", "Boolean compatibility field.");

        describe(CONDITION_KEYS, "profiles", "Matching profiles (array of strings).");
        describe(CONDITION_KEYS, "arch", "Matching CPU architectures, for example `x86_64` or `aarch64`.");
        describe(CONDITION_KEYS, "os", "Matching operating systems, for example `linux`, `windows`, `macos`.");
        describe(CONDITION_KEYS, "osDist", "Matching OS distributions, for example `ubuntu#22.04`.");
        describe(CONDITION_KEYS, "platform", "Matching platforms, for example `java#17` or `java`.");
        describe(CONDITION_KEYS, "platformPreference", "Platform preference, for example `latest` or `system`.");
        describe(CONDITION_KEYS, "desktopEnvironment", "Matching desktop environments, for example `gnome`, `kde`.");
        describe(CONDITION_KEYS, "properties", "Extra condition properties.");
        describe(CONDITION_KEYS, "blank", "Boolean compatibility field.");

        describe(CONTRIBUTOR_KEYS, "id", "Contributor identifier (often an email).");
        describe(CONTRIBUTOR_KEYS, "name", "Contributor display name.");
        describe(CONTRIBUTOR_KEYS, "url", "Contributor URL.");
        describe(CONTRIBUTOR_KEYS, "email", "Contributor email.");
        describe(CONTRIBUTOR_KEYS, "roles", "Contributor roles.");
        describe(CONTRIBUTOR_KEYS, "timezone", "Contributor timezone.");
        describe(CONTRIBUTOR_KEYS, "icons", "Contributor icon URLs.");
        describe(CONTRIBUTOR_KEYS, "properties", "Extra contributor properties.");
        describe(CONTRIBUTOR_KEYS, "comments", "Contributor comments.");
        describe(CONTRIBUTOR_KEYS, "organization", "Contributor organization object.");
        describe(CONTRIBUTOR_KEYS, "blank", "Boolean compatibility field.");

        describe(LICENSE_KEYS, "name", "License name.");
        describe(LICENSE_KEYS, "date", "License date.");
        describe(LICENSE_KEYS, "url", "License URL.");
        describe(LICENSE_KEYS, "distribution", "Distribution mode.");
        describe(LICENSE_KEYS, "comments", "License comments.");
        describe(LICENSE_KEYS, "id", "License identifier.");
        describe(LICENSE_KEYS, "properties", "Extra license properties.");
        describe(LICENSE_KEYS, "blank", "Boolean compatibility field.");

        describe(ORGANIZATION_KEYS, "name", "Organization name.");
        describe(ORGANIZATION_KEYS, "url", "Organization URL.");
        describe(ORGANIZATION_KEYS, "comments", "Organization comments.");
        describe(ORGANIZATION_KEYS, "id", "Organization identifier.");
        describe(ORGANIZATION_KEYS, "properties", "Extra organization properties.");
        describe(ORGANIZATION_KEYS, "blank", "Boolean compatibility field.");

        describe(MAILING_LIST_KEYS, "id", "Mailing-list identifier.");
        describe(MAILING_LIST_KEYS, "name", "Mailing-list name.");
        describe(MAILING_LIST_KEYS, "subscribe", "Subscription address.");
        describe(MAILING_LIST_KEYS, "unsubscribe", "Unsubscribe address.");
        describe(MAILING_LIST_KEYS, "post", "Posting address.");
        describe(MAILING_LIST_KEYS, "archive", "Archive URL.");
        describe(MAILING_LIST_KEYS, "otherArchives", "Other archive URLs.");
        describe(MAILING_LIST_KEYS, "properties", "Extra mailing-list properties.");
        describe(MAILING_LIST_KEYS, "comments", "Mailing-list comments.");
        describe(MAILING_LIST_KEYS, "blank", "Boolean compatibility field.");

        describe(ARTIFACT_CALL_KEYS, "id", "Callable artifact identifier.");
        describe(ARTIFACT_CALL_KEYS, "arguments", "Call arguments (array of strings).");
        describe(ARTIFACT_CALL_KEYS, "scriptName", "Script file name.");
        describe(ARTIFACT_CALL_KEYS, "scriptContent", "Inline script content.");
        describe(ARTIFACT_CALL_KEYS, "blank", "Boolean compatibility field.");

        describe(LOCATION_KEYS, "url", "Mirror URL.");
        describe(LOCATION_KEYS, "region", "Optional region selector.");
        describe(LOCATION_KEYS, "classifier", "Optional classifier.");
        describe(LOCATION_KEYS, "blank", "Boolean compatibility field.");

        for (NDescriptorFlag flag : NDescriptorFlag.values()) {
            String id = flag.id();
            String doc = switch (id) {
                case "exec" -> "The artifact is executable.";
                case "nuts-app" -> "The artifact is a Nuts application.";
                case "platform-app" -> "The artifact is a platform application.";
                case "term" -> "The artifact is a terminal application.";
                case "gui" -> "The artifact is a GUI application.";
                default -> "Descriptor flag `" + id + "`.";
            };
            FLAG_DOCS.put(id, doc);
            FLAG_DETAILS.put(id, "Nuts descriptor flag");
        }
    }

    private static void describe(Set<String> keys, String key, String doc) {
        keys.add(key);
        DOCS.putIfAbsent(key, doc);
    }

    private DescriptorVocabulary() {
    }

    static String documentation(String label) {
        if (label == null) {
            return null;
        }
        String doc = DOCS.get(label);
        if (doc != null) {
            return doc;
        }
        return FLAG_DOCS.get(label.toLowerCase(Locale.ROOT));
    }

    static List<CompletionItem> complete(String context, String prefix) {
        Set<String> labels = new LinkedHashSet<>();
        switch (context) {
            case "properties" -> labels.addAll(PROPERTY_KEYS);
            case "condition" -> labels.addAll(CONDITION_KEYS);
            case "flags" -> labels.addAll(FLAG_DOCS.keySet());
            case "contributor" -> labels.addAll(CONTRIBUTOR_KEYS);
            case "license" -> labels.addAll(LICENSE_KEYS);
            case "organization" -> labels.addAll(ORGANIZATION_KEYS);
            case "mailing" -> labels.addAll(MAILING_LIST_KEYS);
            case "call" -> labels.addAll(ARTIFACT_CALL_KEYS);
            case "location" -> labels.addAll(LOCATION_KEYS);
            default -> labels.addAll(TOP_KEYS);
        }
        String lowerPrefix = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<CompletionItem> result = new ArrayList<>();
        boolean values = "flags".equals(context);
        for (String label : labels) {
            if (!lowerPrefix.isEmpty() && !label.toLowerCase(Locale.ROOT).startsWith(lowerPrefix)) {
                continue;
            }
            String detail = values ? FLAG_DETAILS.get(label) : "Nuts descriptor field";
            String insert = values ? label : label + ": ";
            result.add(new CompletionItem(label, detail, insert,
                    values ? CompletionItemKind.CONSTANT : CompletionItemKind.PROPERTY,
                    documentation(label)));
        }
        return result;
    }
}
