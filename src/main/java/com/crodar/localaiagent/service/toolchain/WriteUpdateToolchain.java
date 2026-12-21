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
import java.util.List;
import org.openide.filesystems.FileObject;
import org.openide.util.Exceptions;

/**
 * Write/update tools. Paths are either project-relative or granted virtual
 * paths ({@code /tmp...}) announced in the system message.
 *
 * @author Danil
 */
public class WriteUpdateToolchain extends AbstractToolchain {

    private static final String PATH_HINT =
            "path may be project-relative or a granted virtual path (/tmp...)";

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

    @Tool("Replace lines in the file. " + PATH_HINT)
    public String replaceInFile(
            @P("path to file") String path,
            @P("start line") int start,
            @P("end line") int end,
            @P("data that will be replaced from start line to the end line") String newStrings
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

                    List<String> result = new ArrayList<>();
                    result.addAll(lines.subList(0, start - 1));
                    result.add(newStrings);
                    result.addAll(lines.subList(end, lines.size()));

                    writeLines(ok.file(), result);
                    yield "Lines from %d to %d was replaced in file %s".formatted(start, end, path);
                } catch (IOException ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Can't write file %s\n%s".formatted(path, ex.getMessage());
                }
            }
        };
    }

    @Tool("Insert text after line. " + PATH_HINT)
    public String insertAtLine(
            @P("path to file") String path,
            @P("line") int line,
            @P("data that will be inserted after the line") String newStrings
    ) {
        return replaceInFile(path, line + 1, line, newStrings);
    }

    @Tool("Remove lines from file. " + PATH_HINT)
    public String deleteLines(
            @P("path to file") String path,
            @P("start line") int start,
            @P("end line") int end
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

                    List<String> result = new ArrayList<>();
                    result.addAll(lines.subList(0, start - 1));
                    result.addAll(lines.subList(end, lines.size()));

                    writeLines(ok.file(), result);
                    yield "Lines from %d to %d was removed in file %s".formatted(start, end, path);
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
}
