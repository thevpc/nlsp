# NLSP — Nuts Language Server Protocol host

Java 17 LSP host with language support delivered as Nuts-resolved plugins.

## Modules

| Module | Purpose |
|---|---|
| `lsp-api` | Dependency-free `FormatSupport` API, document model, diagnostics and optional capability interfaces |
| `lsp-host` | LSP4J stdio server, document store, dispatch, plugin resolution/loading, configuration |
| `lsp-tson` | TSON, `.nuts` descriptors, NTF, MTF and NTexup (`.ntx`) support: diagnostics, formatting, symbols, validation, completion, hover, color hints and semantic highlighting |
| `lsp-noapi` | NoAPI condensed-TSON (`*.noapi.tson`) validation, completion and hover on top of TSON |
| `lsp-hadra` | HadraLang (`*.hl`, `module.hl`) support in the hadra-lang repository: compiler-backed diagnostics, symbols, definition, completion, references, rename, hover, semantic highlighting, formatting and workspace module descriptors |
| `lsp-dummy-plugin` | Smoke-test plugin used by the host integration test |
| `netbeans-plugin` | NetBeans module for TSON, Nuts descriptors, NTF, MTF and NTexup files starting the NLSP host, with semantic colors and local color swatches |
| `intellij-plugin` | IntelliJ plugin for TSON, `.nuts`, NoAPI, NTF, MTF, NTexup `.ntx` and `.hl` files starting the NLSP host, with semantic tokens and native color inlay hints |

## Design choices

- `lsp-api` uses its own small value types (`Position`, `Range`, `Diagnostic`, `TextDocument`, …) instead of exposing LSP4J classes, so plugins have no LSP4J dependency and are independent of the host library. The host converts to/from LSP4J types.
- Plugins are resolved through Nuts from a pinned artifact list and loaded with one child-first `PluginClassLoader` per plugin. `lsp-api`, LSP4J and the host Nuts API/runtime packages always come from the host so plugins share the active workspace while their own dependencies remain isolated.
- Plugin failures are logged to stderr and the failing plugin is disabled; the host keeps serving.
- stdout is reserved strictly for LSP frames. All host, Nuts and plugin logging goes to stderr.
- Plugin list changes apply on restart only.

## Plugin configuration (TSON)

Default path: `~/.config/nlsp/plugins.tson` (override with `--config=<file>` or `NLSP_CONFIG`).

```tson
builtinDefaults: false

plugins: [
  "net.thevpc.nlsp:lsp-tson#1.0.0.0"
  "net.thevpc.nlsp:lsp-noapi#1.0.0.0"
  { id: "net.thevpc.nlsp:lsp-dummy-plugin#1.0.0.0", enabled: true }
]
```

`builtinDefaults` defaults to `true` and enables `lsp-tson`, `lsp-noapi` and `lsp-hadra`; entries from the file override built-in entries with the same id. A string entry or an object with `id` is accepted.

## Language support

