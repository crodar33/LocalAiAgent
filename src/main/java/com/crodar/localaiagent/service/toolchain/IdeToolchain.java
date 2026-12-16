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

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import org.netbeans.modules.csl.api.Error;
import org.netbeans.modules.csl.spi.ParserResult;
import org.netbeans.modules.parsing.api.ParserManager;
import org.netbeans.modules.parsing.api.ResultIterator;
import org.netbeans.modules.parsing.api.Source;
import org.netbeans.modules.parsing.api.UserTask;
import org.netbeans.modules.parsing.spi.ParseException;
import org.netbeans.modules.parsing.spi.Parser;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Exceptions;

/**
 * Toolchain that validates files with the IDE parsing API. Uses the same
 * parsers that NetBeans uses for error highlighting, so the agent can check its
 * own changes without external compilers. The parser reports problems as
 * character offsets into the file (start/end), not line numbers.
 *
 * @author Danil
 */
public class IdeToolchain extends AbstractToolchain {

    /**
     * Safety cap for the amount of problems reported for a single file.
     */
    private static final int MAX_ERRORS_PER_FILE = 50;

    /**
     * Extensions treated as source files during project-wide scan.
     */
    private static final Set<String> SOURCE_EXTENSIONS = Set.of(
            // languages
            "java", "js", "ts", "jsx", "tsx", "cs", "php", "jsp", "lua",
            // C / C++
            "c", "h", "cpp", "cc", "cxx", "hpp", "hxx",
            // Python
            "py", "pyi",
            // Node.js
            "mjs", "cjs", "json",
            // markup and templating
            "html", "xml", "vue", "twig", "blade", "ejs", "hbs", "phtml", "erb",
            // styles
            "css", "less", "scss", "sass",
            // data / config
            "yaml", "yml"
    );

    /**
     * Folders that never make sense to validate (VCS / build output).
     */
    private static final Set<String> SKIPPED_FOLDERS = Set.of(
            ".git", ".hg", ".svn", "nbproject", "build", "dist", "target", "node_modules"
    );

    private static List<Error> extractErrors(Parser.Result parserResult) {
        if (parserResult instanceof ParserResult cslResult) {
            return (List<Error>) cslResult.getDiagnostics();
        }
        return Collections.emptyList();
    }

    /**
     * Runs the IDE parser over a file and collects found problems. Empty list
     * means the file is valid (or has no registered parser). Each problem is
     * described by character offsets in the file, capped at
     * MAX_ERRORS_PER_FILE.
     */
    private static List<String> parseProblems(FileObject file) {
        List<String> problems = new ArrayList<>();
        try {
            Source source = Source.create(file);

            UserTask task = new UserTask() {
                @Override
                public void run(ResultIterator resultIterator) throws Exception {
                    // Get the parse result for the current Source.
                    Parser.Result parserResult = resultIterator.getParserResult();
                    if (parserResult == null) {
                        return;
                    }

                    for (Error e : extractErrors(parserResult)) {
                        problems.add("offset %d-%d [%s]: %s".formatted(
                                e.getStartPosition(),
                                e.getEndPosition(),
                                e.getSeverity(),
                                e.getDescription())
                        );
                        if (problems.size() >= MAX_ERRORS_PER_FILE) {
                            problems.add("... truncated at %d problems".formatted(MAX_ERRORS_PER_FILE));
                            break;
                        }
                    }
                }
            };

            ParserManager.parse(Collections.singleton(source), task);

        } catch (ParseException ex) {
            Exceptions.printStackTrace(ex);
            problems.add("Wasn't able to parse file");
        }
        return problems;
    }

    @Tool("Validate file: check with IDE parser that file contains no code errors. Use it after creating or changing a file to make sure it is valid. Path may be project-relative or a granted virtual path (/tmp...). Each reported problem contains a character offset range in the file (start-end), not a line number")
    public String validateFile(@P("path to file to validate") String path) {
        return switch (resolveForOperations(path)) {
            case AbstractToolchain.PathResult.Err err ->
                err.message();
            case AbstractToolchain.PathResult.Ok ok -> {
                FileObject file = ok.file();
                if (file.isFolder()) {
                    yield "Path is a directory: " + path;
                }
                try {
                    List<String> problems = parseProblems(file);
                    if (problems.isEmpty()) {
                        yield "File %s is valid: no errors found".formatted(path);
                    }
                    yield "File %s has %d problem(s):\n%s".formatted(
                    path, problems.size(), String.join("\n", problems));
                } catch (Exception ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Validation failed for %s\n%s".formatted(path, ex.getMessage());
                }
            }
        };
    }

    @Tool("Get list of invalid files: walks the tree from the project root (or from an optional folder path) and validates every source file with the IDE parser. Each reported problem contains a character offset range in the file (start-end), not a line number")
    public String listInvalidFiles(
            @P(value = "optional path: project-relative folder or granted /tmp... path; empty means the whole project", defaultValue = "") String path,
            @P(value = "max amount of files to check", defaultValue = "500") Integer maxFiles
    ) {
        int limit = (maxFiles != null && maxFiles > 0) ? maxFiles : 500;

        FileObject root;
        if (path == null || path.isBlank()) {
            if (activeProject == null) {
                return "No open project";
            }
            root = activeProject.getProjectDirectory();
        } else if (resourceRegistry != null && resourceRegistry.isVirtualPath(path)) {
            var granted = resourceRegistry.resolve(path);
            if (granted.isPresent() && granted.get().isFolder()) {
                root = granted.get();
            } else {
                return "Path does not resolve to a granted folder: " + path
                        + ". Accepted paths are project-relative or granted virtual paths (/tmp...).";
            }
        } else {
            var result = resolveForOperations(path);
            if (result instanceof AbstractToolchain.PathResult.Err err) {
                return err.message();
            }
            root = ((AbstractToolchain.PathResult.Ok) result).file();
            if (!root.isFolder()) {
                return "Path is not a folder: " + path;
            }
        }
        List<String> invalid = new ArrayList<>();
        int checked = 0;

        Deque<FileObject> queue = new ArrayDeque<>();
        queue.push(root);

        while (!queue.isEmpty() && checked < limit) {
            FileObject dir = queue.pop();
            for (FileObject child : dir.getChildren()) {
                if (isHiddenSegment(child.getNameExt()) || SKIPPED_FOLDERS.contains(child.getNameExt())) {
                    continue;
                }
                if (child.isFolder()) {
                    queue.push(child);
                    continue;
                }
                if (!SOURCE_EXTENSIONS.contains(child.getExt())) {
                    continue;
                }
                checked++;
                try {
                    List<String> problems = parseProblems(child);
                    if (!problems.isEmpty()) {
                        String relative = FileUtil.getRelativePath(root, child);
                        invalid.add("%s -> %d problem(s); first: %s".formatted(
                                relative, problems.size(), problems.get(0)));
                    }
                } catch (Exception ex) {
                    Exceptions.printStackTrace(ex);
                    invalid.add("%s -> validation failed: %s".formatted(child.getNameExt(), ex.getMessage()));
                }
                if (invalid.size() >= limit) {
                    invalid.add("... list truncated at %d entries".formatted(limit));
                    break;
                }
            }
        }

        if (invalid.isEmpty()) {
            return "No invalid files found (checked %d source file(s))".formatted(checked);
        }
        return "Checked %d source file(s), %d invalid:\n%s".formatted(
                checked, invalid.size(), String.join("\n", invalid));
    }
}
