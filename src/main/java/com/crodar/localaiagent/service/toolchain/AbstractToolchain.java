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

import com.crodar.localaiagent.service.projects.ProjectRegistry;
import com.crodar.localaiagent.service.projects.RegisteredProject;
import com.crodar.localaiagent.service.resources.ResourceRegistry;
import com.crodar.localaiagent.settings.SettingsProvider;
import java.util.List;
import java.util.Optional;
import org.openide.filesystems.FileObject;

/**
 * Base class for agent toolchains. Resolves paths used by tools in this
 * order:
 *
 * <ol>
 * <li>granted virtual paths ({@code /tmp{hash}/...}) are resolved through the
 * {@link ResourceRegistry};</li>
 * <li>project-prefixed paths ({@code {safeProjectName}/...}) are resolved
 * inside the matching registered project root;</li>
 * <li>any other path is resolved inside the MAIN (first added) project.</li>
 * </ol>
 *
 * <p>Security invariant: the hidden/read-only filters apply ALWAYS and to
 * EVERY path, including granted virtual paths (the old "grants bypass
 * filters" behavior is removed): hidden segments are unreachable and
 * read-only segments deny writes/creates everywhere. Paths escaping a root
 * via {@code ..} are rejected in every branch.</p>
 *
 * @author Danil
 */
public abstract class AbstractToolchain {

    protected ProjectRegistry projectRegistry = null;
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

    /**
     * Sets the registry of projects available to the agent, used for
     * {@code {safeProjectName}/...} path resolution and for the main-project
     * fallback of unprefixed paths.
     */
    public void setProjectRegistry(ProjectRegistry projectRegistry) {
        this.projectRegistry = projectRegistry;
    }

    /**
     * Sets the registry of user-granted virtual resources used for path
     * resolution before project resolution.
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

    /**
     * Selects the target project for a normalized path: the project whose
     * safe name is the first path segment, or the main project for unprefixed
     * paths.
     *
     * @param normalized normalized path (no leading slash)
     * @return the target project and the path relative to its root
     */
    private Target resolveTarget(String normalized) {
        int slash = normalized.indexOf('/');
        String firstSegment = slash < 0 ? normalized : normalized.substring(0, slash);
        if (projectRegistry != null) {
            Optional<RegisteredProject> prefixed = projectRegistry.findBySafeName(firstSegment);
            if (prefixed.isPresent()) {
                String relative = slash < 0 ? "" : normalized.substring(slash + 1);
                return new Target(prefixed.get(), relative);
            }
        }
        Optional<RegisteredProject> main = mainProject();
        if (main.isPresent()) {
            return new Target(main.get(), normalized);
        }
        return null;
    }

    protected Optional<RegisteredProject> mainProject() {
        return projectRegistry == null ? Optional.empty() : projectRegistry.mainProject();
    }

    /**
     * A resolved (project, path-relative-to-project-root) pair.
     */
    private record Target(RegisteredProject project, String relativePath) {

    }

    protected sealed interface PathResult {

        /**
         * @param file     resolved file object
         * @param readOnly true when the path passes through a read-only
         *                 filtered segment (writes/creates must be denied)
         */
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

        // 1. Granted virtual paths resolve through the resource registry.
        //    Filters must be applied to the real file path: the virtual root
        //    contains a hash and cannot reveal hidden or read-only ancestors.
        if (resourceRegistry != null && resourceRegistry.isVirtualRootPrefix(normalized)) {
            Optional<FileObject> granted = resourceRegistry.resolve(path);
            if (granted.isEmpty()) {
                return new PathResult.Err("Granted virtual path does not resolve: " + path
                        + ". Accepted paths are {projectName}/relative/path, main-project-relative or granted virtual paths (/tmp...).");
            }
            FileObject file = granted.get();
            String realPath = normalizePath(file.getPath());
            if (isHiddenPath(realPath)) {
                return new PathResult.Err("Access denied by file filter: " + path);
            }
            return new PathResult.Ok(file, isReadOnlyPath(realPath));
        }

        // 2/3. Project-prefixed paths or the main-project fallback.
        Target target = resolveTarget(normalized);
        if (target == null) {
            return new PathResult.Err("No project is available. Add a project to the agent; accepted paths are {projectName}/relative/path or granted virtual paths (/tmp...).");
        }
        if (!target.relativePath().isEmpty() && isHiddenPath(target.relativePath())) {
            return new PathResult.Err("Access denied by file filter: " + path);
        }

