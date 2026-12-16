# AGENT_PROGRESS.md — Progress Tracker

Mark each step `[x]` when completed. Keep this file in sync with AGENT_PLAN.md.

Current status: Phases 1-5 implemented and repaired (UI file corruption
fixed); Phase 6 (tests) in progress.

## Phase 1 — Resource registry

- [x] Create `service/resources/ResourceRegistry.java` (grant / resolve /
      isVirtualPath / grantedVirtualPaths / revokeAll)
- [x] Implement virtual-root computation with common-ancestor grouping
      (SHA-256, first 8 hex chars, `/tmp{hash}` format)
- [x] Expose registry via `LocalToolProvider.getResourceRegistry()` and pass
      it to all toolchains (also: `setActiveProject` revokes grants)

## Phase 2 — UI display fix

- [x] Replace `DefaultListModel<FileObject>` rendering with readable paths
      (string model `DefaultListModel<String>` + parallel
      `List<GrantedResource>`; `.form` TypeParameters synced to `<String>`)
- [x] Display rules: project-relative inside project, absolute outside,
      folders end with `/` (static helper
      `ResourceRegistry.displayPathOf`)
- [x] `addContextFile` grants the resource to the registry (dedupe kept)
- [x] Repair corrupted `AgentControlTopComponent.java`: removed duplicate
      `DefaultListModel<FileObject> addedFiles` declaration, removed stray
      closing brace after `addContextFile`, restored missing
      `setActiveProject(Project)` method signature (orphaned body), dropped
      the duplicated `setActiveProject` call, declared missing
      `lastUserMessage` field; file re-validated with IDE parser
- [x] Extend `Assistant` with dynamic system message method
      (NOTE: implemented via `@SystemMessage("{dynamicSystemMessage}")`
      method template + `@V` parameter, because langchain4j supports
      dynamic system prompts through templates; a null notice falls back
      to the plain `chatFlow(prompt, params)` overload)
- [x] Thread the notice through `Provider.request` / `OpenAi` / `LlamaCpp`
      (`request(prompt, systemNotice, reasoning, callback)` +
      `Provider.selectChatFlow` / `composeSystemPrompt`)
- [x] Remove file-content reading loop from `jRunButtonActionPerformed`
      (also removed the now-unused `fenceFor` helper)
- [x] Build resource notice text (list of virtual paths) when registry
      is non-empty

## Phase 4 — Toolchain virtual-path resolution

- [x] `AbstractToolchain` resolves granted `/tmp{hash}/...` paths before
      project-root resolution (grants bypass root/filter restrictions)
- [x] Update `@Tool` descriptions to mention granted virtual paths
- [ ] Verify all operations work inside a granted folder (read, write,
      create, replace/insert/delete lines, append, delete, move, copy,
      validate) — resolution is generic; unit tests in progress (Phase 6)
- [x] Translate Russian Javadoc in `AbstractToolchain` and `LocalToolProvider`
      to English (also fixed `WriteUpdateToolchain.createFolder` which used
      `FileUtil.createFolder(activeProject...)` — broken for virtual paths)
- [x] Review of `service/toolchain` files (parser validation + requirements
      compliance): fixed duplicate `@Tool` on `OperationalToolchain.deleteFile`
      (kept the variant with the granted virtual path hint), filled the empty
      class Javadoc in `OperationalToolchain`, and removed the unsafe
      arbitrary-absolute-path fallback in `ReadToolchain.resolveForRead`
      (security invariant: only project-relative or granted paths allowed);
      all five toolchain files re-validated with the IDE parser

## Phase 5 — `projectTree` with optional path

- [x] `ReadToolchain.projectTree(String path)` — empty path = whole project;
      resolve granted folder / project-relative folder
- [x] (Optional) `IdeToolchain.listInvalidFiles` optional path parameter

## Phase 6 — Verification

