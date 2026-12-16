# AGENT_PLAN.md — Plan: Virtual Resource Access for the Agent

Task: extend the "add files/folders" mechanism of `AgentControlTopComponent`
so that added resources are (1) displayed cleanly, (2) exposed to the model
under hashed virtual paths instead of real paths, (3) announced via a system
message instead of being inlined into the prompt, and (4) fully usable by the
toolchain (read/write/create/delete/move/copy/validate), with `projectTree`
accepting a path.

All new code, comments, and user-facing strings must be in English
(see AGENTS.md language policy). Preserve toolchain security invariants:
paths never escape the project root or hidden/read-only filters — except
explicitly user-granted resources, which are intentional grants.

---

## Phase 1 — Resource registry (new class)

New file: `src/main/java/com/crodar/localaiagent/service/resources/ResourceRegistry.java`

Responsibilities:
- Store granted resources: virtual prefix -> granted `FileObject`, plus
  virtual-path -> real-path mapping.
- Compute the virtual root for each added resource:
  - For a file: common ancestor = parent folder.
  - For a folder: the folder itself.
  - Resources sharing the same ancestor folder must share the same virtual
    root (same hash), so the model sees them as related:
    `/home/u/project/file1.txt` and `/home/u/project/data/file4.txt`
    both become `/tmp{hash}/file1.txt` and `/tmp{hash}/data/file4.txt`.
- Hash: SHA-256 of the absolute path of the common ancestor, first 8 hex
  chars. Virtual root format: `/tmp{hash}`.
- API sketch:
  ```java
  public final class ResourceRegistry {
      public void grant(FileObject resource);                 // register + compute virtual root
      public Optional<FileObject> resolve(String virtualPath); // virtual -> real FileObject
      public boolean isVirtualPath(String path);               // path starts with a granted prefix
      public List<String> grantedVirtualPaths();               // list for the system message
      public String virtualRootOf(FileObject resource);        // display helper for UI
      public void revokeAll();                                 // called after send / project change
  }
  ```
- Instance ownership: created inside `LocalToolProvider`, exposed via
  `LocalToolProvider.getResourceRegistry()`. UI writes to it through
  `aiProvider.getToolProvider().getResourceRegistry()`; all toolchains read
  from it (passed in via `AbstractToolchain`).
- Normalization rules: strip leading `/`, unify `\` -> `/`; matching is
  prefix-based on full path segments (no partial segment matches).

## Phase 2 — UI: clean display of added items

File: `UI/AgentControlTopComponent.java`

- Replace `DefaultListModel<FileObject> addedFiles` with a model that renders
  readable text:
  - Keep a parallel `List<GrantedResource>` record (`FileObject file`,
    `String displayPath`), or a `DefaultListModel<String>` of display paths.
  - Set `JAddedFilesList.setCellRenderer(...)` (or store strings directly) so
    the list shows paths, never `FileObject.toString()`.
- Display path rules:
  - Resource inside the active project -> path relative to project root,
    prefixed with the project name (e.g. `myproject/src/main/...`).
  - Resource outside the project -> absolute path.
  - Folders end with `/`.
- `addContextFile(FileObject)` additionally calls
  `getResourceRegistry().grant(fo)` and keeps the `contextFiles` list in sync
  (dedupe by `FileObject`).
- After `jRunButtonActionPerformed` finishes building the prompt: call
  `resourceRegistry.revokeAll()` next to `addedFiles.clear()`.
- Do not touch generated form code except the list model/renderer wiring done
  in the constructor area; keep `.form` and `.java` field names in sync.

## Phase 3 — Prompt: system message instead of full content

Files: `service/Assistant.java`, `provider/Provider.java`,
`provider/OpenAi.java`, `provider/LlamaCpp.java`,
`UI/AgentControlTopComponent.java`

- Extend `Assistant` with a method that accepts a dynamic system message:
  ```java
  Flow.Publisher<AiServiceStreamingEvent> chatFlow(
          @SystemMessage String resourceNotice, // nullable
          @UserMessage String userMessage,
          ChatRequestParameters params);
  ```
  (langchain4j `@SystemMessage` on a method parameter; null value is ignored.)
- `Provider.request(...)` gains a `String systemNotice` parameter (or a small
  record `RequestContext`); `OpenAi`/`LlamaCpp` pass it through.
- `AgentControlTopComponent.jRunButtonActionPerformed`:
  - DELETE the loop that reads file content into the prompt.
  - Build the notice only when the registry is non-empty:
    `"The user granted access to the following resources. Use the given
    virtual paths with your tools to read/write them:"` + list of virtual
    paths (roots and granted entries).
  - Prompt sent to the model = user text only; the notice goes as the
    dynamic system message.
  - `lastUserMessage` (rendered in the UI row) stays the user text only.

