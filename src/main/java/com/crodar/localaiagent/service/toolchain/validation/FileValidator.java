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

import org.openide.filesystems.FileObject;

/**
 * Strategy that validates a single file with the parsing API that fits it best.
 *
 * <p>Java files cannot share the generic parser path: their parser result
 * provides no CSL diagnostics, and compiler diagnostics only exist after the
 * compilation phase inside a {@code CompilationController}. A strategy fills the
 * sink and may throw; the driver turns a thrown exception into a failed outcome,
 * so strategies stay free of error reporting.</p>
 *
 * @author Danil
 */
interface FileValidator {

    /**
     * Parses the given file and records what was found.
     *
     * @param file file to validate
     * @param sink accumulator to record parser results and problems into
     * @throws Exception if parsing itself failed
     */
    void collect(FileObject file, ValidationSink sink) throws Exception;
}