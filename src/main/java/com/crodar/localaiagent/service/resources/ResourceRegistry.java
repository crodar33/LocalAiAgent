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
package com.crodar.localaiagent.service.resources;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ProjectUtils;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 * Registry of resources explicitly granted by the user to the AI agent.
 * This is the single source of truth for granted resources: the UI list and
 * the toolchain both read from it.
 *
 * <p>Ownership: the registry is created and owned by the UI top component and
 * injected into every {@link com.crodar.localaiagent.provider.Provider} (via
 * its {@code LocalToolProvider}), so grants survive provider rebuilds (for
 * example when the user switches the model). It outlives providers but never
 * persists across sessions.</p>
 *
 * <p>Each granted resource (file or folder) is stored as a
 * {@link GrantedResource} (file + display path + virtual root) and mapped to
 * a virtual root {@code /tmp{hash}} derived from the SHA-256 of the absolute
 * path of its common ancestor: for a file the ancestor is its parent folder,
 * for a folder the ancestor is the folder itself. Resources sharing the same
 * ancestor folder share the same virtual root, so the model sees them as
 * related (for example {@code /home/u/project/file1.txt} and
 * {@code /home/u/project/data/file4.txt} become {@code /tmp{hash}/file1.txt}
 * and {@code /tmp{hash}/data/file4.txt}).</p>
 *
 * <p>Grants are intentional: resolving a granted virtual path bypasses the
 * project-root restriction and the hidden/read-only file filters. Grants are
 * dropped by {@link #revokeAll()} after a message is sent or the active
 * project changes.</p>
 *
 * <p>Thread safety: the maps are concurrent; tool calls and UI calls may run
 * on different threads.</p>
 *
 * @author Danil
 */
public final class ResourceRegistry {

    /**
     * Prefix of every virtual root, followed by the hash. Displayed with a
     * leading slash: {@code /tmp{hash}}. Stored keys have no leading slash.
     */
    static final String VIRTUAL_ROOT_PREFIX = "tmp";

    private final Map<String, FileObject> virtualRoots = new ConcurrentHashMap<>();
    private final Map<String, GrantedResource> grantedByPath = new ConcurrentHashMap<>();
    private FileObject projectRoot;
    private String projectName;
    /**
     * Version of the granted state: incremented on every new grant, so a
     * changed list can be detected without scanning. Grants are not revoked
     * on send, so the state usually stays stable within a session.
     */
    private volatile long grantVersion = 0;
    /**
     * The {@link #grantVersion} value at the time the granted-resource notice
     * was last announced to a provider; mismatch means the notice is pending.
     */
    private volatile long notifiedVersion = 0;

    /**
     * Sets the project context used to compute readable display paths of
     * granted resources: resources inside the project are shown relative to
     * the project root (prefixed with the project name), others by their
     * absolute path. Passing null clears the context (display paths become
     * absolute). Does not affect existing grants.
     *
     * @param project active project or null
     */
    public void setActiveProject(Project project) {
        if (project == null) {
            projectRoot = null;
            projectName = null;
            return;
        }
        projectRoot = project.getProjectDirectory();
        String name = null;
        try {
            name = ProjectUtils.getInformation(project).getDisplayName();
        } catch (RuntimeException ignored) {
            // project information unavailable; display paths fall back to absolute paths
        }
        projectName = name;
    }

    /**
     * Registers a granted resource: computes its virtual root and display
     * path and stores the {@link GrantedResource} record. Granting the same
     * resource twice returns the existing record (dedupe by path). Invalid or
     * null resources are ignored.
     *
     * @param resource granted file or folder
     * @return the stored record, or null when the resource was ignored
     */
    public GrantedResource grant(FileObject resource) {
        if (resource == null || !resource.isValid()) {
            return null;
        }
        String key = normalize(resource.getPath());
        GrantedResource existing = grantedByPath.get(key);
        if (existing != null) {
            return existing;
        }
        FileObject ancestor = resource.isFolder() ? resource : resource.getParent();
        if (ancestor == null) {
            return null;
        }
        String rootKey = virtualRootKey(ancestor);
        virtualRoots.putIfAbsent(rootKey, ancestor);
        GrantedResource record = new GrantedResource(resource,
                displayPathOf(resource, projectRoot, projectName), "/" + rootKey);
        grantedByPath.put(key, record);
        grantVersion++;
        return record;
    }
    /**
     * @return true when there are granted resources whose state was not yet
     *         announced to the model (the grant version counter differs from
     *         the announced one); used by providers to decide whether to
     *         insert the granted-resource notice into chat history
     */
    public boolean isNoticePending() {
        return !grantedByPath.isEmpty() && grantVersion != notifiedVersion;
    }

    /**
     * Marks the current registry state as announced: later requests do not
     * resend the notice until the granted state changes again (a new grant
     * bumps {@code grantVersion} and makes the notice pending once more).
     */
    public void markNoticeDelivered() {
        notifiedVersion = grantVersion;
    }

    /**
     * Resets the announced state: a freshly initialized provider (fresh chat
     * memory) must receive the notice again even though the grants themselves
     * are unchanged. Called from provider init.
     */
    public void resetNoticeState() {
        notifiedVersion = 0;
    }

    /**
     * @return all granted resources sorted by display path; used to rebuild
     *         the UI added-files list
     */
    public List<GrantedResource> grantedResources() {
        return grantedByPath.values().stream()
                .sorted(Comparator.comparing(GrantedResource::displayPath))
                .toList();
    }

    /**
     * @return readable display paths of all granted resources, sorted; used
     *         to rebuild the UI added-files list
     */
    public List<String> grantedDisplayPaths() {
        return grantedByPath.values().stream()
                .map(GrantedResource::displayPath)
                .sorted()
                .toList();
    }

    /**
     * Resolves a virtual path (for example {@code /tmp{hash}/data/file.txt})
     * to the real {@link FileObject}. Matching is prefix-based on full path
     * segments; partial segment matches are rejected.
     *
     * @param virtualPath path starting with a granted virtual root
     * @return the resolved file object, or empty if the path is not virtual
     *         or does not resolve
     */
    public Optional<FileObject> resolve(String virtualPath) {
        if (virtualPath == null || virtualPath.isBlank()) {
            return Optional.empty();
        }
        String normalized = normalize(virtualPath);
        for (Map.Entry<String, FileObject> entry : virtualRoots.entrySet()) {
            String root = entry.getKey();
            if (normalized.equals(root)) {
                return Optional.of(entry.getValue());
            }
            if (normalized.startsWith(root + "/")) {
                return resolveSegments(entry.getValue(), normalized.substring(root.length() + 1));
            }
        }
        return Optional.empty();
    }

    /**
     * Checks whether the given path points at a granted virtual root or
     * anything inside it (full path segment match).
     */
    public boolean isVirtualPath(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        String normalized = normalize(path);
        for (String root : virtualRoots.keySet()) {
            if (normalized.equals(root) || normalized.startsWith(root + "/")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Virtual path of the given granted record: for a folder the virtual
     * root itself; for a file the root plus its name (for example
     * {@code /tmp1a2b3c4d/file1.txt}). Used to build the granted-resource
     * notice so the model knows exactly which resources are granted.
     */
    public static String virtualPathOf(GrantedResource record) {
        FileObject resource = record.file();
        if (resource.isFolder()) {
            return record.virtualRoot();
        }
        return record.virtualRoot() + "/" + resource.getNameExt();
    }

    /**
     *         (for example {@code /tmp1a2b3c4d}), sorted; used to build the
     *         granted-resource notice
     *         system message notice
     */
    public List<String> grantedVirtualPaths() {
        return virtualRoots.keySet().stream()
                .map(root -> "/" + root)
                .sorted()
                .toList();
    }

    /**
     * Display helper: virtual root of the given resource, formatted with a
     * leading slash (for example {@code /tmp1a2b3c4d}).
     */
    public String virtualRootOf(FileObject resource) {
        if (resource == null) {
            return null;
        }
        FileObject ancestor = resource.isFolder() ? resource : resource.getParent();
        return ancestor == null ? null : "/" + virtualRootKey(ancestor);
    }

    /**
     * @return true when no resources are granted
     */
    public boolean isEmpty() {
        return grantedByPath.isEmpty();
    }

    /**
    /**
     * Drops all grants. Called when the active project changes; grants are no
     * longer revoked on message send (the announced notice stays in chat
     * history for the whole session). The project display context is kept.
     */
    public void revokeAll() {
        virtualRoots.clear();
        grantedByPath.clear();
    }

    /**
     * Readable display path for the UI list: a resource inside the given
     * project root is shown as {@code projectName/relative/path} (folders end
     * with {@code /}); a resource outside the project is shown by its
     * absolute path (folders end with {@code /}).
     */
    public static String displayPathOf(FileObject resource, FileObject projectRoot, String projectName) {
        if (resource == null) {
            return "";
        }
        boolean folder = resource.isFolder();
        if (projectRoot != null) {
            String rootPath = projectRoot.getPath();
            String resourcePath = resource.getPath();
            if (resourcePath.startsWith(rootPath)) {
                String relative = resourcePath.substring(rootPath.length());
                if (relative.startsWith("/")) {
                    relative = relative.substring(1);
                }
                if (!relative.isEmpty()) {
                    String display = (projectName == null || projectName.isBlank())
                            ? relative
                            : projectName + "/" + relative;
                    return folder ? display + "/" : display;
                }
            }
        }
        String absolute = resource.getPath();
        if (folder && !absolute.endsWith("/")) {
            absolute += "/";
        }
        return absolute;
    }

    private static Optional<FileObject> resolveSegments(FileObject root, String relativePath) {
        FileObject current = root;
        for (String segment : relativePath.split("/")) {
            if (segment.isEmpty() || segment.equals(".")) {
                continue;
            }
            if (segment.equals("..")) {
                return Optional.empty();
            }
            current = current.getFileObject(segment);
            if (current == null) {
                return Optional.empty();
            }
        }
        return Optional.of(current);
    }

    /**
     * Normalizes a path for matching: unifies backslashes to forward slashes
     * and strips leading slashes. Matching stays segment-based, so
     * {@code /tmpabc} never matches {@code /tmpabcdef/...}.
     */
    static String normalize(String path) {
        return path.replace('\\', '/').replaceAll("^/+", "");
    }

    static String virtualRootKey(FileObject ancestor) {
        return VIRTUAL_ROOT_PREFIX + shortHash(pathForHash(ancestor));
    }

    private static String pathForHash(FileObject ancestor) {
        try {
            File file = FileUtil.toFile(ancestor);
            if (file != null) {
                return file.getAbsolutePath();
            }
        } catch (RuntimeException ignored) {
            // non-physical file object; fall back to its logical path
        }
        return ancestor.getPath();
    }

    /**
     * SHA-256 of the given string, first 8 hex characters.
     */
    static String shortHash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(8);
            for (int i = 0; i < 4; i++) {
                sb.append(String.format("%02x", hash[i]));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 must be available", ex);
        }
    }
}
