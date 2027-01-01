# AGENTS.md

Guidance for AI coding agents working in this repository.

## Project Overview

**LocalAIAgent** is an Apache NetBeans module (plugin) that embeds an AI
assistant/agent inside the NetBeans IDE. The agent talks to a local or remote
LLM (primary target: llama.cpp server, OpenAI-compatible APIs), renders
streaming results in a NetBeans TopComponent, and can operate on the open
project through a set of "toolchain" tools (read files, write/update files,
project operations).

- NetBeans NBM packaging through the IDE.
- Java 21, UTF-8 source encoding.
- OpenIDE/NetBeans API version: `RELEASE320` (property `openide.version`).
- Key libraries: langchain4j (1.26.0, OpenAI/Ollama connectors, JDK HTTP
  client), JavaFX 23 (WebView for rich rendering), commonmark (Markdown ->
  HTML), logback, NetBeans Options API.
- **All code, identifiers, comments, Javadoc, commit messages, and user-facing
  text must be written in English.** The only exception is localization:
  other languages are allowed in translation resources (e.g. localized
  `Bundle_XX.properties` files and translated UI strings).
- If you find non-English comments or strings in code, translate them to
  English as part of the change. Non-English text in translation files is
  acceptable — do not "fix" it. This policy applies to code, HTML templates,
  and pom.xml.

## Build and Run in the IDE

Use the registered project's IDE actions:

- Clean and build the project.
- Run the test suite through the IDE; tests tagged `manual` are excluded by default.
- Launch a sandbox NetBeans IDE with the module installed through the IDE.
- Build a `.nbm` plugin archive through the IDE.

Notes:
- `pom.xml` defines `<excluded.groups>manual</excluded.groups>`.
- There is no CI configuration in this repository; verify changes locally through the IDE.

## Repository Layout

```
pom.xml                         Project configuration and dependency versions
src/main/java/...               Module source code
src/main/nbm/manifest.mf        NetBeans module manifest (OpenIDE-Module headers)
src/main/resources/             Bundle.properties, icons, HTML templates,
                                META-INF/services (ServiceLoader registrations)
resourses/                      Extra icons (note: directory name is spelled
                                "resourses" intentionally; do not rename)
lib/                            Locally installed jar artifacts (e.g.
                                org-openide-awt SNAPSHOT); do not edit
readme.md                       User-facing feature list
```

Package layout under `com.crodar.localaiagent`:

| Package | Purpose |
|---|---|
| `UI` | TopComponent (`AgentControlTopComponent` + `.form`), actions, status indicators |
| `action` | NetBeans actions (e.g. `NewAgent`) |
| `provider` | LLM providers (`Provider` abstract base, `OpenAi`, `LlamaCpp`), `ProviderRegistry`, `LocalToolProvider` (langchain4j tools), custom HTTP client |
| `service` | `Assistant` (langchain4j AiServices), rendering (`HtmlRender`, `HtmlModifer`), editor tab glue |
| `service.toolchain` | Agent-operable project tools: `ReadToolchain`, `WriteUpdateToolchain`, `OperationalToolchain`, `IdeToolchain`, `ProjectToolchain` (base: `AbstractToolchain`) |
| `service.projects` | `ProjectRegistry`, `RegisteredProject`, `ProjectResource`: the list of projects available to the agent (safe names, main project, change notices) |
| `service.resources` | `ResourceRegistry`, `GrantedResource`, `Resource`: user-granted virtual resources, display paths and revocation API |
| `settings` | Options API panels (`BaseSettingsPanel`, `ProvidersPanel`, `FileFilterPanel` + `.form` files), `SettingsProvider` static config facade |
| `settings.provider` | Provider settings panels and model import/capability persistence (`ProviderOpenAi`, `ProviderLlamaCpp`, `ModelCapabilityService`, `ModelTable`) |

## Architecture Notes

