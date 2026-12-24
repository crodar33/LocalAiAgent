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
package com.crodar.localaiagent.service.projects;

import com.crodar.localaiagent.service.resources.ResourceRegistry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ProjectUtils;
import org.openide.filesystems.FileObject;

/**
 * Registry of projects available to the AI agent. This is the single source
 * of truth for the project list: the UI (title label, added-resources list)
 * and the toolchain path resolution both read from it.
 *
 * <p>Ownership: the registry is created and owned by the UI top component and
 * injected into every
 * {@link com.crodar.localaiagent.provider.Provider} (via its
 * {@code LocalToolProvider}), so the project list survives provider rebuilds.
 * It never persists across sessions.</p>
 *
 * <p>Projects are insertion ordered: the first added project is the MAIN
 * project (shown in the UI title and receiving unprefixed toolchain paths);
 * removal is FIFO, so the next added project becomes main. Each project gets
 * a stable safe name ({@code sanitizedDisplayName_shortHash}) used as the
 * {@code {projectName}/...} path prefix.</p>
 *
 * <p>A version counter plus a removed log drive the state-change notice:
 * providers detect changes without scanning and announce revoked access and
 * the new available state into chat history.</p>
 *
 * <p>Thread safety: all mutating operations are synchronized; tool calls and
 * UI calls may run on different threads.</p>
 *
 * @author Danil
 */
public final class ProjectRegistry {

    /**
     * Fallback safe-name prefix when the display name sanitizes to empty
     * (for example a fully non-latin display name).
     */
    static final String FALLBACK_NAME = "project";

    private final List<RegisteredProject> orderedProjects = new ArrayList<>();
    private final Map<String, RegisteredProject> bySafeName = new HashMap<>();
    private final Map<String, RegisteredProject> byRootPath = new HashMap<>();
    private final List<String> removedLog = new ArrayList<>();
    /**
     * Version of the available-projects state: incremented on every add or
     * remove, so a changed list can be detected without scanning.
     */
    private volatile long stateVersion = 0;
    /**
     * The {@link #stateVersion} value at the time the state notice was last
     * announced to a provider; mismatch means the notice is pending.
     */
    private volatile long notifiedVersion = 0;

    /**
     * Registers a project. Adding the same project twice (same root path) is
     * a no-op returning the existing record; the order and the main project
     * stay unchanged. Null projects or projects without a root directory are
     * ignored.
     *
     * @param project project to register
     * @return the stored (or existing) record, or null when the project was
     *         ignored
     */
    public synchronized RegisteredProject add(Project project) {
        if (project == null) {
            return null;
        }
        FileObject root = project.getProjectDirectory();
        if (root == null) {
            return null;
        }
        String rootPath = normalize(root.getPath());
        RegisteredProject existing = byRootPath.get(rootPath);
        if (existing != null) {
            return existing;
        }
        String displayName = displayNameOf(project);
        String safeName = safeNameOf(displayName, root);
        RegisteredProject record = new RegisteredProject(project, safeName, displayName, root);
        orderedProjects.add(record);
        bySafeName.put(safeName, record);
        byRootPath.put(rootPath, record);
        stateVersion++;
        return record;
    }

    /**
     * Removes a project from the available set.
     *
     * @param project project to remove
     * @return true when the project was registered and removed
     */
    public synchronized boolean remove(Project project) {
        if (project == null || project.getProjectDirectory() == null) {
            return false;
        }
        return removeByRootPath(normalize(project.getProjectDirectory().getPath()));
    }

    /**
     * Removes a project by its safe name.
     *
     * @param safeName safe path prefix of the project
     * @return true when the project was registered and removed
     */
    public synchronized boolean removeBySafeName(String safeName) {
        if (safeName == null || safeName.isBlank()) {
            return false;
        }
        RegisteredProject record = bySafeName.get(safeName);
        if (record == null) {
            return false;
        }
        return removeByRootPath(normalize(record.projectRoot().getPath()));
    }

    private boolean removeByRootPath(String rootPath) {
        RegisteredProject record = byRootPath.remove(rootPath);
        if (record == null) {
            return false;
        }
        orderedProjects.remove(record);
        bySafeName.remove(record.safeName());
        removedLog.add("project: " + record.displayName() + " (" + record.safeName() + ")");
        stateVersion++;
        return true;
    }

