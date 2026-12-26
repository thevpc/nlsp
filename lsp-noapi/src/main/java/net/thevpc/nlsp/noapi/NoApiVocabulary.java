package net.thevpc.nlsp.noapi;

import net.thevpc.nlsp.api.CompletionItem;
import net.thevpc.nlsp.api.CompletionItemKind;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Completion and hover vocabulary for the NoAPI condensed TSON dialect. The documentation is
 * deliberately source-grounded in docs/condensed-tson.md and the NoAPI CLI help.
 */
final class NoApiVocabulary {

    static final class Entry {
        final String label;
        final String detail;
        final CompletionItemKind kind;
        final String documentation;

        Entry(String label, String detail, CompletionItemKind kind, String documentation) {
            this.label = label;
            this.detail = detail;
            this.kind = kind;
            this.documentation = documentation;
        }

        CompletionItem toCompletionItem() {
            String insert = label.startsWith("@") ? label : label;
            return new CompletionItem(label, detail, insert, kind, documentation);
        }
    }

    static final String CONTEXT_ROOT = "root";
    static final String CONTEXT_INFO = "info";
    static final String CONTEXT_PATHS = "paths";
    static final String CONTEXT_OPERATION = "operation";
    static final String CONTEXT_PARAMETER = "parameter";
    static final String CONTEXT_SCHEMA = "schema";
    static final String CONTEXT_SECURITY = "security";
    static final String CONTEXT_MEDIA = "media";
    static final String CONTEXT_COMPONENT = "component";
    static final String CONTEXT_HEADER = "header";
    static final String CONTEXT_RESPONSE = "response";
    static final String CONTEXT_REQUEST_BODY = "requestBody";
    static final String CONTEXT_SECURITY_SCHEME = "securityScheme";
    static final String CONTEXT_SERVER = "server";
    static final String CONTEXT_CONTACT = "contact";
    static final String CONTEXT_CHANGE = "change";
    static final String CONTEXT_EXAMPLE = "example";
    static final String CONTEXT_LINK = "link";

    private static final Map<String, Entry> BY_LABEL = new LinkedHashMap<>();
    private static final Map<String, Set<String>> CONTEXTS = new LinkedHashMap<>();
    private static final Set<String> ALL_ANNOTATIONS = new LinkedHashSet<>();

