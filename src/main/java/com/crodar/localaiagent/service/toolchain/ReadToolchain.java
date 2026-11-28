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
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.Comparator;
import org.netbeans.api.project.Project;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Exceptions;

/**
 *
 * @author Danil
 */
public class ReadToolchain extends AbstractToolchain {

    @Tool("Return file structure of all project")
    public String projectTree() {
        if (activeProject == null) {
            return "No open project";
        }
        return buildTree(activeProject);
    }

    public String buildTree(Project project) {
        FileObject root = project.getProjectDirectory();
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

    @Tool("Read file in project")
    public String readFile(
            @P("path to requestd file") String path
    ) {
        try {
            FileObject fileObject;
            if (activeProject != null) {
                FileObject projectDir = activeProject.getProjectDirectory();
                fileObject = projectDir.getFileObject(path);
            } else {
                File file = new File(path);
                fileObject = FileUtil.toFileObject(file);
            }

            if (fileObject == null || !fileObject.canRead()) {
                return "File can't be readed: " + path;
            }
            String content = "";
            content = fileObject.asText("UTF-8");
            return content;
        } catch (IOException | IllegalArgumentException ex) {
            Exceptions.printStackTrace(ex);
            return "File can't be readed.\n" + ex.getMessage();
        }
    }

    @Tool("Read part of the file")
    public String readFileRange(@P("path to requestd file") String path, @P("start line") Long start, @P("end line") Long end) {
        try {
            FileObject fileObject;
            if (activeProject != null) {
                FileObject projectDir = activeProject.getProjectDirectory();
                fileObject = projectDir.getFileObject(path);
            } else {
                File file = new File(path);
                fileObject = FileUtil.toFileObject(file);
            }
            if (fileObject == null || !fileObject.canRead()) {
                return "File can't be readed: " + path;
            }
            StringBuilder content = new StringBuilder();
            BufferedReader br = new BufferedReader(new InputStreamReader(fileObject.getInputStream()));
            String line;
            int n = 0;
            while ((line = br.readLine()) != null) {
                if (n > start) {
                    content.append(line);
                }
                n++;
                if (n > end) {
                    break;
                }
            }
            return content.toString();
        } catch (IOException | IllegalArgumentException ex) {
            Exceptions.printStackTrace(ex);
            return "File can't be readed.\n" + ex.getMessage();
        }
    }

    @Tool("Get file info size, lastModified, language, lineCount, isDirectory")
    public String getFileInfo(@P("path to requestd file") String path) {
        try {
            FileObject fileObject;
            if (activeProject != null) {
                FileObject projectDir = activeProject.getProjectDirectory();
                fileObject = projectDir.getFileObject(path);
            } else {
                File file = new File(path);
                fileObject = FileUtil.toFileObject(file);
            }
            if (fileObject == null || !fileObject.canRead()) {
                return "File can't be readed: " + path;
            }
            if (fileObject.isFolder()) {
                return "Directory: %s\nLast modifed: %s".formatted(path, fileObject.lastModified().toString());
            }
            BufferedReader br = new BufferedReader(new InputStreamReader(fileObject.getInputStream()));
            int n = 0;
            while (br.readLine() != null) {
                n++;
            }

            return "File: %s;\nSize: %d b\nLines: %d\nLast modifed: %s;".formatted(path, fileObject.getSize(), n, fileObject.lastModified().toString());
        } catch (IOException | IllegalArgumentException ex) {
            Exceptions.printStackTrace(ex);
            return "File can't be readed.\n" + ex.getMessage();
        }
    }
}
