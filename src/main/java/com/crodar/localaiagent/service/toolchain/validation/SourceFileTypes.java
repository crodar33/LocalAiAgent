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
package com.crodar.localaiagent.service.toolchain.validation;

import java.util.Set;

/**
 * File extensions treated as source files during a project-wide scan, and the
 * folders that never make sense to validate (VCS / build output).
 *
 * <p>The access rules (hidden and read-only segments) are owned by the toolchain
 * path resolution, not by this class: it only decides which file names are
 * worth parsing at all.</p>
 *
 * @author Danil
 */
public final class SourceFileTypes {

    private static final Set<String> SOURCE_EXTENSIONS = Set.of(
            // languages
            "java", "js", "ts", "jsx", "tsx", "cs", "php", "jsp", "lua",
            // C / C++
            "c", "h", "cpp", "cc", "cxx", "hpp", "hxx",
            // Python
            "py", "pyi",
            // Node.js
            "mjs", "cjs", "json",
            // markup and templating
            "html", "xml", "vue", "twig", "blade", "ejs", "hbs", "phtml", "erb",
            // styles
            "css", "less", "scss", "sass",
            // data / config
            "yaml", "yml"
    );

    private static final Set<String> SKIPPED_FOLDERS = Set.of(
            ".git", ".hg", ".svn", "nbproject", "build", "dist", "target", "node_modules"
    );

    private SourceFileTypes() {
    }

    /**
     * @param extension file extension without the leading dot, may be {@code null}
     * @return {@code true} if files with this extension should be validated
     */
    public static boolean isSource(String extension) {
        return extension != null && SOURCE_EXTENSIONS.contains(extension);
    }

    /**
     * @param name folder name to check
     * @return {@code true} if the folder is never worth validating (VCS / build output)
     */
    public static boolean isAlwaysSkippedFolder(String name) {
        return SKIPPED_FOLDERS.contains(name);
    }
}