- **TSON** (`*.tson`): syntax diagnostics, document symbols, comment-preserving formatting, color-literal hints/hover, and semantic highlighting for numbers, booleans, strings/comments, attribute keys, and distinct named-object / full-object / function names. OpenAPI/NoAPI documents in plain `*.tson` files are recognized by their root content (or `@openapi`) as well as `*.noapi.tson`, enabling NoAPI completion/hover/diagnostics and schema definition navigation.
- **Nuts descriptors** (`*.nuts`): TSON syntax support plus descriptor schema validation (`id`, identifiers, dependencies, flags, properties, conditions, contributors, licenses, ...), completion and hover for descriptor fields and flag values.
- **NoAPI** (`*.noapi.tson`): condensed TSON validation using the NoAPI desugarer and example/schema validator (`E_UNKNOWN_HEAD`, `E_RESERVED_NAME`, `E_UNRESOLVED_REF`, `E_EXAMPLE_MISMATCH`, ...), completion for NoAPI sections, operations, parameters and schema heads, and hover for keywords, annotations and declared schemas.
- **NTF** (`*.ntf`): diagnostics for unknown styles, unterminated styles and code fences; semantic highlighting for titles, style markers/names, escapes, primary styles and fenced code blocks; color hints/swatches and hover for `##:fxRRGGBB:` / `##:bxRRGGBB:` true-color, ANSI and named color styles. NetBeans maps `*.ntf` to `text/x-ntf` with a TextMate grammar and color-swatch highlight layer; IntelliJ registers `.ntf` with the NLSP file type and uses LSP document colors for native color inlay hints.
- **MTF** (`*.mtf`): all NTF features plus diagnostics for unterminated emphasis, inline code and `[[lang: source]]` embedded sources; semantic highlighting for emphasis (`*italic*`, `**bold**`), inline code and embedded sources; color hints from NTF style headers. NetBeans maps `*.mtf` to `text/x-mtf` with a TextMate grammar and color-swatch highlight layer; IntelliJ registers `.mtf` with the NLSP file type and uses LSP document colors.
- **NTexup** (`*.ntx`): TSON-based syntax diagnostics plus NTexup compiler diagnostics (missing includes/theme/import resolution errors), semantic highlighting, color hints/hover (`#RGB(A)`, `#RRGGBB(AA)`, named colors, palette refs), document symbols, completion for directives/properties/`@define` components/variables/node types, hover for components/variables/directives, references, rename, and compiler-backed definition navigation: `@define` components, variables, parameters, definitions resolved across includes/themes, and navigation from `include(...)`, `theme(...)` and `import(...)` directives.
- **NetBeans**: `*.nuts` uses the TSON MIME type (`text/x-tson`) and the TSON editor/LSP; `*.noapi.tson` is also covered by the TSON MIME; NTF, MTF and NTexup have their own MIME types, grammars, semantic color defaults and LSP provider registrations. The plugin also draws color swatches over color literals for TSON/NTX/NTF/MTF because the NetBeans LSP client does not consume `textDocument/documentColor`. HadraLang has its own NetBeans module (`hl4nb`) in the hadra-lang repository.

- **HadraLang** (`*.hl`): compiler-backed diagnostics, symbols, definition, completion, references, rename, hover, semantic highlighting and indentation formatting. Standard Dialect v1 rewriting/template expansion and workspace `module.hl` descriptors (validation, outline, completion, hover, references, formatting) are handled through the Hadra compiler front end. The plugin is a thin adapter over `HLSPCompiler`; the compiler AST, resolved elements and index provide the language model. The plugin artifact lives in the hadra-lang repository under `ide-support/lsp-hadra`; see its `DESIGN.md` for indexing and overridable construct handling.

Semantic highlighting is provided through LSP semantic tokens (the host advertises `textDocument/semanticTokens/full` when a plugin implements `SemanticTokensSupport`). Color hints are provided through LSP `textDocument/documentColor`/`colorPresentation` when a plugin implements `DocumentColorSupport`; plugins also return a color hover as a fallback in editors without color swatches.

## Build and test

Requires JDK 17+ and Maven:

```sh
cd nuts-dev/nlsp
mvn test
```

The integration test builds a dummy plugin jar into a temporary Maven repository, launches the host with a fresh `user.home` (cold Nuts cache) and verifies the LSP handshake, plugin loading and clean stdout framing.

## Run

```sh
mvn -q package
java -cp "lsp-host/target/classes:lsp-api/target/classes:$(cat classpath)" net.thevpc.nlsp.host.Main --stdio
```

Useful flags: `--config=<file>`, `--offline`, `--version`, `--help`.

## IntelliJ plugin

The `intellij-plugin` module uses IntelliJ's built-in LSP client API
(`com.intellij.modules.lsp`) and starts the NLSP host over stdio through Nuts.

Build the installable plugin archive:

```sh
mvn -pl intellij-plugin -am package
```

Install `intellij-plugin/target/intellij-plugin-1.0.0.0-plugin.zip` from
**Settings | Plugins | Install Plugin from Disk...** (IntelliJ 2025.3+).
`.tson`, `.noapi.tson`, `.nuts`, `.ntf`, `.mtf`, `.ntx` and `.hl` files are registered with
the NLSP file type and use the correct LSP language id.

The build compiles against the IntelliJ installation pointed to by `idea.home`
in `intellij-plugin/pom.xml` (default `/home/vpc/programs/dev/idea`).

The plugin locates `nuts` via `-Dnlsp.nuts=<path>` (or `NLSP_NUTS`), `PATH`,
`NUTS_WORKSPACE_BINDIR`, or the standard Nuts workspace launcher directories.
Optional properties/env variables:

- `nlsp.offline=true` / `NLSP_OFFLINE=true`: pass `--offline` to Nuts
- `nlsp.config=<file>` / `NLSP_CONFIG=<file>`: pass `--config=<file>` to the host