## Phase 4 — Toolchain: virtual paths for read/write access

Files: `service/toolchain/AbstractToolchain.java`,
`provider/LocalToolProvider.java`, all four toolchains as needed.

- `LocalToolProvider` constructor: create the `ResourceRegistry` and pass it
  to each toolchain (`AbstractToolchain.setResourceRegistry(ResourceRegistry)`).
- `AbstractToolchain.resolveForOperations` / `resolveForCreate`:
  - First try the registry: if the path (normalized) starts with a granted
    virtual prefix, resolve to the real `FileObject`; on success return
    `Ok(file, readOnly=false)` — user-granted resources bypass the project
    root restriction and the hidden/read-only filters (explicit grant).
  - Otherwise fall back to the existing project-root resolution unchanged.
  - Error messages must mention that both project-relative and granted
    virtual paths are accepted.
- Tool description updates (so the model knows virtual paths are usable):
  - Mention `/tmp{hash}/...` granted paths in `@Tool` descriptions of
    read/write/operate tools.
- Folder grants: since resolution returns the granted folder's `FileObject`,
  every operation inside it works "as in the project" (read, create, write,
  replace/insert/delete lines, append, delete, move, copy, validate) — no
  extra code beyond registry resolution, but add unit coverage for it.
- Translate the existing Russian Javadoc in `AbstractToolchain.reloadFileFilters`
  and `LocalToolProvider.reloadFileFilters` to English (AGENTS.md policy).

## Phase 5 — `projectTree` accepts a path

File: `service/toolchain/ReadToolchain.java`

- Change signature:
  ```java
  @Tool("Return file structure of all project. Optional path parameter limits the tree to a subfolder or a granted virtual resource")
  public String projectTree(@P(value = "optional path: project-relative folder or granted /tmp{hash}/... path; empty means the whole project", defaultValue = "") String path)
  ```
  (keep a no-arg-compatible behavior: empty path -> whole project tree).
- Resolution: registry first (granted folder), then project-relative via
  `resolveForOperations`; reject paths outside grants/project.
- Reuse `buildChildren`; print the granted root name as the tree root.
- Optional (consistency): make `IdeToolchain.listInvalidFiles` accept an
  optional path parameter resolved the same way.

## Phase 6 — Verification

- `./mvnw clean install` must pass.
- Unit tests (JUnit 5, new `src/test/java/...`):
  - `ResourceRegistryTest`: shared-hash grouping, prefix matching, no partial
    segment collisions, `revokeAll`.
  - Toolchain resolution tests (mock project via Mockito): virtual path read
    and write inside a granted folder; project paths still restricted by
    hidden/read-only filters; escapes via `..` still rejected for project paths.
  - UI display path formatting helper test (extract logic into a static
    helper if needed).
- Manual check (`./mvnw nbm:run-ide`): drag file + folder with common root,
  verify list shows clean paths, verify prompt contains no file contents,
  verify agent can read/write inside the granted folder using `/tmp{hash}` paths.

## Out of scope

- Persisting grants across sessions.
- Copying resources to a real temp directory on disk (virtual paths are
  logical aliases only; no filesystem copies are made).
- Changing `.form` layout beyond the list renderer wiring.
---

## Amendment (Refactor 2) — notice via chat history, provider-owned prompts

The dynamic-system-message design of Phases 2-3 is superseded:

- Grants are not revoked on send; they live for the whole session (revocation
  on active-project change remains). Removal of grants will be implemented
  later as a separate feature.
- `AgentControlTopComponent` contains no prompt-building logic at all; it only
  grants resources to `ResourceRegistry` and passes the user text to
  `Provider.request(prompt, reasoning, callback)`.
- `Provider` owns prompt building: before subscribing it inserts a
  granted-resource notice into `chatMemory` (a `SystemMessage` placed right
  before the user message in history), once per registry state. The registry
  tracks this with a version counter (`grantVersion` / `notifiedVersion`):
  `isNoticePending()` / `markNoticeDelivered()` / `resetNoticeState()`.
- `Provider.init()` resets the notice state, so a provider rebuilt with fresh
  chat memory (model switch) receives the notice again.
- `ResourceNoticeKind` (`SYSTEM_MESSAGE` / `USER_MESSAGE`) is reserved in
  `Provider` for models that mishandle two system messages per request;
  USER_MESSAGE is a code-only placeholder (throws), with a possible future
  per-model setting.
- The `Assistant` `@SystemMessage("{dynamicSystemMessage}")` overload,
  `Provider.composeSystemPrompt` and `Provider.selectChatFlow` are removed.