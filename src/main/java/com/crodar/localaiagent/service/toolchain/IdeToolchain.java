/*
 * Copyright 2026 Danil.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.crodar.localaiagent.service.toolchain;

import com.crodar.localaiagent.service.projects.RegisteredProject;
import com.crodar.localaiagent.service.toolchain.ide.IdeDocumentationService;
import com.crodar.localaiagent.service.toolchain.ide.IdeJavadocService;
import com.crodar.localaiagent.service.toolchain.ide.IdeSearchService;
import com.crodar.localaiagent.service.toolchain.validation.ScanOutcome;
import com.crodar.localaiagent.service.toolchain.validation.SourceFileTypes;
import com.crodar.localaiagent.service.toolchain.validation.ValidationService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.netbeans.spi.project.ActionProvider;
import org.openide.filesystems.FileObject;

/**
 * Toolchain for IDE-backed project operations: builds, parser validation,
 * full-text search, completion hints, symbol metadata, and source documentation.
 *
 * <p>Path resolution and access filters stay in {@link AbstractToolchain}.
 * Validation uses the {@code validation} subpackage; search and documentation
 * use the {@code ide} subpackage. Validation problems are reported as character
 * offsets into the file (start/end), not line numbers; files without a
 * registered parser are reported as "not validated", never as "valid".</p>
 *
 * @author Danil
 */
public class IdeToolchain extends AbstractToolchain {

    private final ProjectBuildService projectBuildService = new ProjectBuildService();
    private final IdeSearchService ideSearchService = new IdeSearchService();
    private final IdeDocumentationService ideDocumentationService = new IdeDocumentationService();
    private final IdeJavadocService ideJavadocService = new IdeJavadocService();

    @Tool("Build a registered NetBeans project using the IDE's standard build action. projectName must be the safe project name/prefix returned by listProjects; no main-project fallback is used. Returns the build status and at most the last 4 KB of output; absolute paths inside the target project are made relative")
    public String buildProject(@P("safe project name/prefix returned by listProjects") String projectName) {
        return build(projectName, ActionProvider.COMMAND_BUILD, "build");
    }

    @Tool("Clean and build a registered NetBeans project using the IDE's standard clean-and-build action. projectName must be the safe project name/prefix returned by listProjects; no main-project fallback is used. Returns the build status and at most the last 4 KB of output; absolute paths inside the target project are made relative")
    public String cleanAndBuildProject(@P("safe project name/prefix returned by listProjects") String projectName) {
        return build(projectName, ActionProvider.COMMAND_REBUILD, "clean-and-build");
    }

    private String build(String projectName, String command, String operation) {
        if (projectRegistry == null || projectName == null || projectName.isBlank()) {
            return "Project name is empty. Use a safe project name returned by listProjects";
        }
        RegisteredProject registeredProject = projectRegistry.findBySafeName(projectName).orElse(null);
        if (registeredProject == null) {
            return "Project is not registered. Use a safe project name returned by listProjects";
        }
        ProjectBuildService.BuildResult result = projectBuildService.build(registeredProject, command);
        StringBuilder text = new StringBuilder();
        text.append("Project: ").append(registeredProject.safeName()).append('\n');
        text.append("Operation: ").append(operation).append('\n');
        text.append("Status: ").append(result.status()).append('\n');
        if (result.error() != null) {
            text.append("Error: ").append(result.error()).append('\n');
        }
        text.append("Output (last 4 KB):\n");
        text.append(result.outputAvailable() ? result.output() : "Unavailable");
        return text.toString();
    }

    @Tool("Validate file: check with IDE parser that file contains no code errors. Use it after creating or changing a file to make sure it is valid. Path may be {projectName}/relative/path, main-project-relative or a granted virtual path (/tmp...). Each reported problem contains a character offset range in the file (start-end), not a line number")
    public String validateFile(@P("path to file to validate") String path) {
        return switch (resolveForOperations(path)) {
            case AbstractToolchain.PathResult.Err err -> err.message();
            case AbstractToolchain.PathResult.Ok ok -> {
                if (ok.file().isFolder()) {
                    yield "Path is a directory: " + path;
                }
                yield ValidationService.validate(ok.file()).describe(path);
            }
        };
    }