    /**
     * Removes all projects.
     */
    public synchronized void clear() {
        if (orderedProjects.isEmpty()) {
            return;
        }
        for (RegisteredProject record : orderedProjects) {
            removedLog.add("project: " + record.displayName() + " (" + record.safeName() + ")");
        }
        orderedProjects.clear();
        bySafeName.clear();
        byRootPath.clear();
        stateVersion++;
    }

    /**
     * @param safeName safe path prefix
     * @return the registered project with that safe name, if any
     */
    public synchronized Optional<RegisteredProject> findBySafeName(String safeName) {
        if (safeName == null || safeName.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(bySafeName.get(safeName));
    }

    /**
     * Finds the project whose root is the given file object or an ancestor of
     * it (full path segment match).
     *
     * @param resource file object inside a project root or the root itself
     * @return the owning registered project, if any
     */
    public synchronized Optional<RegisteredProject> findByPath(FileObject resource) {
        if (resource == null) {
            return Optional.empty();
        }
        String resourcePath = normalize(resource.getPath());
        for (RegisteredProject record : orderedProjects) {
            String rootPath = normalize(record.projectRoot().getPath());
            if (resourcePath.equals(rootPath) || resourcePath.startsWith(rootPath + "/")) {
                return Optional.of(record);
            }
        }
        return Optional.empty();
    }

    /**
     * @return the main project (the first added one), if any
     */
    public synchronized Optional<RegisteredProject> mainProject() {
        return orderedProjects.isEmpty() ? Optional.empty() : Optional.of(orderedProjects.get(0));
    }

    /**
     * @return all registered projects in insertion order (first is main)
     */
    public synchronized List<RegisteredProject> projects() {
        return List.copyOf(orderedProjects);
    }

    /**
     * @return all safe names in insertion order
     */
    public synchronized List<String> safeNames() {
        return orderedProjects.stream().map(RegisteredProject::safeName).toList();
    }

    /**
     * @return true when no projects are registered
     */
    public synchronized boolean isEmpty() {
        return orderedProjects.isEmpty();
    }

    /**
     * @return the number of registered projects
     */
    public synchronized int size() {
        return orderedProjects.size();
    }

    /**
     * @return true when there are projects whose state was not yet announced
     *         to the model (the version counter differs from the announced
     *         one); used by providers to decide whether to insert the
     *         state-change notice into chat history
     */
    public boolean isNoticePending() {
        return stateVersion != notifiedVersion;
    }

    /**
     * Marks the current registry state as announced and clears the removed
     * log: later requests do not resend the notice until the state changes
     * again.
     */
    public synchronized void markNoticeDelivered() {
        notifiedVersion = stateVersion;
        removedLog.clear();
    }

    /**
     * Resets the announced state: a freshly initialized provider (fresh chat
     * memory) must receive the notice again even though the project list is
     * unchanged. Called from provider init.
     */
    public void resetNoticeState() {
        notifiedVersion = 0;
    }

    /**
     * @return display lines of projects removed since the last notice; used
     *         to announce revoked access
     */
    public synchronized List<String> removedLog() {
        return List.copyOf(removedLog);
    }

    /**
     * Builds the stable safe name for a project: sanitized display name
     * (lowercase letters, digits, {@code -} and {@code _} only; empty result
     * falls back to {@code project}) plus a short hash of the absolute root
     * path. Deterministic and stable across sessions.
     *
     * @param displayName project display name (may be null)
     * @param root        project root directory
     * @return the safe name
     */
    public static String safeNameOf(String displayName, FileObject root) {
        String sanitized = displayName == null
                ? ""
                : displayName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        if (sanitized.isEmpty()) {
            sanitized = FALLBACK_NAME;
        }
        return sanitized + "_" + ResourceRegistry.shortHash(ResourceRegistry.pathForHash(root));
    }

    private static String displayNameOf(Project project) {
        try {
            return ProjectUtils.getInformation(project).getDisplayName();
        } catch (RuntimeException ignored) {
            // project information unavailable; fall back to the root name
            FileObject root = project.getProjectDirectory();
            return root == null ? FALLBACK_NAME : root.getNameExt();
        }
    }

    /**
     * Normalizes a path for matching: unifies backslashes to forward slashes
     * and strips leading slashes.
     */
    static String normalize(String path) {
        return path.replace('\\', '/').replaceAll("^/+", "");
    }
}