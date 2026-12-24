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

import com.crodar.localaiagent.service.projects.ProjectRegistry;
import com.crodar.localaiagent.service.projects.RegisteredProject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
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
 * {@link GrantedResource} (file + display path + virtual root) mapped to a
 * virtual root {@code /tmp{hash}} derived from the SHA-256 of the absolute
 * path of its common ancestor: for a file the ancestor is its parent folder,
 * for a folder the ancestor is the folder itself. Resolution is grant-aware:
 * a granted folder resolves to itself and all its descendants, while a
 * granted FILE resolves only to itself — granting a file never exposes its
 * containing folder (no browsing, no sibling files, no creation inside it).
 * Grant the folder itself to open the folder.</p>
 *
 * <p>When a {@link ProjectRegistry} is set, display paths of granted resources
 * inside registered projects use the project safe name scheme
 * ({@code {safeName}/relative/path}); resources outside any project are shown
 * by their absolute path. Display paths are derived dynamically from the
 * current project registry rather than frozen at grant time.</p>
 *
 * <p>Revocation is user-initiated (via the UI): {@link #revoke(FileObject)},
 * {@link #revokeByPath(String)}, {@link #revokeByVirtualPath(String)} and
 * {@link #revokeInside(FileObject)} drop grants, append to the revoked log
 * and bump the version counter so providers announce the state change. The
 * hidden/read-only filters are NOT bypassed by grants anymore: filtering is
 * enforced by the toolchain for every path.</p>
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
    private final List<String> revokedLog = new ArrayList<>();
    private volatile ProjectRegistry projectRegistry;
    /**
     * Version of the granted state: incremented on every grant or revocation,
     * so a changed list can be detected without scanning.
     */
    private volatile long grantVersion = 0;
    /**
     * The {@link #grantVersion} value at the time the granted-resource notice
     * was last announced to a provider; mismatch means the notice is pending.
     */
    private volatile long notifiedVersion = 0;

    /**
     * Sets the registry of available projects used to compute readable
     * display paths of granted resources: resources inside registered projects
     * are shown with the project safe name prefix, others by their absolute
     * path. Passing null clears the context (display paths become absolute).
     * Existing grants immediately use the new project context; display paths
     * are derived dynamically.
     *
     * @param projectRegistry registry of available projects or null
     */
    public void setProjectRegistry(ProjectRegistry projectRegistry) {
        this.projectRegistry = projectRegistry;
    }

    /**
     * Registers a granted resource: computes its virtual root and stores the
     * {@link GrantedResource}. Granting the same resource twice returns the
     * existing record (dedupe by path). Invalid or null resources are ignored.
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
        GrantedResource record = new GrantedResource(resource, "/" + rootKey, this);
        grantedByPath.put(key, record);
        grantVersion++;
        return record;
    }

    /**
     * Revokes a single granted resource by file object.
     *
     * @param resource granted file or folder
     * @return true when the resource was granted and revoked
     */
    public synchronized boolean revoke(FileObject resource) {
        if (resource == null) {
            return false;
        }
        GrantedResource removed = grantedByPath.remove(normalize(resource.getPath()));
        if (removed == null) {
            return false;
        }
        revokedLog.add(virtualPathOf(removed));
        pruneUnusedVirtualRoots();
        grantVersion++;
        return true;
    }

    /**
     * Revokes a granted resource by path: the path may be an absolute resource
     * path or a granted virtual path ({@code /tmp...}); a virtual path revokes
     * the whole virtual root (see {@link #revokeByVirtualPath(String)}).
     *
     * @param path absolute or virtual path of a granted resource
     * @return true when at least one grant was revoked
     */
    public synchronized boolean revokeByPath(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        String normalized = normalize(path);
        if (isVirtualPath(normalized)) {
            return revokeByVirtualPath(path) > 0;
        }
        Optional<FileObject> resource = fileObjectByPath(normalized);
        return resource.isPresent() && revoke(resource.get());
    }

    /**
     * Revokes every grant located under a granted virtual root (the root
     * itself and anything inside it) and removes the root.
     *
     * @param virtualPath path starting with a granted virtual root
     * @return the number of revoked grants
     */
    public synchronized int revokeByVirtualPath(String virtualPath) {
        if (virtualPath == null || virtualPath.isBlank()) {
            return 0;
        }
        String normalized = normalize(virtualPath);
        String targetRoot = null;
        for (String root : virtualRoots.keySet()) {
            if (normalized.equals(root) || normalized.startsWith(root + "/")) {
                targetRoot = root;
                break;
            }
        }
        if (targetRoot == null) {
            return 0;
        }
        String virtualRoot = "/" + targetRoot;
        int count = 0;
        for (Iterator<Map.Entry<String, GrantedResource>> it = grantedByPath.entrySet().iterator(); it.hasNext();) {
            GrantedResource record = it.next().getValue();
            if (record.virtualRoot().equals(virtualRoot)) {
                revokedLog.add(virtualPathOf(record));
                it.remove();
                count++;
            }
        }
        virtualRoots.remove(targetRoot);
        if (count > 0) {
            grantVersion++;
        }
        return count;
    }

    /**
     * Revokes every grant located inside a project root (cascade used when a
     * project is removed from the agent).
     *
     * @param projectRoot project root directory
     * @return the number of revoked grants
     */
    public synchronized int revokeInside(FileObject projectRoot) {
        if (projectRoot == null) {
            return 0;
        }
        String rootPath = normalize(projectRoot.getPath());
        int count = 0;
        for (Iterator<Map.Entry<String, GrantedResource>> it = grantedByPath.entrySet().iterator(); it.hasNext();) {
            GrantedResource record = it.next().getValue();
            String resourcePath = normalize(record.file().getPath());
            if (resourcePath.equals(rootPath) || resourcePath.startsWith(rootPath + "/")) {
                revokedLog.add(virtualPathOf(record));
                it.remove();
                count++;
            }
        }
        pruneUnusedVirtualRoots();
        if (count > 0) {
            grantVersion++;
        }
        return count;
    }

    /**
     * @return true when there are grants whose state was not yet announced
     *         to the model (the grant version counter differs from the
     *         announced one); revocations count as state changes too, so an
     *         empty-after-revoke list still triggers the notice
     */
    public boolean isNoticePending() {
        return grantVersion != notifiedVersion;
    }

    /**
     * Marks the current registry state as announced and clears the revoked
     * log: later requests do not resend the notice until the granted state
     * changes again.
     */
    public synchronized void markNoticeDelivered() {
        notifiedVersion = grantVersion;
        revokedLog.clear();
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
     * @return virtual paths of resources revoked since the last notice; used
     *         to announce revoked access (absolute filesystem paths are never
     *         exposed to the model)
     */
    public synchronized List<String> revokedLog() {
        return List.copyOf(revokedLog);
    }

    /**
     * @return all granted resources sorted by display path; used to rebuild
     *         the UI added-resources list
     */
    public List<GrantedResource> grantedResources() {
        return grantedByPath.values().stream()
                .sorted(Comparator.comparing(GrantedResource::displayPath))
                .toList();
    }

    /**
     * @return readable display paths of all granted resources, sorted; used
     *         to rebuild the UI added-resources list
     */
    public List<String> grantedDisplayPaths() {
        return grantedByPath.values().stream()
                .map(GrantedResource::displayPath)
                .sorted()
                .toList();
    }

    /**
     * Resolves a virtual path to the real {@link FileObject} with grant-aware
     * semantics: a granted FOLDER resolves to itself and all its descendants;
     * a granted FILE resolves only to itself (its containing folder stays
     * inaccessible: no browsing, no sibling access, no creation inside it).
     * Partial segment matches and {@code ..} traversal are rejected.
     *
     * @param virtualPath path starting with a granted virtual root
     * @return the resolved file object, or empty if the path is not a
     *         granted resolvable location
     */
    public Optional<FileObject> resolve(String virtualPath) {
        if (virtualPath == null || virtualPath.isBlank()) {
            return Optional.empty();
        }
        String normalized = normalize(virtualPath);
        for (GrantedResource record : grantedByPath.values()) {
            FileObject file = record.file();
            String rootKey = record.virtualRoot().substring(1);
            if (file.isFolder()) {
                // Folder grant: the folder itself and all its descendants.
                if (normalized.equals(rootKey)) {
                    return Optional.of(file);
                }
                if (normalized.startsWith(rootKey + "/")) {
                    return resolveSegments(file, normalized.substring(rootKey.length() + 1));
                }
            } else {
                // File grant: the exact file only; the containing folder is
                // not opened by a file grant.
                if (normalized.equals(rootKey + "/" + file.getNameExt())) {
                    return Optional.of(file);
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Checks whether the given path is a granted resolvable location: a
     * granted folder (itself or a descendant) or the exact virtual path of a
     * granted file.
     */
    public boolean isVirtualPath(String path) {
        return resolve(path).isPresent();
    }

    /**
     * Syntactic check: whether the given path equals a registered virtual
     * root or lies under it, regardless of what is actually granted there.
     * Used only for error messages (virtual-looking paths that do not
     * resolve), never for access decisions.
     */
    public boolean isVirtualRootPrefix(String path) {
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
     * @return granted virtual roots (for example {@code /tmp1a2b3c4d}),
     *         sorted; used to build the granted-resource notice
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
     * Drops all grants without logging individual revocations (bulk reset).
     */
    public synchronized void revokeAll() {
        if (grantedByPath.isEmpty() && virtualRoots.isEmpty()) {
            return;
        }
        virtualRoots.clear();
        grantedByPath.clear();
        grantVersion++;
    }

    /**
     * Readable display path for the UI list and notices: a resource inside a
     * registered project is shown as {@code {safeName}/relative/path} (folders
     * end with {@code /}); the project root itself is shown by its absolute
     * path without adding a trailing slash, and resources outside any
     * registered project are shown by their absolute path (folders end with
     * {@code /}).
     *
     * @param resource granted file or folder
     * @return the display path; empty string for null resources
     */
    public String displayPath(FileObject resource) {
        if (resource == null) {
            return "";
        }
        boolean folder = resource.isFolder();
        ProjectRegistry projects = projectRegistry;
        if (projects != null) {
            Optional<RegisteredProject> owner = projects.findByPath(resource);
            if (owner.isPresent()) {
                String rootPath = owner.get().projectRoot().getPath();
                String resourcePath = resource.getPath();
                if (resourcePath.equals(rootPath)) {
                    return resourcePath;
                }
                if (!resourcePath.equals(rootPath)) {
                    String relative = resourcePath.substring(rootPath.length());
                    if (relative.startsWith("/")) {
                        relative = relative.substring(1);
                    }
                    if (!relative.isEmpty()) {
                        String display = owner.get().safeName() + "/" + relative;
                        return folder ? display + "/" : display;
                    }
                }
            }
        }
        String absolute = resource.getPath();
        if (folder && !absolute.endsWith("/")) {
            absolute += "/";
        }
        return absolute;
    }

    private Optional<FileObject> fileObjectByPath(String normalizedPath) {
        for (GrantedResource record : grantedByPath.values()) {
            if (normalize(record.file().getPath()).equals(normalizedPath)) {
                return Optional.of(record.file());
            }
        }
        return Optional.empty();
    }

    private void pruneUnusedVirtualRoots() {
        if (grantedByPath.isEmpty()) {
            virtualRoots.clear();
            return;
        }
        List<String> usedRoots = grantedByPath.values().stream()
                .map(GrantedResource::virtualRoot)
                .toList();
        virtualRoots.keySet().removeIf(root -> !usedRoots.contains("/" + root));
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
    public static String normalize(String path) {
        return path.replace('\\', '/').replaceAll("^/+", "");
    }

    static String virtualRootKey(FileObject ancestor) {
        return VIRTUAL_ROOT_PREFIX + shortHash(pathForHash(ancestor));
    }

    /**
     * Physical absolute path of the given file object, falling back to its
     * logical path when the file object is not physical. Shared with
     * {@link com.crodar.localaiagent.service.projects.ProjectRegistry} for
     * safe-name hashing.
     */
    public static String pathForHash(FileObject ancestor) {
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
    public static String shortHash(String value) {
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
