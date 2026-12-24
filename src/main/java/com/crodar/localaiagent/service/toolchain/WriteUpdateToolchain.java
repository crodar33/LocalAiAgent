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
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.openide.filesystems.FileObject;
import org.openide.util.Exceptions;

/**
 * Write/update tools. Paths are project-prefixed ({@code {projectName}/...}),
 * main-project-relative, or granted virtual paths ({@code /tmp...}) announced
 * in the state notice.
 *
 * @author Danil
 */
public class WriteUpdateToolchain extends AbstractToolchain {

    private static final String SHIFT_HINT =
            "Line numbers shift when an edit changes the line count: if you plan "
            + "several edits to one file, apply them bottom to top (highest line "
            + "numbers first) or batch them in a single applyEdits call.";

    private static final String PATH_HINT =
            "path may be {projectName}/relative/path of an available project, "
            + "relative to the main project, or a granted virtual path (/tmp...)";

    @Tool("Create folder. " + PATH_HINT)
    public String createFolder(@P("path to folder") String path) {
        return switch (resolveForCreate(path)) {
            case NewPathResult.Err err ->
                err.message();
            case NewPathResult.Ok ok -> {
                try {
                    var folder = ok.parent().getFileObject(ok.name());
                    if (folder != null && folder.isValid()) {
                        yield "Folder %s already exist".formatted(path);
                    }
                    ok.parent().createFolder(ok.name());
                    yield "Folder was created %s".formatted(path);
                } catch (IOException ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Can't create folder %s\n%s".formatted(path, ex.getMessage());
                }
            }
        };
    }

    @Tool("Create new empty file. " + PATH_HINT)
    public String createFile(@P("path to file") String path) {
        return switch (resolveForCreate(path)) {
            case NewPathResult.Err err ->
                err.message();
            case NewPathResult.Ok ok -> {
                try {
                    var file = ok.parent().getFileObject(ok.name());
                    if (file != null && file.isValid()) {
                        yield "File %s already exist".formatted(path);
                    }
                    ok.parent().createData(ok.name());
                    yield "File was created %s".formatted(path);
                } catch (IOException ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Can't create file %s\n%s".formatted(path, ex.getMessage());
                }
            }
        };
    }

    @Tool("Create new file and write data. " + PATH_HINT)
    public String writeFile(
            @P("path to file") String path,
            @P("file content") String data,
            @P(value = "Replace file if exist", defaultValue = "false") Boolean force
    ) {
        boolean forceReplace = (force != null) ? force : false;
        return switch (resolveForCreate(path)) {
            case NewPathResult.Err err ->
                err.message();
            case NewPathResult.Ok ok -> {
                try {
                    var file = ok.parent().getFileObject(ok.name());
                    if (file != null && file.isValid()) {
                        if (!forceReplace) {
                            yield "File %s already exist. Use `replaceInFile`, `insertAtLine`, `appendToFile` etc".formatted(path);
                        }
                        // Explicitly remove the old file so the rewrite does
                        // not depend on createData replace semantics.
                        file.delete();
                    }
                    file = ok.parent().createData(ok.name());
                    try (OutputStream os = file.getOutputStream()) {
                        os.write(data.getBytes(StandardCharsets.UTF_8));
                        os.close();
                    }
                    yield "File %s was created and %d bytes was written".formatted(path, data.getBytes(StandardCharsets.UTF_8).length);
                } catch (IOException ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Can't create file %s\n%s".formatted(path, ex.getMessage());
                }
            }
        };
    }