### Providers
- `Provider` is an abstract base for LLM backends. It holds a streaming
  `OpenAiStreamingChatModel`, `MessageWindowChatMemory`, thought/response
  `StringBuilder` buffers (guarded by `bufferLock`), and token statistics.
- Providers are discovered via `java.util.ServiceLoader`. When adding a new
  provider class you **must** register it in
  `src/main/resources/META-INF/services/com.crodar.localaiagent.provider.Provider`
  and give it a no-arg constructor (it is instantiated reflectively by
  `ProviderRegistry.build(String key)`, keyed by simple class name).
- Runtime providers do **not** discover media capabilities over HTTP. They read
  the selected model's saved `input_modalities` through
  `settings.provider.ModelCapabilityService`; missing or malformed settings
  produce unknown capabilities and fail closed for media.

### Toolchain (agent tools)
- An agent window works with a **list of projects**, not a single active
  project: `ProjectRegistry` (package `service.projects`) is owned by the UI
  top component, insertion ordered (the first added project is the MAIN one),
  and injected into providers/toolchains alongside `ResourceRegistry`.
- All project file access goes through `AbstractToolchain.resolveForOperations`
  / `resolveForCreate`, which resolve paths in this order:
  1. granted virtual paths (`/tmp{hash}/...`) via `ResourceRegistry`;
  2. project-prefixed paths (`{safeProjectName}/...`) inside the matching
     registered project root;
  3. unprefixed paths inside the MAIN project (rejected when no project is
     available).
  Paths escaping a root via `..` are rejected in every branch.
- **Security invariant: hidden/read-only filters apply ALWAYS and to EVERY
  path**, including granted virtual paths (grants no longer bypass filters):
  hidden segments are unreachable, read-only segments deny writes/creates.
  Never weaken this in any new tool.
- **Security invariant: a granted FILE resolves only to the granted file
  itself.** Folder grants open the folder and its descendants; granting a
  single file never exposes its containing folder (no browsing, no sibling
  files, no creation inside it). Grant the folder itself to open the folder.
- Safe project names are deterministic (`sanitizedDisplayName_shortHash` of
  the absolute root path); granted resources inside projects are displayed
  with the safe-name scheme (`{safeName}/relative/path`) in the UI.
- **Model-facing output never exposes absolute filesystem paths**: state
  notifications, `listProjects`/`listGrantedResources` and the revocation
  log contain only display/safe names and virtual paths (`/tmp{hash}/...`).
- Revocation (grants and projects) is user-initiated via the top component's
  public API; every change bumps a version counter so providers announce the
  state change into chat history (revoked access + new available state).
- Resource access changes are announced as a separate text-only `UserMessage`
  inserted into chat history before the next user request. The notice lists
  available and revoked resources only; it must not inline file contents.
  Granting access does not attach resources automatically: the agent decides
  which resources to read and uses the appropriate read tool.
- Text read tools must reject non-text files before UTF-8 decoding. Binary and
  media contents must never be returned through text tools.
- Image and PDF readers create typed multimodal `ToolExecutionResult` payloads
  (`ImageContent` and `PdfFileContent`). DOC, DOCX, ODT, and RTF return explicit
  unsupported metadata because this transport has no generic `DocumentContent`.
- `ToolExecutor` in langchain4j 1.26.0 is text-only. `MediaResultRegistry` and the providers' `AfterToolExecutionEvent` adapter deliver typed payloads as separate multimodal `UserMessage` instances; never stringify media payloads. Audio/video readers remain explicit stubs.
- After changing filter semantics, remember `reloadFileFilters()` re-reads
  settings from `SettingsProvider`.

### IDE completion tools
- `ideCompletionAt` opens the source document, resolves Java sources to
  `JavaSource.Phase.RESOLVED`, and queries providers registered for the
  document MIME type.
- NetBeans completion tasks can be asynchronous (`AsyncCompletionTask`).
  Create and query tasks on the EDT, but wait for the result set's own
  `isFinished()` state on a worker thread with a bounded timeout. Never call
  `finish()` manually: the completion task owns result-set completion.