    static {
        // Root document layout
        add(CONTEXT_ROOT, "@openapi", "annotation", CompletionItemKind.KEYWORD,
                "Declares the OpenAPI version.\n\n```tson\n@openapi(\"3.0.0\")\n```\n"
                        + "Equivalent to `openapi: \"3.0.0\"`.");
        add(CONTEXT_ROOT, "info", "API info", CompletionItemKind.PROPERTY,
                "API metadata: `id`, `title`, `version`, `description`, `contact` and `changes`.");
        add(CONTEXT_ROOT, "paths", "operations", CompletionItemKind.PROPERTY,
                "Operations of the API. In condensed TSON each operation is written as a method head such as\n"
                        + "`GET(\"/x\") { … }`.");
        add(CONTEXT_ROOT, "components", "schemas and reusable objects", CompletionItemKind.PROPERTY,
                "Reusable OpenAPI components: `schemas`, `securitySchemes`, `responses`, `parameters` and `headers`.");
        add(CONTEXT_ROOT, "servers", "server list", CompletionItemKind.PROPERTY,
                "Server definitions, written as `url(\"https://example.com\", description: \"Main server\")`.");
        add(CONTEXT_ROOT, "security", "global security requirements", CompletionItemKind.PROPERTY,
                "Global security requirements: `security [ JWTAuth OAuth(read write) ]`.\n"
                        + "`all(A B)` requires several schemes together; `security []` disables authentication.");
        add(CONTEXT_ROOT, "tags", "tag metadata", CompletionItemKind.PROPERTY,
                "OpenAPI tag metadata objects.");
        add(CONTEXT_ROOT, "config", "NoAPI config section", CompletionItemKind.PROPERTY,
                "First-class NoAPI configuration section (stored under `custom.config` in JSON/YAML).");
        add(CONTEXT_ROOT, "variables", "NoAPI variables", CompletionItemKind.PROPERTY,
                "First-class NoAPI variable section. In TSON variables may use the short form `variables { server-url: \"…\" }`.");
        add(CONTEXT_ROOT, "multi-document", "multi-document overrides", CompletionItemKind.PROPERTY,
                "First-class NoAPI multi-document section (stored under `custom.multi-document` in JSON/YAML).");
        add(CONTEXT_ROOT, "apis", "NoAPI source scanning config", CompletionItemKind.PROPERTY,
                "First-class NoAPI `apis` section used by source scanning.");
        add(CONTEXT_ROOT, "custom", "vendor extensions", CompletionItemKind.PROPERTY,
                "Arbitrary OpenAPI vendor extensions and compatibility location for NoAPI sections.");

        // info object
        add(CONTEXT_INFO, "id", "document id", CompletionItemKind.PROPERTY,
                "Document identifier (`info.id`). Maps to `custom.openapi-document-id` in the desugared tree.");
        add(CONTEXT_INFO, "title", "title", CompletionItemKind.PROPERTY, "API title; template strings such as `${titleSuffix}` are allowed.");
        add(CONTEXT_INFO, "version", "version", CompletionItemKind.PROPERTY, "API document version, for example `\"1.2.0\"`.");
        add(CONTEXT_INFO, "description", "description", CompletionItemKind.PROPERTY, "Free-text API description.");
        add(CONTEXT_INFO, "contact", "contact", CompletionItemKind.PROPERTY, "Contact object (`name`, `url`, `email`).");
        add(CONTEXT_INFO, "changes", "change log", CompletionItemKind.PROPERTY, "NoAPI change log used when generating documentation.");

        // paths / operations
        add(CONTEXT_PATHS, "GET", "GET operation", CompletionItemKind.METHOD,
                "Condensed operation head: `GET(\"/path\") { … }`.\nThe path is the first positional argument of the head.");
        add(CONTEXT_PATHS, "POST", "POST operation", CompletionItemKind.METHOD,
                "Condensed operation head: `POST(\"/path\") { … }`.");
        add(CONTEXT_PATHS, "PUT", "PUT operation", CompletionItemKind.METHOD,
                "Condensed operation head: `PUT(\"/path\") { … }`.");
        add(CONTEXT_PATHS, "DELETE", "DELETE operation", CompletionItemKind.METHOD,
                "Condensed operation head: `DELETE(\"/path\") { … }`.");
        add(CONTEXT_PATHS, "PATCH", "PATCH operation", CompletionItemKind.METHOD,
                "Condensed operation head: `PATCH(\"/path\") { … }`.");
        add(CONTEXT_PATHS, "HEAD", "HEAD operation", CompletionItemKind.METHOD,
                "Condensed operation head: `HEAD(\"/path\") { … }`.");
        add(CONTEXT_PATHS, "OPTIONS", "OPTIONS operation", CompletionItemKind.METHOD,
                "Condensed operation head: `OPTIONS(\"/path\") { … }`.");
        add(CONTEXT_PATHS, "@summary", "operation summary", CompletionItemKind.KEYWORD,
                "Operation summary annotation, for example `@summary(\"Returns the version\")`.");
        add(CONTEXT_PATHS, "@description", "operation description", CompletionItemKind.KEYWORD,
                "Operation description annotation.");
        add(CONTEXT_PATHS, "@operationId", "operation id", CompletionItemKind.KEYWORD,
                "Explicit OpenAPI operationId annotation.");
        add(CONTEXT_PATHS, "@tags", "operation tags", CompletionItemKind.KEYWORD,
                "Operation tags annotation, for example `@tags(\"orders\" \"public\")`.");
        add(CONTEXT_PATHS, "@deprecated", "mark deprecated", CompletionItemKind.KEYWORD,
                "Marks an operation, parameter, header, schema or property as deprecated.\n"
                        + "`@deprecated` means true; `@deprecated(false)` writes an explicit false.");
        add(CONTEXT_PATHS, "@enabled", "enable condition", CompletionItemKind.KEYWORD,
                "NoAPI condition controlling whether the operation is included in generated docs.");
        add(CONTEXT_PATHS, "@security", "operation security", CompletionItemKind.KEYWORD,
                "Operation-level security requirement; overrides the global `security` list.");

        add(CONTEXT_OPERATION, "in", "request body", CompletionItemKind.PROPERTY,
                "Condensed request body head: `in: LoginModel(json) { … }` or `@required in: LoginModel(json)`.");
        add(CONTEXT_OPERATION, "out", "response", CompletionItemKind.PROPERTY,
                "Condensed response head: `out(200): LoginResponse(json description: \"…\")`.\n"
                        + "`void` is allowed only as an `out(...)` type.");
        add(CONTEXT_OPERATION, "requestBody", "OpenAPI request body", CompletionItemKind.PROPERTY,
                "Plain OpenAPI requestBody member (the condensed form is `in`).");
        add(CONTEXT_OPERATION, "responses", "OpenAPI responses map", CompletionItemKind.PROPERTY,
                "Plain OpenAPI responses object (the condensed form is one `out(status)` per response).");
        add(CONTEXT_OPERATION, "parameters", "operation parameters", CompletionItemKind.PROPERTY,
                "Parameter objects or condensed parameter members annotated with `@path`, `@query`, `@header` or `@cookie`.");
        add(CONTEXT_OPERATION, "summary", "operation summary", CompletionItemKind.PROPERTY, "Operation summary (plain member form).");
        add(CONTEXT_OPERATION, "description", "operation description", CompletionItemKind.PROPERTY, "Operation description.");
        add(CONTEXT_OPERATION, "tags", "operation tags", CompletionItemKind.PROPERTY, "Operation tags array.");
        add(CONTEXT_OPERATION, "security", "operation security", CompletionItemKind.PROPERTY, "Operation-level security requirements.");
        add(CONTEXT_OPERATION, "servers", "operation servers", CompletionItemKind.PROPERTY, "Operation-level server overrides.");

        // parameters
        add(CONTEXT_PARAMETER, "name", "parameter name", CompletionItemKind.PROPERTY, "Parameter name.");
        add(CONTEXT_PARAMETER, "in", "parameter location", CompletionItemKind.PROPERTY, "Parameter location: `path`, `query`, `header` or `cookie`.");
        add(CONTEXT_PARAMETER, "required", "required flag", CompletionItemKind.PROPERTY, "Whether the parameter is required.");
        add(CONTEXT_PARAMETER, "description", "parameter description", CompletionItemKind.PROPERTY, "Parameter description.");
        add(CONTEXT_PARAMETER, "schema", "parameter schema", CompletionItemKind.PROPERTY, "OpenAPI schema of the parameter.");
        add(CONTEXT_PARAMETER, "deprecated", "deprecated flag", CompletionItemKind.PROPERTY, "Marks the parameter as deprecated.");
        add(CONTEXT_PARAMETER, "@path", "path parameter", CompletionItemKind.KEYWORD,
                "Declares a path parameter on a condensed parameter member: `@path policyNumber: string`.");
        add(CONTEXT_PARAMETER, "@query", "query parameter", CompletionItemKind.KEYWORD,
                "Declares a query parameter on a condensed parameter member.");
        add(CONTEXT_PARAMETER, "@header", "header parameter", CompletionItemKind.KEYWORD,
                "Declares a header parameter on a condensed parameter member.");
        add(CONTEXT_PARAMETER, "@cookie", "cookie parameter", CompletionItemKind.KEYWORD,
                "Declares a cookie parameter on a condensed parameter member.");
        add(CONTEXT_PARAMETER, "@required", "required member", CompletionItemKind.KEYWORD,
                "Marks a property, parameter or request body as required.");
        add(CONTEXT_PARAMETER, "@description", "description annotation", CompletionItemKind.KEYWORD,
                "Sets the description of the next declaration or member.");
        add(CONTEXT_PARAMETER, "@deprecated", "deprecated annotation", CompletionItemKind.KEYWORD,
                "Marks the next declaration or member as deprecated.");

        // schema positions
        add(CONTEXT_SCHEMA, "string", "string schema", CompletionItemKind.CLASS,
                "String schema head. Attributes go in the head parentheses, for example `string(minLength: 2 maxLength: 20)`.");
        add(CONTEXT_SCHEMA, "number", "number schema", CompletionItemKind.CLASS,
                "Number schema head, for example `number(minimum: 1 maximum: 10)`.");
        add(CONTEXT_SCHEMA, "integer", "integer schema", CompletionItemKind.CLASS,
                "Integer schema head.");
        add(CONTEXT_SCHEMA, "boolean", "boolean schema", CompletionItemKind.CLASS,
                "Boolean schema head.");
        add(CONTEXT_SCHEMA, "array", "array schema", CompletionItemKind.CLASS,
                "Array schema head: `array(description: \"…\")[string]`; the item type is in square brackets.");
        add(CONTEXT_SCHEMA, "object", "object schema", CompletionItemKind.CLASS,
                "Object schema head: `object(description: \"…\") { name: string }`.");
        add(CONTEXT_SCHEMA, "enum", "enum schema", CompletionItemKind.CLASS,
                "Enum string schema sugar: `enum(values: [A B] description: \"…\")`.");
        add(CONTEXT_SCHEMA, "timestamp", "date-time schema", CompletionItemKind.CLASS,
                "String schema with `format: date-time` sugar: `timestamp(description: \"…\")`.");
        add(CONTEXT_SCHEMA, "datetime", "date-time schema alias", CompletionItemKind.CLASS,
                "Alias of `timestamp`.");
        add(CONTEXT_SCHEMA, "void", "void response", CompletionItemKind.CLASS,
                "Only allowed as an `out(...)` response type: `out(204): void`.");
        add(CONTEXT_SCHEMA, "properties", "schema properties", CompletionItemKind.PROPERTY,
                "Properties of an object schema.");
        add(CONTEXT_SCHEMA, "items", "array item schema", CompletionItemKind.PROPERTY,
                "Item schema of an array schema.");
        add(CONTEXT_SCHEMA, "format", "schema format", CompletionItemKind.PROPERTY,
                "Schema format such as `date`, `date-time`, `int64` or a NoAPI format.");
        add(CONTEXT_SCHEMA, "values", "enum values", CompletionItemKind.PROPERTY,
                "The non-empty value list of `enum(values: [A B])`.");
        add(CONTEXT_SCHEMA, "description", "description", CompletionItemKind.PROPERTY,
                "Free-text description. In condensed TSON it usually goes between the parentheses of the head.");
        add(CONTEXT_SCHEMA, "example", "example value", CompletionItemKind.PROPERTY,
                "Example value checked against the schema constraints by NoAPI (`E_EXAMPLE_MISMATCH`).");
        add(CONTEXT_SCHEMA, "$ref", "schema reference", CompletionItemKind.PROPERTY,
                "Reference to a reusable component, for example `#/components/schemas/LoginRequest`.");
        add(CONTEXT_SCHEMA, "@required", "required member", CompletionItemKind.KEYWORD,
                "Marks the next schema property as required.");
        add(CONTEXT_SCHEMA, "@description", "description annotation", CompletionItemKind.KEYWORD,
                "Sets the description of the next schema declaration or property.");
        add(CONTEXT_SCHEMA, "@example", "example annotation", CompletionItemKind.KEYWORD,
                "Sets the example of the next schema declaration; the value is checked by NoAPI.");
        add(CONTEXT_SCHEMA, "@deprecated", "deprecated annotation", CompletionItemKind.KEYWORD,
                "Marks the next schema declaration or property as deprecated.");
        add(CONTEXT_SCHEMA, "@metadata", "schema keyword member", CompletionItemKind.KEYWORD,
                "Inside a schema body, marks a member as a keyword of the type itself (for example `@metadata description: \"…\"`).");
        add(CONTEXT_SCHEMA, "minLength", "minimum string length", CompletionItemKind.PROPERTY, "Minimum string length constraint.");
        add(CONTEXT_SCHEMA, "maxLength", "maximum string length", CompletionItemKind.PROPERTY, "Maximum string length constraint.");
        add(CONTEXT_SCHEMA, "minimum", "minimum number", CompletionItemKind.PROPERTY, "Minimum numeric value.");
        add(CONTEXT_SCHEMA, "maximum", "maximum number", CompletionItemKind.PROPERTY, "Maximum numeric value.");
        add(CONTEXT_SCHEMA, "pattern", "regex pattern", CompletionItemKind.PROPERTY, "Regular expression constraint for string values.");
        add(CONTEXT_SCHEMA, "nullable", "nullable flag", CompletionItemKind.PROPERTY, "Whether `null` is allowed.");
        add(CONTEXT_SCHEMA, "required", "required property list", CompletionItemKind.PROPERTY, "Plain OpenAPI required property list.");

        // security
        add(CONTEXT_SECURITY, "all", "security AND group", CompletionItemKind.KEYWORD,
                "Combines several security schemes into one requirement: `all(ApiKeyAuth JWTAuth)`.");

        // media shorthand
        add(CONTEXT_MEDIA, "json", "application/json", CompletionItemKind.CONSTANT, "Media type shorthand for `application/json`.");
        add(CONTEXT_MEDIA, "xml", "application/xml", CompletionItemKind.CONSTANT, "Media type shorthand for `application/xml`.");
        add(CONTEXT_MEDIA, "text", "text/plain", CompletionItemKind.CONSTANT, "Media type shorthand for `text/plain`.");
        add(CONTEXT_MEDIA, "tson", "application/tson", CompletionItemKind.CONSTANT, "Media type shorthand for `application/tson`.");
        add(CONTEXT_MEDIA, "yaml", "application/yaml", CompletionItemKind.CONSTANT, "Media type shorthand for `application/yaml`.");
        add(CONTEXT_MEDIA, "csv", "text/csv", CompletionItemKind.CONSTANT, "Media type shorthand for `text/csv`.");
        add(CONTEXT_MEDIA, "pdf", "application/pdf", CompletionItemKind.CONSTANT, "Media type shorthand for `application/pdf`.");
        add(CONTEXT_MEDIA, "form", "form-urlencoded", CompletionItemKind.CONSTANT, "Media type shorthand for `application/x-www-form-urlencoded`.");
        add(CONTEXT_MEDIA, "multipart", "multipart/form-data", CompletionItemKind.CONSTANT, "Media type shorthand for `multipart/form-data`.");
        add(CONTEXT_MEDIA, "binary", "binary octet-stream", CompletionItemKind.CONSTANT, "Media type shorthand for `application/octet-stream`.");

        // Complete condensed-TSON / OpenAPI specification vocabulary.
        add(CONTEXT_ROOT, "openapi", "OpenAPI version", CompletionItemKind.PROPERTY,
                "Plain OpenAPI version pair; equivalent to `@openapi(\"3.0.0\")`.");
        add(CONTEXT_INFO, "termsOfService", "terms of service URL", CompletionItemKind.PROPERTY,
                "URL to the Terms of Service for the API.");
        add(CONTEXT_INFO, "contact", "contact object", CompletionItemKind.PROPERTY,
                "Contact object with `name`, `url` and `email`.");
        add(CONTEXT_INFO, "license", "license object", CompletionItemKind.PROPERTY,
                "License object with `name` and optional `url` / `identifier`.");

        add(CONTEXT_CONTACT, "name", "contact name", CompletionItemKind.PROPERTY, "Contact person or organization name.");
        add(CONTEXT_CONTACT, "url", "contact URL", CompletionItemKind.PROPERTY, "Contact URL.");
        add(CONTEXT_CONTACT, "email", "contact email", CompletionItemKind.PROPERTY, "Contact email address.");

        for (String field : new String[]{"date", "version", "title", "observations", "details"}) {
            add(CONTEXT_CHANGE, field, "changelog " + field, CompletionItemKind.PROPERTY,
                    "Field of a NoAPI `info.changes` entry: `" + field + "`.");
        }

        // Operation / path members.
        add(CONTEXT_PATHS, "TRACE", "TRACE operation", CompletionItemKind.METHOD,
                "Condensed operation head: `TRACE(\"/path\") { … }`.");
        for (String field : new String[]{"summary", "description", "parameters", "enabled", "deprecated"}) {
            add(CONTEXT_PATHS, field, "path item " + field, CompletionItemKind.PROPERTY,
                    "Path-level OpenAPI member `" + field + "`; copied into each operation.");
        }
        for (String field : new String[]{"operationId", "deprecated", "callbacks", "externalDocs"}) {
            add(CONTEXT_OPERATION, field, "operation " + field, CompletionItemKind.PROPERTY,
                    "Operation Object member `" + field + "`.");
        }

        // Input location annotations and parameter members.
        add(CONTEXT_PARAMETER, "@param", "auto parameter location", CompletionItemKind.KEYWORD,
                "Input location annotation: `path` when `{name}` is in the path template, otherwise `query`.");
        add(CONTEXT_PARAMETER, "@body", "request body parameter", CompletionItemKind.KEYWORD,
                "Input location annotation for the request body / body parameter.");
        add(CONTEXT_PARAMETER, "example", "parameter example", CompletionItemKind.PROPERTY,
                "Example value for the parameter.");
        add(CONTEXT_PARAMETER, "examples", "parameter examples", CompletionItemKind.PROPERTY,
                "Named examples map for the parameter.");

        // Schema annotations and keywords.
        add(CONTEXT_SCHEMA, "@raw", "verbatim schema", CompletionItemKind.KEYWORD,
                "Marks a schema declaration body as a verbatim plain OpenAPI schema (for `allOf`/`oneOf`/`anyOf`/…).");
        for (String field : new String[]{
                "title", "default", "multipleOf", "exclusiveMinimum", "exclusiveMaximum",
                "minItems", "maxItems", "uniqueItems", "minProperties", "maxProperties",
                "additionalProperties", "readOnly", "writeOnly", "deprecated", "examples",
                "allOf", "oneOf", "anyOf", "not", "discriminator", "xml", "externalDocs",
                "const", "contentEncoding", "contentMediaType", "$schema",
                "unevaluatedProperties", "propertyNames", "dependentRequired", "if", "then", "else"}) {
            add(CONTEXT_SCHEMA, field, "schema " + field, CompletionItemKind.PROPERTY,
                    "OpenAPI schema keyword `" + field + "`.");
        }

        // All media shorthand aliases accepted by condensed TSON.
        for (String field : new String[]{"yml", "html", "xls", "xlsx", "doc", "docx", "zip"}) {
            add(CONTEXT_MEDIA, field, "media type shorthand", CompletionItemKind.CONSTANT,
                    "Media type shorthand `" + field + "` accepted in request/response heads.");
        }

        // Component sections and component-specific heads.
        for (String field : new String[]{
                "schemas", "responses", "parameters", "examples", "requestBodies",
                "headers", "securitySchemes", "links", "callbacks"}) {
            add(CONTEXT_COMPONENT, field, "components." + field, CompletionItemKind.PROPERTY,
                    "Reusable OpenAPI component section `components." + field + "`.");
        }
        for (String field : new String[]{"http", "apiKey", "openIdConnect", "oauth2"}) {
            add(CONTEXT_SECURITY_SCHEME, field, "security scheme head", CompletionItemKind.CLASS,
                    "Condensed security scheme head `" + field + "(...)`.");
        }
        for (String field : new String[]{
                "type", "in", "name", "scheme", "bearerFormat", "flows", "description",
                "header", "query", "cookie", "url", "bearer", "basic", "digest"}) {
            add(CONTEXT_SECURITY_SCHEME, field, "security scheme member", CompletionItemKind.PROPERTY,
                    "Security scheme argument/member `" + field + "`.");
        }
        for (String field : new String[]{
                "string", "number", "integer", "boolean", "object", "array", "enum",
                "timestamp", "datetime", "description", "example", "examples", "schema"}) {
            add(CONTEXT_HEADER, field, "header member / annotation", CompletionItemKind.PROPERTY,
                    "Header component head or member `" + field + "`.");
        }
        for (String field : new String[]{
                "description", "example", "examples", "headers", "links", "content",
                "json", "xml", "text", "tson", "yaml", "yml", "csv", "html", "pdf",
                "xls", "xlsx", "doc", "docx", "zip", "form", "multipart", "binary"}) {
            add(CONTEXT_RESPONSE, field, "response attribute/media", CompletionItemKind.PROPERTY,
                    "Response attribute or media shorthand `" + field + "`.");
        }
        for (String field : new String[]{
                "description", "required", "content", "example", "examples", "headers",
                "json", "xml", "text", "tson", "yaml", "yml", "csv", "html", "pdf",
                "xls", "xlsx", "doc", "docx", "zip", "form", "multipart", "binary"}) {
            add(CONTEXT_REQUEST_BODY, field, "request body attribute/media", CompletionItemKind.PROPERTY,
                    "Request body attribute or media shorthand `" + field + "`.");
        }
        add(CONTEXT_SERVER, "url", "server URL head", CompletionItemKind.FUNCTION,
                "Condensed server head: `url(\"https://example.com\", description: \"...\")`.");
        add(CONTEXT_SERVER, "description", "server description", CompletionItemKind.PROPERTY, "Server description.");
        add(CONTEXT_SERVER, "variables", "server variables", CompletionItemKind.PROPERTY, "Server variables map.");
        add(CONTEXT_EXAMPLE, "summary", "example summary", CompletionItemKind.PROPERTY, "Example summary.");
        add(CONTEXT_EXAMPLE, "description", "example description", CompletionItemKind.PROPERTY, "Example description.");
        add(CONTEXT_EXAMPLE, "value", "example value", CompletionItemKind.PROPERTY, "Embedded example value.");
        add(CONTEXT_EXAMPLE, "externalValue", "external example URL", CompletionItemKind.PROPERTY,
                "URL pointing to an external example value.");
        add(CONTEXT_LINK, "operationId", "link operationId", CompletionItemKind.PROPERTY, "Target operation id.");
        add(CONTEXT_LINK, "operationRef", "link operationRef", CompletionItemKind.PROPERTY, "Target operation reference.");
        add(CONTEXT_LINK, "parameters", "link parameters", CompletionItemKind.PROPERTY, "Link parameters map.");
        add(CONTEXT_LINK, "requestBody", "link request body", CompletionItemKind.PROPERTY, "Link request body expression.");
        add(CONTEXT_LINK, "description", "link description", CompletionItemKind.PROPERTY, "Link description.");
        add(CONTEXT_LINK, "server", "link server", CompletionItemKind.PROPERTY, "Link server override.");

        // Attributes that may accompany media shorthand inside in/out heads.
        for (String field : new String[]{"description", "example", "examples", "required", "headers", "links", "content"}) {
            add(CONTEXT_MEDIA, field, "media attribute", CompletionItemKind.PROPERTY,
                    "Attribute of a request/response media head: `" + field + "`.");
        }

        // Parameter/operation/header annotation catalog.
        for (String field : new String[]{
                "@description", "@example", "@deprecated", "@required", "@metadata", "@raw"}) {
            add(CONTEXT_HEADER, field, "header annotation", CompletionItemKind.KEYWORD,
                    "NoAPI annotation `" + field + "` accepted on header declarations.");
        }
        for (String field : new String[]{
                "@path", "@query", "@header", "@cookie", "@param", "@body",
                "@required", "@deprecated", "@description", "@example"}) {
            add(CONTEXT_OPERATION, field, "operation parameter annotation", CompletionItemKind.KEYWORD,
                    "NoAPI annotation `" + field + "` accepted on operation members.");
        }
        for (String field : new String[]{
                "@summary", "@description", "@operationId", "@tags", "@deprecated",
                "@enabled", "@security"}) {
            add(CONTEXT_OPERATION, field, "operation annotation", CompletionItemKind.KEYWORD,
                    "NoAPI operation annotation `" + field + "`.");
        }

    }