    @Tool("Get list of invalid files: walks the tree from the main project root (or from an optional folder path: {projectName}/..., main-project-relative, or granted /tmp...) and validates every source file with the IDE parser. Each reported problem contains a character offset range in the file (start-end), not a line number")
    public String listInvalidFiles(
            @P(value = "optional path: {projectName}/relative folder, main-project-relative folder or granted /tmp... path; empty means the whole main project", defaultValue = "") String path,
            @P(value = "max amount of files to check", defaultValue = "500") Integer maxFiles
    ) {
        ScanRoot root = resolveScanRoot(path);
        if (root.error() != null) {
            return root.error();
        }
        int limit = (maxFiles != null && maxFiles > 0) ? maxFiles : ValidationService.DEFAULT_SCAN_LIMIT;
        ScanOutcome outcome = ValidationService.scan(root.folder(), this::isSkippable, limit);
        return outcome.describe();
    }

    @Tool("Search literal text in parser-supported project files. Matching is case-insensitive. Path may be {projectName}/relative/path, main-project-relative, or a granted virtual path (/tmp...); empty means the whole main project")
    public String fullTextSearch(
            @P("literal text to find") String query,
            @P(value = "optional file or folder path: {projectName}/relative/path, main-project-relative, or granted /tmp... path; empty means the whole main project", defaultValue = "") String path,
            @P(value = "maximum number of matches", defaultValue = "100") Integer maxResults,
            @P(value = "maximum number of parser-supported files to search", defaultValue = "500") Integer maxFiles
    ) {
        if (query == null || query.isBlank()) {
            return "Search query is empty";
        }
        SearchRoot root = resolveSearchRoot(path);
        if (root.error() != null) {
            return root.error();
        }
        try {
            return ideSearchService.search(
                    root.file(), query, positiveOrDefault(maxFiles, 500),
                    positiveOrDefault(maxResults, 100), this::isSkippable).describe();
        } catch (RuntimeException ex) {
            return "IDE full-text search failed";
        }
    }

    @Tool("Return concise IDE completion hints at a source position using the completion providers registered for the file's language. Returns MIME type, registered/queried provider counts, provider classes, and distinguishes missing providers, missing tasks, provider failures, and providers that returned no candidates. Documentation and tooltips are short plain-text excerpts without HTML. Supports source languages with NetBeans editor completion providers. Path may be {projectName}/relative/path, main-project-relative, or a granted virtual path (/tmp...); use a project-prefixed path for a non-main project because unprefixed paths resolve in the main project")
    public String ideCompletionAt(
            @P("path to source file") String path,
            @P("1-based line number") Long line,
            @P("1-based column number") Long column,
            @P(value = "maximum number of hints", defaultValue = "20") Integer maxItems
    ) {
        if (line == null || column == null || line < 1 || column < 1
                || line > Integer.MAX_VALUE || column > Integer.MAX_VALUE) {
            return "Invalid source position: line and column must be positive 32-bit values";
        }
        var result = resolveForOperations(path);
        if (result instanceof AbstractToolchain.PathResult.Err err) {
            return err.message();
        }
        FileObject file = ((AbstractToolchain.PathResult.Ok) result).file();
        if (file.isFolder()) {
            return "Path is a directory: " + path;
        }
        RegisteredProject owner = projectRegistry == null
                ? null : projectRegistry.findByPath(file).orElse(null);
        try {
            return ideDocumentationService.completionAt(
                    owner, file, line.intValue(), column.intValue(),
                    positiveOrDefault(maxItems, 20), this::isSkippable);
        } catch (RuntimeException | LinkageError ex) {
            return "IDE completion failed";
        }
    }

    @Tool("Find symbol or class information in a registered project using NetBeans Jumpto symbol and type providers. Returns source metadata only; Javadoc text is available through ideSymbolJavadoc. projectName must be the safe project name/prefix returned by listProjects; no main-project fallback is used")
    public String ideSymbolInfo(
            @P("safe project name/prefix returned by listProjects") String projectName,
            @P("symbol or class name to find") String symbol,
            @P(value = "maximum number of results", defaultValue = "50") Integer maxResults
    ) {
        if (projectName == null || projectName.isBlank()) {
            return "Project name is empty. Use a safe project name returned by listProjects";
        }
        if (symbol == null || symbol.isBlank()) {
            return "Symbol is empty";
        }
        if (projectRegistry == null) {
            return "No project is available. Add a project to the agent";
        }
        RegisteredProject project = projectRegistry.findBySafeName(projectName).orElse(null);
        if (project == null) {
            return "Project is not registered. Use a safe project name returned by listProjects";
        }
        try {
            return ideDocumentationService.symbolInfo(
                    project, symbol, positiveOrDefault(maxResults, 50), this::isSkippable);
        } catch (RuntimeException | LinkageError ex) {
            return "IDE symbol information lookup failed";
        }
    }