- Keep completion output compact for model consumption: prefer the actual
  insert prefix for names, convert HTML documentation/tooltips to plain text,
  return only short excerpts, and omit empty documentation fields. The
  default hint limit is 20; callers may request more explicitly.
- Provider diagnostics must not expose absolute filesystem paths.


### UI
- `AgentControlTopComponent` is the main window; chat output is rendered as
  HTML inside a JavaFX WebView (templates: `ui.html`, `ui_row.html`,
  `ui_row_wrapper.html`; Markdown rendered with commonmark).
- Streaming updates arrive via `Provider.UIUpdate` callbacks and Flow
  subscriptions; `stopCommunication()` cancels the current stream. UI updates
  must be dispatched on the EDT (Event Dispatch Thread).
- `.form` files are NetBeans GUI Builder forms paired with their `.java`
  classes. Edit both consistently; keep field names in sync, and avoid
  reformatting `.form` XML gratuitously.
- Provider model tables use `ModelTable`. Its `Input` and `Output` columns
  display UI symbols only; record `toString()` values are never rendered. Each
  cell tooltip lists the corresponding raw modality array. Both columns are
  not manually editable.

### Settings
- Options panels follow the NetBeans pattern: `XxxPanel` (Swing GUI) +
  `XxxOptionsPanelController` (OptionController). `SettingsProvider` is the
  static facade for reading/writing configuration.
- Model metadata and media capabilities are imported only by the **Import
  models** action in `settings.provider`. The raw `architecture.input_modalities`
  and `architecture.output_modalities` arrays are saved as each model row's
  `input_modalities` and `output_modalities` JSON arrays.
- UI symbols are derived only for display in both Input and Output columns:
  text `▤`, image `◉◉`, video `►`, audio `♪`, and document/PDF `🗎`.
  Output modalities are informational and do not change runtime input media
  checks. Missing or empty modalities produce a blank cell and no capabilities
  tooltip.
- There is intentionally no live refresh of an already open agent window after
  applying settings. Reopen the agent window to load the updated model list and
  capabilities.
- UI strings belong in the matching `Bundle.properties`
  (`OpenIDE-Module-Localizing-Bundle` / `Bundle.properties` mechanism), not
  hardcoded in Java.

## Conventions

- Every new Java file starts with the existing Apache License 2.0 header used
  throughout the project (see any source file for the exact template).
- Follow existing style: 4-space indentation, `record` types for value holders,
  sealed interfaces for result types (see `PathResult` / `NewPathResult`).
- Javadoc is present on public API; keep it updated in English.
- Dependencies and versions are centralized in `pom.xml` `<properties>`; do not
  hardcode versions in `<dependency>` blocks when a property exists.
- Do not add OSGi-style dependency metadata: the build uses
  `useOSGiDependencies=false`.
- Icons live next to the code in `src/main/resources` (mirroring the package
  path) and in `resourses/` at the root; reference them by NetBeans icon path.

## Testing

- JUnit 5 + Mockito (`mockito-core`, with the inline mock maker supporting
  static mocking). Test scope only.
- Tag long-running/manual tests with the `manual` group so they stay excluded
  from the default `./mvnw test` run.
- Capability tests must cover response parsing, saved-settings round trips,
  UI symbol formatting, raw-modality tooltips, and fail-closed behavior.

## Things to Avoid

- Do not rename the `resourses` directory or reorganize package structure
  without being asked.
- Do not change `openide.version`, the NetBeans module manifest requirements,
  or the `publicPackages` (`javafx.**`) in `pom.xml` casually; these affect
  module dependencies and IDE compatibility.
- Do not bypass `ProviderRegistry`/`ServiceLoader` to hardcode provider
  selection.
- Do not add runtime model-capability HTTP discovery or a runtime capability
  cache; the settings import is the only discovery path.

## Sound notifications and agent termination

- Sound notifications are disabled by default. The default preset is `Sound1`;
  `Sound1`, `Sound2`, and `Sound3` map to `sound1.wav`, `sound2.wav`, and
  `sound3.wav`, respectively.
