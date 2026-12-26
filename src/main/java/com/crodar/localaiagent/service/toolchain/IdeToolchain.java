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
import com.crodar.localaiagent.service.toolchain.validation.ScanOutcome;
import com.crodar.localaiagent.service.toolchain.validation.SourceFileTypes;
import com.crodar.localaiagent.service.toolchain.validation.ValidationService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.netbeans.spi.project.ActionProvider;
import org.openide.filesystems.FileObject;

/**
 * Toolchain that validates files with the IDE parsing API. Uses the same
 * parsers that NetBeans uses for error highlighting, so the agent can check its
 * own changes without external compilers.
 *
 * <p>This class owns only the tool-facing part: path resolution, the project
 * scan root, and the access filters applied while walking the tree. The parsing
 * itself (strategy selection, embedded parsers, diagnostic formatting) lives in
 * the {@code validation} subpackage, reached through {@link ValidationService}.
 * Problems are reported as character offsets into the file (start/end), not line
 * numbers; files without a registered parser are reported as "not validated",
 * never as "valid".</p>
 *
 * @author Danil
 */
public class IdeToolchain extends AbstractToolchain {

    private final ProjectBuildService projectBuildService = new ProjectBuildService();

    @Tool("Build a registered NetBeans project using the IDE's standard build action. projectName must be the safe project name/prefix returned by listProjects; no main-project fallback is used. Returns the build status and at most the last 1 KB of output; absolute paths inside the target project are made relative")
    public String buildProject(@P("safe project name/prefix returned by listProjects") String projectName) {
        return build(projectName, ActionProvider.COMMAND_BUILD, "build");
    }

    @Tool("Clean and build a registered NetBeans project using the IDE's standard clean-and-build action. projectName must be the safe project name/prefix returned by listProjects; no main-project fallback is used. Returns the build status and at most the last 1 KB of output; absolute paths inside the target project are made relative")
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
        text.append("Output (last 1 KB):\n");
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
}
