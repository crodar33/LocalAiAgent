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

import java.util.Map;
import org.openide.filesystems.FileObject;

/**
 * Dispatches a file to the validation strategy that fits it.
 *
 * <p>File extensions needing a non-generic path are listed explicitly; every
 * other file goes through the generic parser path. Supporting another language
 * is a single entry here, and no branch of the validation code has to change.</p>
 *
 * @author Danil
 */
final class ValidatorRegistry {

    private static final FileValidator GENERIC = new EmbeddedParserValidator();

    private static final Map<String, FileValidator> BY_EXTENSION = Map.of(
            "java", new JavaFileValidator());

    private ValidatorRegistry() {
    }

    /**
     * @param file file to validate
     * @return the strategy registered for the file extension, or the generic one
     */
    static FileValidator forFile(FileObject file) {
        return BY_EXTENSION.getOrDefault(file.getExt(), GENERIC);
    }
}