    private static void writeLines(FileObject file, List<String> lines) throws IOException {
        if (lines.isEmpty()) {
            // NetBeans does not modify a file when its output stream writes
            // nothing, so an empty result must explicitly replace the file
            // with an empty one.
            FileObject parent = file.getParent();
            String name = file.getName();
            file.delete();
            parent.createData(name);
            return;
        }
        try (OutputStream os = file.getOutputStream()) {
            for (String line : lines) {
                os.write(line.getBytes(StandardCharsets.UTF_8));
                os.write("\n".getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    @Tool("Replace lines in the file. " + PATH_HINT + " " + SHIFT_HINT)
    public String replaceInFile(
            @P("path to file") String path,
            @P("start line") int start,
            @P("end line") int end,
            @P("data that will be replaced from start line to the end line") String newStrings,
            @P(value = "expected content of the start line; empty string skips the check", defaultValue = "") String expectedFirstLine
    ) {
        return switch (resolveForOperations(path)) {
            case PathResult.Err err ->
                err.message();
            case PathResult.Ok ok -> {
                if (ok.readOnly()) {
                    yield "Path is read-only, modification denied: " + path;
                }
                try {
                    if (!ok.file().isValid()) {
                        yield "File %s isn't exist".formatted(path);
                    }
                    var lines = ok.file().asLines();
                    if (start < 1 || end > lines.size() || start > end + 1) {
                        yield "Wrong lines range";
                    }
                    if (expectedFirstLine != null && !expectedFirstLine.isEmpty()) {
                        if (start - 1 >= lines.size()) {
                            yield "Precondition failed: line %d doesn't exist (file has %d lines)"
                                    .formatted(start, lines.size());
                        }
                        String actual = lines.get(start - 1);
                        if (!actual.equals(expectedFirstLine)) {
                            yield "Precondition failed: line %d is \"%s\" but expected \"%s\". "
                                    + "The file was modified since you read it; re-read it and retry."
                                    .formatted(start, actual, expectedFirstLine);
                        }
                    }

                    List<String> result = new ArrayList<>();
                    result.addAll(lines.subList(0, start - 1));
                    result.add(newStrings);
                    result.addAll(lines.subList(end, lines.size()));

                    writeLines(ok.file(), result);
                    yield "Lines from %d to %d was replaced in file %s; file now has %d lines (was %d)"
                            .formatted(start, end, path, result.size(), lines.size());
                } catch (IOException ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Can't write file %s\n%s".formatted(path, ex.getMessage());
                }
            }
        };
    }

    @Tool("Insert text after line. " + PATH_HINT + " " + SHIFT_HINT)
    public String insertAtLine(
            @P("path to file") String path,
            @P("line") int line,
            @P("data that will be inserted after the line") String newStrings,
            @P(value = "expected content of the line after which the text is inserted; empty string skips the check", defaultValue = "") String expectedFirstLine
    ) {
        if (expectedFirstLine == null || expectedFirstLine.isEmpty()) {
            return replaceInFile(path, line + 1, line, newStrings, "");
        }
        // Precondition: verify the anchor line before inserting, so a stale
        // line number fails loudly instead of corrupting the file.
        return switch (resolveForOperations(path)) {
            case PathResult.Err err ->
                err.message();
            case PathResult.Ok ok -> {
                if (!ok.file().isValid()) {
                    yield "File %s isn't exist".formatted(path);
                }
                try {
                    var lines = ok.file().asLines();
                    if (line < 1 || line > lines.size()) {
                        yield "Wrong line: %d (file has %d lines)".formatted(line, lines.size());
                    }
                    String actual = lines.get(line - 1);
                    if (!actual.equals(expectedFirstLine)) {
                        yield "Precondition failed: line %d is \"%s\" but expected \"%s\". "
                                + "The file was modified since you read it; re-read it and retry."
                                .formatted(line, actual, expectedFirstLine);
                    }
                } catch (IOException ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Can't read file %s\n%s".formatted(path, ex.getMessage());
                }
                yield replaceInFile(path, line + 1, line, newStrings, "");
            }
        };
    }

    @Tool("Remove lines from file. " + PATH_HINT + " " + SHIFT_HINT)
    public String deleteLines(
            @P("path to file") String path,
            @P("start line") int start,
            @P("end line") int end,
            @P(value = "expected content of the start line; empty string skips the check", defaultValue = "") String expectedFirstLine
    ) {
        return switch (resolveForOperations(path)) {
            case PathResult.Err err ->
                err.message();
            case PathResult.Ok ok -> {
                if (ok.readOnly()) {
                    yield "Path is read-only, modification denied: " + path;
                }
                try {
                    if (!ok.file().isValid()) {
                        yield "File %s isn't exist".formatted(path);
                    }
                    var lines = ok.file().asLines();
                    if (start < 1 || end > lines.size() || start > end) {
                        yield "Wrong lines range";
                    }
                    if (expectedFirstLine != null && !expectedFirstLine.isEmpty()) {
                        String actual = lines.get(start - 1);
                        if (!actual.equals(expectedFirstLine)) {
                            yield "Precondition failed: line %d is \"%s\" but expected \"%s\". "
                                    + "The file was modified since you read it; re-read it and retry."
                                    .formatted(start, actual, expectedFirstLine);
                        }
                    }

                    List<String> result = new ArrayList<>();
                    result.addAll(lines.subList(0, start - 1));
                    result.addAll(lines.subList(end, lines.size()));

                    writeLines(ok.file(), result);
                    yield "Lines from %d to %d was removed in file %s; file now has %d lines (was %d)"
                            .formatted(start, end, path, result.size(), lines.size());
                } catch (IOException ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Can't write file %s\n%s".formatted(path, ex.getMessage());
                }
            }
        };
    }

    @Tool("Append data to file. " + PATH_HINT)
    public String appendToFile(
            @P("path to file") String path,
            @P("data that will be added to file") String newStrings
    ) {
        return switch (resolveForOperations(path)) {
            case PathResult.Err err ->
                err.message();
            case PathResult.Ok ok -> {
                if (ok.readOnly()) {
                    yield "Path is read-only, modification denied: " + path;
                }
                try {
                    if (!ok.file().isValid()) {
                        yield "File %s isn't exist".formatted(path);
                    }
                    var lines = ok.file().asLines();
                    try (OutputStream os = ok.file().getOutputStream()) {
                        for (String line : lines) {
                            os.write(line.getBytes(StandardCharsets.UTF_8));
                            os.write("\n".getBytes(StandardCharsets.UTF_8));
                        }
                        os.write(newStrings.getBytes(StandardCharsets.UTF_8));
                        os.close();
                    }
                    yield "Data was added to file %s".formatted(path);
                } catch (IOException ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Can't write file %s\n%s".formatted(path, ex.getMessage());
                }
            }
        };
    }
    @Tool("Apply several edits to one file in a single atomic call. All line ranges refer to the current file state before this call; the tool applies them bottom to top, so lower ranges keep their numbers. " + PATH_HINT + " " + SHIFT_HINT)
    public String applyEdits(
            @P("path to file") String path,
            @P("start line of each edit (1-based); use start - 1 as end for a pure insertion") List<Integer> starts,
            @P("end line of each edit (inclusive); use start - 1 to insert without replacing any line") List<Integer> ends,
            @P("expected content of the start line for each edit; empty string skips the check") List<String> expectedFirstLines,
            @P("replacement text for each edit; empty string removes the range without inserting a blank line") List<String> newStrings
    ) {
        if (starts == null || ends == null || expectedFirstLines == null || newStrings == null) {
            return "All edit lists must be provided";
        }
        int count = starts.size();
        if (count == 0 || count != ends.size()
                || count != expectedFirstLines.size()
                || count != newStrings.size()) {
            return "Edit lists must be non-empty and of equal length";
        }
        return switch (resolveForOperations(path)) {
            case PathResult.Err err ->
                err.message();
            case PathResult.Ok ok -> {
                if (ok.readOnly()) {
                    yield "Path is read-only, modification denied: " + path;
                }
                try {
                    if (!ok.file().isValid()) {
                        yield "File %s isn't exist".formatted(path);
                    }
                    var lines = ok.file().asLines();
                    // Validate every edit against the original state: ranges
                    // must be in bounds and the expectedFirstLine preconditions
                    // must match what the file actually contains right now.
                    for (int i = 0; i < count; i++) {
                        int start = starts.get(i);
                        int end = ends.get(i);
                        if (start < 1 || end > lines.size() || start > end + 1) {
                            yield "Wrong lines range in edit %d: %d..%d".formatted(i, start, end);
                        }
                        String expected = expectedFirstLines.get(i);
                        if (expected != null && !expected.isEmpty()) {
                            if (start - 1 >= lines.size()) {
                                yield "Precondition failed in edit %d: line %d doesn't exist (file has %d lines)"
                                        .formatted(i, start, lines.size());
                            }
                            String actual = lines.get(start - 1);
                            if (!actual.equals(expected)) {
                                yield "Precondition failed in edit %d: line %d is \"%s\" but expected \"%s\". "
                                        + "The file was modified since you read it; re-read it and retry."
                                        .formatted(i, start, actual, expected);
                            }
                        }
                    }
                    // Overlap check: sort edit indexes by start, then require
                    // strictly non-overlapping ranges in that order.
                    List<Integer> order = new ArrayList<>();
                    for (int i = 0; i < count; i++) {
                        order.add(i);
                    }
                    order.sort(Comparator.comparingInt(starts::get));
                    for (int k = 1; k < count; k++) {
                        int prev = order.get(k - 1);
                        int cur = order.get(k);
                        if (starts.get(cur) <= ends.get(prev)) {
                            yield "Overlapping edits %d and %d: %d..%d intersects %d..%d"
                                    .formatted(prev, cur,
                                            starts.get(prev), ends.get(prev),
                                            starts.get(cur), ends.get(cur));
                        }
                    }
                    // Apply bottom to top so lower ranges keep their numbers.
                    List<String> result = new ArrayList<>(lines);
                    for (int k = count - 1; k >= 0; k--) {
                        int i = order.get(k);
                        int start = starts.get(i);
                        int end = ends.get(i);
                        result.subList(start - 1, end).clear();
                        String replacement = newStrings.get(i);
                        if (replacement != null && !replacement.isEmpty()) {
                            result.addAll(start - 1, List.of(replacement.split("\n", -1)));
                        }
                    }
                    writeLines(ok.file(), result);
                    yield "Applied %d edits in file %s; file now has %d lines (was %d)"
                            .formatted(count, path, result.size(), lines.size());
                } catch (IOException ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Can't write file %s\n%s".formatted(path, ex.getMessage());
                }
            }
        };
    }
}
