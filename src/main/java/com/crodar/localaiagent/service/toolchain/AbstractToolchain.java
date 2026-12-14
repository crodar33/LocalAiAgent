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

import com.crodar.localaiagent.settings.SettingsProvider;
import java.util.List;
import org.netbeans.api.project.Project;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 *
 * @author Danil
 */
public abstract class AbstractToolchain {

    protected Project activeProject = null;
    protected List<String> fileFilterHide;
    protected List<String> fileFilterReadOnly;

    public AbstractToolchain() {
        reloadFileFilters();
    }

    /**
     * Повторное чтение настроек fileFilterHide и fileFilterReadOnly из конфига.
     */
    public void reloadFileFilters() {
        fileFilterHide = SettingsProvider.getFileFilterHide();
        fileFilterReadOnly = SettingsProvider.getFileFilterReadOnly();
    }

    public void setProject(Project project) {
        activeProject = project;
    }

    protected boolean isHiddenSegment(String name) {
        return fileFilterHide != null && fileFilterHide.contains(name);
    }

    protected boolean isReadOnlySegment(String name) {
        return fileFilterReadOnly != null && fileFilterReadOnly.contains(name);
    }

    private boolean matchesFilter(String normalizedPath, List<String> filter) {
        if (filter == null || filter.isEmpty()) {
            return false;
        }
        for (String segment : normalizedPath.split("/")) {
            if (!segment.isEmpty() && filter.contains(segment)) {
                return true;
            }
        }
        return false;
    }

    private boolean isHiddenPath(String normalizedPath) {
        return matchesFilter(normalizedPath, fileFilterHide);
    }

    private boolean isReadOnlyPath(String normalizedPath) {
        return matchesFilter(normalizedPath, fileFilterReadOnly);
    }

    protected sealed interface PathResult {

        record Ok(FileObject file, boolean readOnly) implements PathResult {

        }

        record Err(String message) implements PathResult {

        }
    }

    protected PathResult resolveForOperations(String path) {
        if (activeProject == null) {
            return new PathResult.Err("No open project");
        }
        if (path == null || path.isBlank()) {
            return new PathResult.Err("Path is empty");
        }

        String normalized = path.replace('\\', '/').replaceAll("^/+", "");

        if (isHiddenPath(normalized)) {
            return new PathResult.Err("Access denied by file filter: " + path);
        }

        FileObject root = activeProject.getProjectDirectory();
        FileObject current = root;
        for (String segment : normalized.split("/")) {
            if (segment.isEmpty() || segment.equals(".")) {
                continue;
            }
            if (segment.equals("..")) {
                return new PathResult.Err("Path escapes project root: " + path);
            }
            current = current.getFileObject(segment);
            if (current == null) {
                return new PathResult.Err("Path does not resolve inside project: " + path);
            }
        }
        return new PathResult.Ok(current, isReadOnlyPath(normalized));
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

        if (isHiddenPath(normalized)) {
            return new NewPathResult.Err("Access denied by file filter: " + path);
        }
        if (isReadOnlyPath(normalized)) {
            return new NewPathResult.Err("Path is read-only: " + path);
        }

        int slash = normalized.lastIndexOf('/');
        String dirPart = slash < 0 ? "" : normalized.substring(0, slash);
        String fileName = slash < 0 ? normalized : normalized.substring(slash + 1);

        if (fileName.isBlank() || fileName.equals(".") || fileName.equals("..")) {
            return new NewPathResult.Err("Invalid file name: " + path);
        }

        FileObject root = activeProject.getProjectDirectory();
        FileObject current = root;
        if (!dirPart.isEmpty()) {
            for (String segment : dirPart.split("/")) {
                if (segment.isEmpty() || segment.equals(".")) {
                    continue;
                }
                if (segment.equals("..")) {
                    return new NewPathResult.Err("Path escapes project root: " + path);
                }
                FileObject next = current.getFileObject(segment);
                if (next == null || !next.isFolder()) {
                    return new NewPathResult.Err("Parent folder does not exist: " + dirPart);
                }
                current = next;
            }
        }
        return new NewPathResult.Ok(current, fileName);
    }

}