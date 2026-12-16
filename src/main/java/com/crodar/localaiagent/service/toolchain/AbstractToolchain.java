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

import com.crodar.localaiagent.service.resources.ResourceRegistry;
import com.crodar.localaiagent.settings.SettingsProvider;
import java.util.List;
import java.util.Optional;
import org.netbeans.api.project.Project;
import org.openide.filesystems.FileObject;

/**
 * Base class for agent toolchains. Resolves paths used by tools:
 * granted virtual paths ({@code /tmp{hash}/...}) are resolved through the
 * {@link ResourceRegistry} and bypass the project-root restriction and the
 * hidden/read-only filters (explicit user grant); all other paths are
 * resolved inside the active project root only.
 *
 * @author Danil
 */
public abstract class AbstractToolchain {

    protected Project activeProject = null;
    protected ResourceRegistry resourceRegistry = null;
    protected List<String> fileFilterHide;
    protected List<String> fileFilterReadOnly;

    public AbstractToolchain() {
        reloadFileFilters();
    }

    /**
     * Re-reads the fileFilterHide and fileFilterReadOnly settings from config.
     */
    public void reloadFileFilters() {
        fileFilterHide = SettingsProvider.getFileFilterHide();
        fileFilterReadOnly = SettingsProvider.getFileFilterReadOnly();
    }

    public void setProject(Project project) {
        activeProject = project;
    }

    /**
     * Sets the registry of user-granted virtual resources used for path
     * resolution before project-root resolution.
     */
    public void setResourceRegistry(ResourceRegistry resourceRegistry) {
        this.resourceRegistry = resourceRegistry;
    }

    protected boolean isHiddenSegment(String name) {
        return fileFilterHide != null && fileFilterHide.contains(name);
    }

    protected boolean isReadOnlySegment(String name) {
        return fileFilterReadOnly != null && fileFilterReadOnly.contains(name);
    }

    /**
     * Normalizes a path for matching: unifies backslashes to forward slashes
     * and strips leading slashes.
     */
    protected static String normalizePath(String path) {
        return path.replace('\\', '/').replaceAll("^/+", "");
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
        if (path == null || path.isBlank()) {
            return new PathResult.Err("Path is empty");
        }

        String normalized = normalizePath(path);

        // Explicitly granted virtual paths bypass project-root and filter
        // restrictions (intentional user grant).
        if (resourceRegistry != null) {
            Optional<FileObject> granted = resourceRegistry.resolve(path);
            if (granted.isPresent()) {
                return new PathResult.Ok(granted.get(), false);
            }
            if (resourceRegistry.isVirtualPath(path)) {
                return new PathResult.Err("Granted virtual path does not resolve: " + path
                        + ". Accepted paths are project-relative or granted virtual paths (/tmp...).");
            }
        }

        if (activeProject == null) {
            return new PathResult.Err("No open project");
        }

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
                return new PathResult.Err("Path does not resolve inside project: " + path
                        + ". Accepted paths are project-relative or granted virtual paths (/tmp...).");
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
        if (path == null || path.isBlank()) {
            return new NewPathResult.Err("Path is empty");
        }

        String normalized = normalizePath(path);

        // Explicitly granted virtual paths bypass project-root and filter
        // restrictions (intentional user grant). The parent folder of a new
        // file must resolve inside the granted resource.
        if (resourceRegistry != null) {
            int slash = normalized.lastIndexOf('/');
            String dirPart = slash < 0 ? "" : normalized.substring(0, slash);
            String fileName = slash < 0 ? normalized : normalized.substring(slash + 1);
            if (!dirPart.isEmpty() && resourceRegistry.isVirtualPath(dirPart)) {
                Optional<FileObject> dir = resourceRegistry.resolve(dirPart);
                if (dir.isPresent() && dir.get().isFolder()) {
                    return new NewPathResult.Ok(dir.get(), fileName);
                }
                return new NewPathResult.Err("Granted parent folder does not resolve: " + dirPart
                        + ". Accepted paths are project-relative or granted virtual paths (/tmp...).");
            }
        }

        if (activeProject == null) {
            return new NewPathResult.Err("No open project");
        }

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
                    return new NewPathResult.Err("Parent folder does not exist: " + dirPart
                            + ". Accepted paths are project-relative or granted virtual paths (/tmp...).");
                }
                current = next;
            }
        }
        return new NewPathResult.Ok(current, fileName);
    }

}