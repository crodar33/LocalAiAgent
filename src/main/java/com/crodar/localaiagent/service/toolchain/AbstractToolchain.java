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

import org.netbeans.api.project.Project;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 *
 * @author Danil
 */
public class AbstractToolchain {

    protected Project activeProject = null;

    public void setProject(Project project) {
        activeProject = project;
    }

    protected sealed interface PathResult {

        record Ok(FileObject file) implements PathResult {

        }

        record Err(String message) implements PathResult {

        }
    }

    protected PathResult resolveProjectPath(String path) {
        if (activeProject == null) {
            return new PathResult.Err("No open project");
        }
        if (path == null || path.isBlank()) {
            return new PathResult.Err("Path is empty");
        }

        String normalized = path.replace('\\', '/').replaceAll("^/+", "");
        FileObject root = activeProject.getProjectDirectory();

        FileObject file = root.getFileObject(normalized);
        if (file == null) {
            return new PathResult.Err("Path does not resolve inside project: " + path);
        }
        if (!FileUtil.isParentOf(root, file)) {
            return new PathResult.Err("Path escapes project root: " + path);
        }
        return new PathResult.Ok(file);
    }

    protected sealed interface NewPathResult {

        record Ok(FileObject parent, String name) implements NewPathResult {

        }

        record Err(String message) implements NewPathResult {

        }
    }

    protected NewPathResult resolveForCreate(String path) {
        if (activeProject == null) {
            return new NewPathResult.Err("No open project");
        }
        if (path == null || path.isBlank()) {
            return new NewPathResult.Err("Path is empty");
        }

        String normalized = path.replace('\\', '/').replaceAll("^/+", "");
        int slash = normalized.lastIndexOf('/');
        String dirPart = slash < 0 ? "" : normalized.substring(0, slash);
        String fileName = slash < 0 ? normalized : normalized.substring(slash + 1);

        if (fileName.isBlank() || fileName.equals(".") || fileName.equals("..")) {
            return new NewPathResult.Err("Invalid file name: " + path);
        }

        FileObject root = activeProject.getProjectDirectory();
        FileObject parent = dirPart.isEmpty() ? root : root.getFileObject(dirPart);
        if (parent == null || !parent.isFolder()) {
            return new NewPathResult.Err("Parent folder does not exist: " + dirPart);
        }
        if (!FileUtil.isParentOf(root, parent)) {
            return new NewPathResult.Err("Path escapes project root: " + path);
        }
        return new NewPathResult.Ok(parent, fileName);
    }
}
