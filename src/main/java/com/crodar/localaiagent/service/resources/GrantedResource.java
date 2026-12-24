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

import java.util.Objects;
import org.openide.filesystems.FileObject;

/**
 * A resource granted by the user to the agent, as stored in the
 * {@link ResourceRegistry}: the granted file together with its readable
 * display path for the UI list (never {@code FileObject.toString()}) and
 * its virtual root (for example {@code /tmp1a2b3c4d}) used by the toolchain
 * path resolution and the system message notice.
 *
 * <p>Resources created by {@link ResourceRegistry} derive their display path
 * from the registry whenever it is read. Consequently, adding or removing a
 * registered project immediately changes the path from an absolute path to
 * the {@code {safeName}/relative/path} scheme (or back), without requiring a
 * new grant or a listener notification.</p>
 *
 * <p>Renders as a {@link Resource} list entry: {@code file: path} for files
 * and {@code dir: path} for folders.</p>
 *
 * @author Danil
 */
public final class GrantedResource implements Resource {

    private final FileObject file;
    private final String virtualRoot;
    private final ResourceRegistry resourceRegistry;
    private final String fixedDisplayPath;

    /**
     * Creates a standalone resource with a fixed display path. This constructor
     * retains the original value-object API for callers that do not need a
     * project-aware registry.
     *
     * @param file granted file or folder
     * @param displayPath fixed readable display path
     * @param virtualRoot virtual root of the resource, leading slash included
     */
    public GrantedResource(FileObject file, String displayPath, String virtualRoot) {
        this.file = file;
        this.virtualRoot = virtualRoot;
        this.resourceRegistry = null;
        this.fixedDisplayPath = displayPath;
    }

    /**
     * Creates a registry-owned resource whose display path is calculated on
     * every access.
     */
    GrantedResource(FileObject file, String virtualRoot, ResourceRegistry resourceRegistry) {
        this.file = file;
        this.virtualRoot = virtualRoot;
        this.resourceRegistry = resourceRegistry;
        this.fixedDisplayPath = null;
    }

    public FileObject file() {
        return file;
    }

    public String virtualRoot() {
        return virtualRoot;
    }

    /**
     * @return the current readable display path, including the current project
     *         safe-name context when this resource belongs to a registry
     */
    public String displayPath() {
        return resourceRegistry == null ? fixedDisplayPath : resourceRegistry.displayPath(file);
    }

    @Override
    public String display() {
        return (file.isFolder() ? "dir: " : "file: ") + displayPath();
    }

    @Override
    public String toString() {
        return display();
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof GrantedResource other)) {
            return false;
        }
        return Objects.equals(file, other.file)
                && Objects.equals(virtualRoot, other.virtualRoot)
                && Objects.equals(fixedDisplayPath, other.fixedDisplayPath);
    }

    @Override
    public int hashCode() {
        return Objects.hash(file, virtualRoot, fixedDisplayPath);
    }
}