- [ ] Unit tests: `ResourceRegistryTest` (grouping, prefix matching, revoke)
- [ ] Unit tests: toolchain resolution for virtual paths and filters
- [ ] Translate remaining Russian comments in `pom.xml` to English
      (language policy)
- [ ] `./mvnw clean install` passes
- [ ] Manual run-ide check (drag file+folder, clean list, no content in
      prompt, agent reads/writes granted folder via virtual paths)
## Refactor — ResourceRegistry as single source of truth (UI-owned)

Follow-up to Phases 1-2: granted resources are now stored solely in
`ResourceRegistry`, owned by `AgentControlTopComponent` and injected into
every provider, so grants survive provider rebuilds.

- [x] `GrantedResource` extended to `(file, displayPath, virtualRoot)`
- [x] `ResourceRegistry` stores `GrantedResource` records: `grant()` returns
      the record and dedupes by path; display path computed from the registry
      project context (`setActiveProject(Project)`); new UI accessors
      `grantedResources()` / `grantedDisplayPaths()`; removed the unused
      `displayPathOf(FileObject, Project)` overload
- [x] Ownership/injection: TopComponent owns the registry; `buildProvider`
      injects it via `Provider.setResourceRegistry(...)` before `init()`;
      `LocalToolProvider(ResourceRegistry)` accepts injection (private
      fallback registry when null) and propagates replacements to toolchains
- [x] TopComponent: removed the `grantedResources` list and the `ArrayList`
      import; `addedFiles` (`DefaultListModel<String>`) is rebuilt from the
      registry via `refreshGrantedList()`; `addContextFile` only calls
      `grant(...)` (fixes the desync when `aiProvider == null`: the file was
      listed but never granted)
- [x] Fixed lost-grants-on-model-switch: `jRunButtonActionPerformed` reuses the
      pre-built `aiProviderTmp` (built with the shared registry) instead of
      rebuilding a provider with an empty registry
- [x] `LocalToolProvider.setActiveProject` now sets the registry display
      context before revoking grants
- [x] All changed files re-validated with the IDE parser
- [ ] `./mvnw clean install` (run locally; no shell available to the agent)
- [ ] Unit tests for the new API (grant returns record + dedupe, display
      paths from registry project context) — fold into Phase 6
## Bugfix — Agent claims "no file access" despite granted resources

Reported symptom: after dragging files into the chat and asking "which files
do you have access to", the agent answers that it has no access to files or
the project.

Root causes found and fixed:

- [x] CRITICAL race: `jRunButtonActionPerformed` called `resourceRegistry.revokeAll()`
      synchronously right after `aiProvider.request(...)`, but the request is an
      async stream — tool executions happen later, when the registry is already
      empty, so every `/tmp{hash}/...` path failed to resolve and the model
      concluded it had no access. Fix: grants are now revoked only when the
      stream completes/errors (in the `UIUpdate.senUIUnLock` callback, via
      `SwingUtilities.invokeLater` for the UI list refresh).
- [x] Toolchain silently disabled after provider rebuilds: `toolsEnabled`
      defaults to `false` in `LocalToolProvider` and was never carried over to
      newly built providers (`initAiModel` on startup, `buildProvider` on model
      switch), and `jUseToolchainActionPerformed` only updated `aiProvider`, not the
      pending `aiProviderTmp` swap. Fix: `buildProvider` applies
      `jUseToolchain.isSelected()` to the new provider; the checkbox handler
      updates both providers (with null-guards).
- [x] System notice listed only virtual roots (`/tmp{hash}`), so the model had
      no idea which files were granted. Fix: new
      `ResourceRegistry.grantedVirtualEntries()` returns the full virtual path
      of every granted resource (folder -> root; file -> root + name); the
      notice now lists those entries.
- [x] Removed the unused `LocalToolProvider tt` leftover in `LlamaCpp.init`.
- [x] All changed files re-validated with the IDE parser.
- [ ] `./mvnw clean install` (run locally; no shell available to the agent)
- [ ] Manual check: drag file + folder, ensure "Use toolchain" is checked,
      ask "which files do you have access to" — the agent should list the
      `/tmp{hash}/...` entries and read them via `readFile`/`projectTree`.