        FileObject current = target.project().projectRoot();
        for (String segment : target.relativePath().split("/")) {
            if (segment.isEmpty() || segment.equals(".")) {
                continue;
            }
            if (segment.equals("..")) {
                return new PathResult.Err("Path escapes project root: " + path);
            }
            current = current.getFileObject(segment);
            if (current == null) {
                return new PathResult.Err("Path does not resolve inside project " + target.project().safeName()
                        + ": " + path + ". Accepted paths are {projectName}/relative/path or granted virtual paths (/tmp...).");
            }
        }
        return new PathResult.Ok(current, isReadOnlyPath(target.relativePath()));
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

        // 1. Granted virtual parents resolve through the resource registry.
        //    Resolution is grant-aware: only granted folders host new files;
        //    a granted file allows writes/replacement at its own exact path.
        //    Filters are checked against real paths, including the prospective
        //    file name when a new child is created in a granted folder.
        if (resourceRegistry != null) {
            int slash = normalized.lastIndexOf('/');
            String dirPart = slash < 0 ? "" : normalized.substring(0, slash);
            if (!dirPart.isEmpty() && resourceRegistry.isVirtualRootPrefix(dirPart)) {
                String fileName = fileNameOf(normalized);
                if (fileName.isBlank() || fileName.equals(".") || fileName.equals("..")) {
                    return new NewPathResult.Err("Invalid file name: " + path);
                }
                // Granted folder parent: new files may be created inside it.
                Optional<FileObject> dir = resourceRegistry.resolve(dirPart);
                if (dir.isPresent() && dir.get().isFolder()) {
                    FileObject parent = dir.get();
                    String realTargetPath = normalizePath(parent.getPath() + "/" + fileName);
                    if (isHiddenPath(realTargetPath)) {
                        return new NewPathResult.Err("Access denied by file filter: " + path);
                    }
                    if (isReadOnlyPath(realTargetPath)) {
                        return new NewPathResult.Err("Path is read-only: " + path);
                    }
                    return new NewPathResult.Ok(parent, fileName);
                }
                // Exact granted file: allow writes/replacement of the granted
                // file itself without opening its containing folder.
                Optional<FileObject> target = resourceRegistry.resolve(normalized);
                if (target.isPresent() && !target.get().isFolder() && target.get().getParent() != null) {
                    FileObject file = target.get();
                    String realTargetPath = normalizePath(file.getPath());
                    if (isHiddenPath(realTargetPath)) {
                        return new NewPathResult.Err("Access denied by file filter: " + path);
                    }
                    if (isReadOnlyPath(realTargetPath)) {
                        return new NewPathResult.Err("Path is read-only: " + path);
                    }
                    return new NewPathResult.Ok(file.getParent(), fileName);
                }
                return new NewPathResult.Err("Parent folder is not granted as a folder: " + dirPart
                        + ". Only individually granted files are accessible; grant the folder itself to create new files inside it.");
            }
        }

        // 2/3. Project-prefixed paths or the main-project fallback.
        Target target = resolveTarget(normalized);
        if (target == null) {
            return new NewPathResult.Err("No project is available. Add a project to the agent; accepted paths are {projectName}/relative/path or granted virtual paths (/tmp...).");
        }
        if (isHiddenPath(target.relativePath())) {
            return new NewPathResult.Err("Access denied by file filter: " + path);
        }
        if (isReadOnlyPath(target.relativePath())) {
            return new NewPathResult.Err("Path is read-only: " + path);
        }

        String fileName = fileNameOf(normalized);
        if (fileName.isBlank() || fileName.equals(".") || fileName.equals("..")) {
            return new NewPathResult.Err("Invalid file name: " + path);
        }
        int slash = target.relativePath().lastIndexOf('/');
        String dirPart = slash < 0 ? "" : target.relativePath().substring(0, slash);

        FileObject current = target.project().projectRoot();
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
                            + " in project " + target.project().safeName()
                            + ". Accepted paths are {projectName}/relative/path or granted virtual paths (/tmp...).");
                }
                current = next;
            }
        }
        return new NewPathResult.Ok(current, fileName);
    }

    private static String fileNameOf(String normalizedPath) {
        int slash = normalizedPath.lastIndexOf('/');
        return slash < 0 ? normalizedPath : normalizedPath.substring(slash + 1);
    }

}
