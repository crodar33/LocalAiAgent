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
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Optional;
import org.netbeans.api.project.Project;
import org.openide.filesystems.FileObject;
import org.openide.util.Exceptions;

/**
 * Read tools. Paths are either project-relative or granted virtual paths
 * ({@code /tmp...}) announced in the system message.
 *
 * @author Danil
 */
public class ReadToolchain extends AbstractToolchain {

    private static final String PATH_HINT =
            "path may be project-relative or a granted virtual path (/tmp...)";

    private FileObject resolveForRead(String path) {
        // Security invariant: paths resolve only inside the active project or
        // through explicitly granted virtual paths; arbitrary absolute paths
        // outside the project are never allowed.
        var result = resolveForOperations(path);
        if (result instanceof AbstractToolchain.PathResult.Err err) {
            throw new IllegalArgumentException(err.message());
        }
        return ((AbstractToolchain.PathResult.Ok) result).file();
    }

    @Tool("Return file structure of all project. Optional path parameter limits the tree to a subfolder or a granted virtual resource")
    public String projectTree(
            @P(value = "optional path: project-relative folder or granted /tmp... path; empty means the whole project", defaultValue = "") String path
    ) {
        if (path == null || path.isBlank()) {
            if (activeProject == null) {
                return "No open project";
            }
            return buildTree(activeProject);
        }

        // Granted virtual paths first: the granted folder becomes the tree root.
        if (resourceRegistry != null) {
            Optional<FileObject> granted = resourceRegistry.resolve(path);
            if (granted.isPresent()) {
                if (!granted.get().isFolder()) {
                    return "Path is not a folder: " + path;
                }
                return buildTreeFor(granted.get());
            }
            if (resourceRegistry.isVirtualPath(path)) {
                return "Granted virtual path does not resolve to a folder: " + path
                        + ". Accepted paths are project-relative or granted virtual paths (/tmp...).";
            }
        }

        var result = resolveForOperations(path);
        if (result instanceof AbstractToolchain.PathResult.Err err) {
            return err.message();
        }
        FileObject target = ((AbstractToolchain.PathResult.Ok) result).file();
        if (!target.isFolder()) {
            return "Path is not a folder: " + path;
        }
        return buildTreeFor(target);
    }

    public String buildTree(Project project) {
        return buildTreeFor(project.getProjectDirectory());
    }

    private String buildTreeFor(FileObject root) {
        StringBuilder sb = new StringBuilder();
        sb.append(root.getNameExt()).append("/\n");
        buildChildren(root, sb, "");
        return sb.toString();
    }

    private void buildChildren(FileObject parent, StringBuilder sb, String indent) {
        FileObject[] children = parent.getChildren();
        Arrays.sort(children, Comparator
                .comparing((FileObject fo) -> !fo.isFolder())
                .thenComparing(FileObject::getNameExt));

        for (int i = 0; i < children.length; i++) {
            FileObject child = children[i];
            if (isHiddenSegment(child.getNameExt())) {
                continue;
            }
            boolean isLast = (i == children.length - 1);
            String connector = isLast ? "└── " : "├── ";
            sb.append(indent).append(connector).append(child.getNameExt());
            if (child.isFolder()) {
                sb.append("/");
            }
            sb.append("\n");

            if (child.isFolder()) {
                String childIndent = indent + (isLast ? "    " : "│   ");
                buildChildren(child, sb, childIndent);
            }
        }
    }

    @Tool("Read file in project or in a granted virtual resource. " + PATH_HINT)
    public String readFile(@P("path to requested file") String path) {
        try {
            FileObject fileObject = resolveForRead(path);
            if (fileObject == null || !fileObject.canRead()) {
                return "File can't be read: " + path;
            }
            return fileObject.asText("UTF-8");
        } catch (IOException | IllegalArgumentException ex) {
            Exceptions.printStackTrace(ex);
            return "File can't be read.\n" + ex.getMessage();
        }
    }

    @Tool("Read part of the file. " + PATH_HINT)
    public String readFileRange(@P("path to requested file") String path, @P("start line") Long start, @P("end line") Long end) {
        try {
            FileObject fileObject = resolveForRead(path);
            if (fileObject == null || !fileObject.canRead()) {
                return "File can't be read: " + path;
            }
            StringBuilder content = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(fileObject.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                int n = 0;
                while ((line = br.readLine()) != null) {
                    n++;
                    if (n > end) {
                        break;
                    }
                    if (n >= start) {
                        content.append(line).append('\n');
                    }
                }
            }
            return content.toString();
        } catch (IOException | IllegalArgumentException ex) {
            Exceptions.printStackTrace(ex);
            return "File can't be read.\n" + ex.getMessage();
        }
    }

    @Tool("Get file info size, lastModified, language, lineCount, isDirectory. " + PATH_HINT)
    public String getFileInfo(@P("path to requested file") String path) {
        try {
            FileObject fileObject = resolveForRead(path);
            if (fileObject == null || !fileObject.canRead()) {
                return "File can't be read: " + path;
            }
            if (fileObject.isFolder()) {
                return "Directory: %s\nLast modified: %s".formatted(path, fileObject.lastModified().toString());
            }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(fileObject.getInputStream(), StandardCharsets.UTF_8))) {
                int n = 0;
                while (br.readLine() != null) {
                    n++;
                }
                return "File: %s;\nSize: %d b\nLines: %d\nLast modified: %s;".formatted(path, fileObject.getSize(), n, fileObject.lastModified().toString());
            }
        } catch (IOException | IllegalArgumentException ex) {
            Exceptions.printStackTrace(ex);
            return "File can't be read.\n" + ex.getMessage();
        }
    }
}
