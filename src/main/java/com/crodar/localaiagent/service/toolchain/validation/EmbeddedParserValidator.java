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

import java.util.Collections;
import java.util.List;
import org.netbeans.modules.parsing.api.Embedding;
import org.netbeans.modules.parsing.api.ParserManager;
import org.netbeans.modules.parsing.api.ResultIterator;
import org.netbeans.modules.parsing.api.Source;
import org.netbeans.modules.parsing.spi.ParseException;
import org.netbeans.modules.parsing.spi.Parser;
import org.openide.filesystems.FileObject;

/**
 * Validation strategy for every file type without a dedicated path: runs the
 * registered parsers and collects CSL diagnostics of the primary result and of
 * all embedded parsers (via {@link Embedding}), so file types with embedded
 * languages (HTML with inline CSS/JS, JSP with embedded markup) are checked
 * completely, not only by their primary parser.
 *
 * <p>Diagnostics are read reflectively, because the CSL API is an optional
 * runtime capability and not a hard module dependency: results of CSL-based
 * parsers contribute their problems, results of parsers without CSL diagnostics
 * contribute none.</p>
 *
 * @author Danil
 */
final class EmbeddedParserValidator implements FileValidator {

    @Override
    public void collect(FileObject file, ValidationSink sink) throws Exception {
        Source source = Source.create(file);
        ParserManager.parse(Collections.singleton(source), resultIterator -> {
            try {
                collectIterator(resultIterator, sink);
            } catch (Throwable ex) {
                // Record link/runtime failures (e.g. a missing module dependency
                // on the CSL API) so they surface to the agent instead of
                // looking like a valid file.
                sink.fail("Parser task failed: %s".formatted(ex));
            }
        });
    }

    /**
     * Collects problems from the parse result of the given result iterator and
     * recursively from all embedded sources.
     *
     * @param iterator parse result iterator of one source
     * @param sink accumulator to append problems to
     */
    private static void collectIterator(ResultIterator iterator, ValidationSink sink) throws ParseException {
        Parser.Result result = iterator.getParserResult();
        if (result == null) {
            return;
        }
        sink.parserRan();
        if (collectResult(result, sink)) {
            sink.diagnosticsAvailable();
        }
        for (Embedding embedding : iterator.getEmbeddings()) {
            if (sink.capReached()) {
                // The per-file cap is reached: no point in parsing deeper.
                break;
            }
            ResultIterator child = iterator.getResultIterator(embedding);
            if (child != null) {
                collectIterator(child, sink);
            }
        }
    }

    /**
     * Collects problems reported by the CSL diagnostics of a single parser
     * result.
     *
     * @param result parser result to inspect
     * @param sink accumulator to append problems to
     * @return {@code true} if the result provided CSL diagnostics
     */
    private static boolean collectResult(Parser.Result result, ValidationSink sink) {
        Object value;
        try {
            value = DiagnosticFormat.invokeMember(result, "getDiagnostics", new Object[0], null);
        } catch (Throwable ex) {
            // Not a CSL parser result, or the CSL classes are not available at
            // runtime: nothing to collect here.
            return false;
        }
        if (!(value instanceof List<?> diagnostics)) {
            return false;
        }
        DiagnosticFormat.appendAll(diagnostics, sink);
        return true;
    }
}