    private NoApiVocabulary() {
    }

    private static void add(String context, String label, String detail, CompletionItemKind kind, String doc) {
        BY_LABEL.putIfAbsent(label, new Entry(label, detail, kind, doc));
        CONTEXTS.computeIfAbsent(context, k -> new LinkedHashSet<>()).add(label);
        if (label != null && label.startsWith("@")) {
            ALL_ANNOTATIONS.add(label);
        }
    }

    static Entry lookup(String label) {
        if (label == null) {
            return null;
        }
        Entry e = BY_LABEL.get(label);
        if (e != null) {
            return e;
        }
        for (String method : new String[]{"GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS", "TRACE"}) {
            if (method.equalsIgnoreCase(label)) {
                return BY_LABEL.get(method);
            }
        }
        return null;
    }

    static String contextAt(String text, int offset) {
        List<String> keys = TsonTextSupport.enclosingKeys(text, offset);
        if (keys.isEmpty()) {
            return CONTEXT_ROOT;
        }
        String last = keys.get(keys.size() - 1);
        boolean inPaths = keys.contains("paths");
        boolean inComponents = keys.contains("components");
        if (keys.contains("parameters") && !keys.contains("schemas")) {
            return CONTEXT_PARAMETER;
        }
        if (inPaths) {
            if (isMethod(last) || (!"paths".equals(last) && !last.isEmpty())) {
                return CONTEXT_OPERATION;
            }
            return CONTEXT_PATHS;
        }
        if (inComponents) {
            int ci = keys.indexOf("components");
            String section = ci >= 0 && ci + 1 < keys.size() ? keys.get(ci + 1) : "";
            switch (section) {
                case "schemas":
                    if (last.equals("parameters")) {
                        return CONTEXT_PARAMETER;
                    }
                    return CONTEXT_SCHEMA;
                case "parameters":
                    return CONTEXT_PARAMETER;
                case "headers":
                    return CONTEXT_HEADER;
                case "securitySchemes":
                    return CONTEXT_SECURITY_SCHEME;
                case "responses":
                    return CONTEXT_RESPONSE;
                case "requestBodies":
                    return CONTEXT_REQUEST_BODY;
                case "examples":
                    return CONTEXT_EXAMPLE;
                case "links":
                    return CONTEXT_LINK;
                default:
                    return CONTEXT_COMPONENT;
            }
        }
        if (keys.contains("info")) {
            if ("contact".equals(last)) {
                return CONTEXT_CONTACT;
            }
            if ("changes".equals(last)) {
                return CONTEXT_CHANGE;
            }
            return CONTEXT_INFO;
        }
        if ("contact".equals(last)) {
            return CONTEXT_CONTACT;
        }
        if ("changes".equals(last)) {
            return CONTEXT_CHANGE;
        }
        if (keys.contains("servers") || "url".equals(last)) {
            return CONTEXT_SERVER;
        }
        if ("security".equals(last)) {
            return CONTEXT_SECURITY;
        }
        if ("paths".equals(last)) {
            return CONTEXT_PATHS;
        }
        if ("components".equals(last)) {
            return CONTEXT_COMPONENT;
        }
        if ("info".equals(last)) {
            return CONTEXT_INFO;
        }
        return CONTEXT_ROOT;
    }

