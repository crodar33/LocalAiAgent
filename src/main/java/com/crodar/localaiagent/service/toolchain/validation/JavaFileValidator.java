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

import org.netbeans.api.java.source.CompilationController;
import org.netbeans.api.java.source.JavaSource;
import org.netbeans.api.java.source.Task;
import org.openide.filesystems.FileObject;

/**
 * Validation strategy for Java sources: runs the compiler phases inside a
 * {@link CompilationController} and collects the diagnostics it reports. The
 * diagnostics themselves are formatted by {@link DiagnosticFormat}, because the
 * compiler hands out an internal implementation class instead of plain
 * {@code javax.tools.Diagnostic} instances.
 *
 * @author Danil
 */
final class JavaFileValidator implements FileValidator {

    @Override
    public void collect(FileObject file, ValidationSink sink) throws Exception {
        JavaSource javaSource = JavaSource.forFileObject(file);
        if (javaSource == null) {
            // The file belongs to no source group, so nothing can be compiled.
            return;
        }
        javaSource.runUserActionTask((Task<CompilationController>) controller -> {
            sink.parserRan();
            controller.toPhase(JavaSource.Phase.UP_TO_DATE);
            DiagnosticFormat.appendAll(controller.getDiagnostics(), sink);
        }, true); // true = allow cancel
    }
}