    @Tool("Return Javadoc documentation for a symbol or class in a registered project. Documentation is read only from actual project sources, dependency source artifacts, or JDK source archives; unavailable documentation is reported explicitly and is never invented. projectName must be the safe project name/prefix returned by listProjects; no main-project fallback is used")
    public String ideSymbolJavadoc(
            @P("safe project name/prefix returned by listProjects") String projectName,
            @P("fully qualified symbol or class name to find") String symbol,
            @P(value = "maximum number of results", defaultValue = "50") Integer maxResults
    ) {
        if (projectName == null || projectName.isBlank()) {
            return "Project name is empty. Use a safe project name returned by listProjects";
        }
        if (symbol == null || symbol.isBlank()) {
            return "Symbol is empty";
        }
        if (projectRegistry == null) {
            return "No project is available. Add a project to the agent";
        }
        RegisteredProject project = projectRegistry.findBySafeName(projectName).orElse(null);
        if (project == null) {
            return "Project is not registered. Use a safe project name returned by listProjects";
        }
        try {
            return ideJavadocService.javadoc(
                    project, symbol, positiveOrDefault(maxResults, 50), this::isSkippable);
        } catch (RuntimeException | LinkageError ex) {
            return "IDE Javadoc lookup failed";
        }
    }

    private static int positiveOrDefault(Integer value, int defaultValue) {
        return value != null && value > 0 ? value : defaultValue;
    }

    /**
     * Files and folders the project-wide scan never looks at: user-hidden
     * segments plus VCS and build output. Everything else (including the hidden
     * and read-only rules of the path resolution) stays owned by
     * {@link AbstractToolchain}.
     *
     * @param file file or folder to check
     * @return {@code true} if the entry must be skipped
     */
    private boolean isSkippable(FileObject file) {
        return isHiddenSegment(file.getNameExt())
                || SourceFileTypes.isAlwaysSkippedFolder(file.getNameExt());
    }

    /**
     * Folder a project-wide scan starts from.
     *
     * @param folder resolved folder, {@code null} when the path did not resolve
     * @param error message explaining why the path did not resolve, {@code null}
     * on success
     */
    private record ScanRoot(FileObject folder, String error) {

    }

    private record SearchRoot(FileObject file, String error) {

    }

    /**
     * Resolves the scan root: an empty path means the main project root; any
     * other path goes through the regular path resolution ({@code
     * {projectName}/..., main-project-relative or granted virtual paths).
     *
     * @param path optional folder path, may be {@code null} or blank
     * @return resolved folder, or the resolution error
     */
    private ScanRoot resolveScanRoot(String path) {
        if (path == null || path.isBlank()) {
            var main = mainProject();
            if (main.isEmpty()) {
                return new ScanRoot(null, "No project is available. Add a project to the agent");
            }
            return new ScanRoot(main.get().projectRoot(), null);
        }
        // resolveForOperations handles granted virtual paths, project-prefixed
        // paths and the main-project fallback in one place.
        var result = resolveForOperations(path);
        if (result instanceof AbstractToolchain.PathResult.Err err) {
            return new ScanRoot(null, err.message());
        }
        FileObject file = ((AbstractToolchain.PathResult.Ok) result).file();
        if (!file.isFolder()) {
            return new ScanRoot(null, "Path is not a folder: " + path);
        }
        return new ScanRoot(file, null);
    }

    /**
     * Resolves a file or folder for full-text search. Unlike validation scans,
     * a single file is a valid search root.
     *
     * @param path optional file or folder path
     * @return resolved root, or the resolution error
     */
    private SearchRoot resolveSearchRoot(String path) {
        if (path == null || path.isBlank()) {
            var main = mainProject();
            if (main.isEmpty()) {
                return new SearchRoot(null, "No project is available. Add a project to the agent");
            }
            return new SearchRoot(main.get().projectRoot(), null);
        }
        var result = resolveForOperations(path);
        if (result instanceof AbstractToolchain.PathResult.Err err) {
            return new SearchRoot(null, err.message());
        }
        return new SearchRoot(((AbstractToolchain.PathResult.Ok) result).file(), null);
    }
}