    static List<CompletionItem> complete(String context, String prefix) {
        Set<String> labels = new LinkedHashSet<>();
        addContext(labels, context);
        if (prefix != null && prefix.startsWith("@")) {
            // Show every annotation defined by the NoAPI spec, context-specific
            // entries first, then the remaining annotations.
            labels.addAll(ALL_ANNOTATIONS);
        } else if ((prefix == null || prefix.isEmpty())
                && (CONTEXT_PATHS.equals(context) || CONTEXT_OPERATION.equals(context))) {
            addContext(labels, CONTEXT_PATHS);
            addContext(labels, CONTEXT_OPERATION);
        } else if ((prefix == null || prefix.isEmpty())
                && (CONTEXT_SCHEMA.equals(context) || CONTEXT_PARAMETER.equals(context))) {
            addContext(labels, CONTEXT_SCHEMA);
            addContext(labels, CONTEXT_PARAMETER);
        }
        String lowerPrefix = TsonTextSupport.lower(prefix);
        List<CompletionItem> result = new ArrayList<>();
        for (String label : labels) {
            if (!lowerPrefix.isEmpty() && !TsonTextSupport.lower(label).startsWith(lowerPrefix)) {
                continue;
            }
            Entry e = BY_LABEL.get(label);
            if (e != null) {
                result.add(e.toCompletionItem());
            }
        }
        return result;
    }

    private static void addContext(Set<String> labels, String context) {
        if (context == null) {
            return;
        }
        Set<String> set = CONTEXTS.get(context);
        if (set != null) {
            labels.addAll(set);
        }
    }

    static boolean isMethod(String name) {
        if (name == null) {
            return false;
        }
        return switch (name.toUpperCase()) {
            case "GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS", "TRACE" -> true;
            default -> false;
        };
    }
}