Note for manual testing: the "Use toolchain" checkbox must be ticked — with it
unticked the provider exposes zero tools and the agent cannot touch any files
by design.
## Refactor 2 — Notice in chat history, provider owns prompt building

Supersedes the "dynamic system message" approach from Phases 2-3 (the
`@SystemMessage("{dynamicSystemMessage}")` overload is removed).

Agreed design: the user grants files once per session; grants are NOT
revoked on send (revocation on active-project change stays); the provider
inserts the granted-resource notice into chat history before the user
message, once per registry state.

- [x] `ResourceRegistry`: version-counter notice state —
      `grantVersion` (incremented on every new grant), `notifiedVersion`,
      `isNoticePending()`, `markNoticeDelivered()`, `resetNoticeState()`;
      `revokeAll()` javadoc updated (no longer called on send).
- [x] `Provider`: `request(prompt, reasoning, callback)` — `systemNotice`
      parameter removed; new `insertResourceNotice()` (inserts the notice
      into `chatMemory` when pending), `composeResourceNotice(entries)`,
      `buildNoticeMessage(notice)`; removed `composeSystemPrompt` and
      `selectChatFlow` (plain `chatFlow` only).
- [x] `ResourceNoticeKind` enum (`SYSTEM_MESSAGE`, `USER_MESSAGE`) reserved
      in `Provider`: USER_MESSAGE has no implementation yet and throws
      `UnsupportedOperationException`; a future per-model setting may select
      the kind.
- [x] `Assistant`: removed the `@SystemMessage("{dynamicSystemMessage}")`
      template overload and its imports.
- [x] `OpenAi` / `LlamaCpp`: new `request` signature; call
      `insertResourceNotice()` before subscribing; `init()` calls
      `resetResourceNoticeState()` so a provider with fresh chat memory
      (model switch) receives the notice again.
- [x] `AgentControlTopComponent.jRunButtonActionPerformed`: prompt/notice
      building removed (component knows nothing about prompt building);
      no `revokeAll()` on send; callback only unlocks the UI.
- [x] All changed files re-validated with the IDE parser.
- [ ] `./mvnw clean install` (run locally; no shell available to the agent)
- [ ] Manual check: grant file(s) once, ask "which files do you have access
      to" across several turns — the model should keep answering from the
      history notice; switch model mid-session — notice must be re-inserted;
      change active project — grants revoked (existing behavior kept).
## Refactor 2 fix — notice as user message (SystemMessage does not work)

Finding: langchain4j replaces the assistant-level system message instead of
adding a second system message to history, so `SystemMessage.from(notice)`
in chat memory never reached the model as an extra message.

- [x] `Provider.buildNoticeMessage` now returns `UserMessage.from(notice)`;
      default `resourceNoticeKind = USER_MESSAGE`; the reserved (throwing)
      branch is now `SYSTEM_MESSAGE` (possible future per-model setting).
- [x] Notice format per spec: header "Notice: you do not need to respond to
      this message. The user has granted you access to the following file
      resources:" then one line per resource as `{file|dir} {virtualPath}`
      (folder -> `dir`, file -> `file`).
- [x] `ResourceRegistry`: `grantedVirtualEntries()` replaced by public static
      `virtualPathOf(GrantedResource)`; the provider formats the lines from
      `grantedResources()` records (kind + virtual path).
- [x] Javadoc wording updated (notice is a user message, not a system one).
- [x] All changed files re-validated with the IDE parser.
- [ ] `./mvnw clean install` (run locally; no shell available to the agent)
- [ ] Manual check: grant file + folder, verify the model receives one user
      message with `file`/`dir` lines and does not respond to the notice;
      verify the notice is not duplicated on the next turns (version counter).