- Bundled sounds live under
  `src/main/resources/com/crodar/localaiagent/sounds/` so Maven includes them
  in the module archive. Keep the root `resourses/` directory for its existing
  icons.
- Settings previews use the values currently shown in `BaseSettingsPanel`.
  Completion notifications use saved `SettingsProvider` values. A non-blank
  custom path takes precedence over the preset.
- Custom sound paths are OS-native paths. Expand a leading current-user `~`
  path using `user.home`; do not add a file chooser. Windows drive paths and
  relative paths remain supported by `java.nio.file.Path`.
- Play WAV files asynchronously with `javax.sound.sampled`; audio failures
  must not interrupt agent completion or settings persistence.
- Manual termination must cancel the provider subscription through
  `aiProvider.stopCommunication()` and restore the UI without playing a
  completion sound. Do not add separate HTTP, tool, or timer cancellation
  logic unless the provider subscription contract requires it.
- Within this sound-notification change, correct the sound setting identifier
  and the `sendUIUnLock` callback spelling, including `.form` and bundle keys.
  Do not perform an unrelated repository-wide typo cleanup.
- IDE clean-and-build may not execute the full test lifecycle. Use the IDE test action for final verification, especially after renaming public callbacks or interfaces.
- If a custom sound cannot be decoded or played during agent completion
  (including unsupported formats, missing files, or unavailable audio lines),
  playback must fall back to the currently selected preset so completion does
  not remain silent. Settings previews must not use this fallback: they attempt
  only the custom sound. A fallback failure must not propagate to the UI.
- Completion sound is requested before `stopRendering()` cancels the provider subscription. A synchronous playback-setup failure falls back to `Sound1` and must not prevent UI cleanup.

## Request lifecycle state machine

- The component has one active request lifecycle. A new request cannot be started until the previous request has completely finished and the component has returned to `IDLE`.
- States are `IDLE`, `STARTING`, `RUNNING`, `COMPLETING`, `ERROR_FINISHING`, and `CANCELLING`.
- `IDLE` waits for a user request. `STARTING` starts the request; after `aiProvider.request()` returns successfully, the component transitions to `RUNNING`.
- `RUNNING` renders the accumulated provider buffers.
- `COMPLETING` represents normal agent completion (`onComplete()`); play the completion sound when sound notifications are enabled.
- `ERROR_FINISHING` represents an error or abnormal completion (`onError()` or a low-level backend timeout); handle/display the error and play the completion sound when sound notifications are enabled.
- `CANCELLING` represents user-requested termination; cancel the request without playing a completion sound.
- Finalization states perform cleanup and transition to `IDLE` via `RETURN_TO_IDLE` only after provider completion/cancellation and all request-related background work have finished or been cancelled.
- `canReturnToIdle()` identifies states from which `RETURN_TO_IDLE` can be applied.
- `requestStateTimer` is a non-blocking, EDT-based polling state machine. It periodically checks pending events and state and performs allowed transitions; it does not wait or block the EDT. One timer is sufficient for event processing and buffer rendering.
- Provider callbacks must enqueue events for EDT processing; they must not directly change UI state.
- There is no application-level request timeout. The agent may run for as long as required. A low-level backend timeout is handled as `ERROR_FINISHING`. Waiting for the user does not start an automatic timeout; the user can terminate the request through `CANCELLING`.

## Symbol metadata and Javadoc tools

- Symbol metadata and Javadoc retrieval are separate tool contracts.
- `ideSymbolInfo` returns symbol/type metadata: names, context, and safe source
  paths. Its result does not contain a `Documentation` field.
- `ideSymbolJavadoc` is a separate documentation tool. It returns documentation
  text only when it can be read from actual project sources, dependency source
  artifacts, or JDK source archives.
- External JDK symbols are supported through real JDK source artifacts when
  available. Documentation must never be invented; if no source artifact is
  available, the tool returns an explicit unavailable message.
