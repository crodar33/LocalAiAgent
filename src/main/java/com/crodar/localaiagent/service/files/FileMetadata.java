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
package com.crodar.localaiagent.service.files;

import java.util.Locale;
import java.util.Objects;

/**
 * Metadata for a resolved file. The path is the model-facing safe path, never
 * an absolute filesystem path.
 *
 * @param path safe path supplied to the tool
 * @param kind detected file category
 * @param mimeType detected or estimated MIME type
 * @param size size in bytes
 * @param lastModified last-modified timestamp
 * @param directory whether the path is a directory
 */
public record FileMetadata(
        String path,
        FileKind kind,
        String mimeType,
        long size,
        long lastModified,
        boolean directory
) {

    public FileMetadata {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(mimeType, "mimeType");
    }

    /**
     * @return a human-readable size using bytes, KB, or MB
     */
    public String sizeDisplay() {
        long safeSize = Math.max(0, size);
        if (safeSize < 1024) {
            return safeSize + " B";
        }
        if (safeSize < 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.2f KB", safeSize / 1024.0);
        }
        return String.format(Locale.ROOT, "%.2f MB", safeSize / (1024.0 * 1024.0));
    }
}
