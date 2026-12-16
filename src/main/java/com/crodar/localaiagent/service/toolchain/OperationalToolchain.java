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
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Exceptions;

/**
 * Operational tools (delete/move/copy). Paths are either project-relative
 * or granted virtual paths ({@code /tmp...}) announced in the system message.
 *
 * @author Danil
 */
public class OperationalToolchain extends AbstractToolchain {

    /**
     * Recursively deletes folder contents first, then the object itself.
     */
    private static void deleteRecursively(FileObject fo) throws IOException {
        for (FileObject child : fo.getChildren()) {
            deleteRecursively(child);
        }
        fo.delete();
    }

    @Tool("Delete file or directory. path may be project-relative or a granted virtual path (/tmp...)")
    public String deleteFile(
            @P("path to file directory") String path,
            @P(value = "flag for remove directory", defaultValue = "false") Boolean recursive
    ) {
        boolean shouldRecurse = (recursive != null) ? recursive : false;
        return switch (resolveForOperations(path)) {
            case AbstractToolchain.PathResult.Err err ->
                err.message();
            case AbstractToolchain.PathResult.Ok ok -> {
                if (ok.readOnly()) {
                    yield "Path is read-only, deletion denied: " + path;
                }
                try {
                    if (!ok.file().isValid()) {
                        yield "Path %s isn't exist".formatted(path);
                    }
                    if (ok.file().isFolder() && !shouldRecurse) {
                        yield "Recursive flag wasn't set";
                    }
                    // delete recursively: first folder contents, then the object itself
                    deleteRecursively(ok.file());
                    yield "Path removed";
                } catch (IOException ex) {
                    Exceptions.printStackTrace(ex);
                    yield "Can't delete %s\n%s".formatted(path, ex.getMessage());
                }
            }
        };
    }

    @Tool("Move|rename file. paths may be project-relative or granted virtual paths (/tmp...)")
    public String moveFile(@P("path to file that need to be renamed") String oldPath, @P("New file path") String newPath) {
        return switch (resolveForOperations(oldPath)) {
            case AbstractToolchain.PathResult.Err errOld ->
                errOld.message();
            case AbstractToolchain.PathResult.Ok okOld -> {
                if (okOld.readOnly()) {
                    yield "Source is read-only, move denied: " + oldPath;
                }

                yield switch (resolveForCreate(newPath)) {
                    case AbstractToolchain.NewPathResult.Err errNew ->
                        errNew.message();
                    case AbstractToolchain.NewPathResult.Ok okNew -> {
                        try {
                            FileUtil.moveFile(okOld.file(), okNew.parent(), okNew.name());
                            yield "Target %s moved to %s".formatted(oldPath, newPath);
                        } catch (IOException ex) {
                            Exceptions.printStackTrace(ex);
                            yield "Can't move path from %s to %s\n%s".formatted(oldPath, newPath, ex.getMessage());
                        }
                    }
                };
            }
        };
    }

    @Tool("Copy file|directory. paths may be project-relative or granted virtual paths (/tmp...)")
    public String copyFile(@P("path to source file") String srcPath, @P("path to destination file") String destPath) {
        return switch (resolveForOperations(srcPath)) {
            case AbstractToolchain.PathResult.Err errOld ->
                errOld.message();
            case AbstractToolchain.PathResult.Ok okOld -> {
                yield switch (resolveForCreate(destPath)) {
                    case AbstractToolchain.NewPathResult.Err errNew ->
                        errNew.message();
                    case AbstractToolchain.NewPathResult.Ok okNew -> {
                        try {
                            FileUtil.copyFile(okOld.file(), okNew.parent(), okNew.name());
                            yield "File %s copied to %s".formatted(srcPath, destPath);
                        } catch (IOException ex) {
                            Exceptions.printStackTrace(ex);
                            yield "Can't copy path from %s to %s\n%s".formatted(srcPath, destPath, ex.getMessage());
                        }
                    }
                };
            }
        };
    }
}
