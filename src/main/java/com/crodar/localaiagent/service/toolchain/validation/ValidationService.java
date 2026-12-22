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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Exceptions;

/**
 * Single entry point of file validation: picks the strategy that fits the file,
 * runs it, and reports the outcome. Also provides the project-wide scan used by
 * the agent tools.
 *
 * <p>The service is read-only and knows nothing about the agent, projects or
 * path filters: the caller decides which files may be looked at by passing a
 * {@code skippable} predicate to {@link #scan}. Validation never writes to the
 * validated files.</p>
 *
 * @author Danil
 */
public final class ValidationService {

    /**
     * Default amount of source files checked by a project-wide scan.
     */
    public static final int DEFAULT_SCAN_LIMIT = 500;

    private ValidationService() {
    }

    /**
     * Validates a single file with the IDE parsing API, using the strategy that
     * fits its file type.
     *
     * @param file file to validate
     * @return outcome of the validation attempt
     */
    public static ParseOutcome validate(FileObject file) {
        ValidationSink sink = new ValidationSink();
        try {
            ValidatorRegistry.forFile(file).collect(file, sink);
        } catch (Exception ex) {
            Exceptions.printStackTrace(ex);
            sink.fail("Parsing failed: " + ex.getMessage());
        }
        return sink.toOutcome();
    }

    /**
     * Walks the tree under {@code root} and validates every source file, up to
     * {@code fileLimit} files.
     *
     * @param root folder to scan
     * @param skippable predicate rejecting the files and folders to skip; owned
     * by the caller, so the toolchain access rules stay in one place
     * @param fileLimit maximum amount of source files to check, values
     * {@code 0} and below select {@link #DEFAULT_SCAN_LIMIT}
     * @return aggregate of the scan
     */
    public static ScanOutcome scan(FileObject root, Predicate<FileObject> skippable, int fileLimit) {
        int limit = fileLimit > 0 ? fileLimit : DEFAULT_SCAN_LIMIT;
        List<String> entries = new ArrayList<>();
        int checked = 0;
        int invalid = 0;
        int notValidated = 0;
        int noDiagnostics = 0;

        Deque<FileObject> queue = new ArrayDeque<>();
        queue.push(root);

        while (!queue.isEmpty() && checked < limit) {
            FileObject folder = queue.pop();
            for (FileObject child : folder.getChildren()) {
                if (skippable.test(child)) {
                    continue;
                }
                if (child.isFolder()) {
                    queue.push(child);
                    continue;
                }
                if (!SourceFileTypes.isSource(child.getExt())) {
                    continue;
                }
                checked++;
                ParseOutcome outcome = validate(child);
                switch (outcome.status()) {
                    case NOT_VALIDATED -> notValidated++;
                    case NO_DIAGNOSTICS -> noDiagnostics++;
                    case ERRORS -> {
                        invalid++;
                        entries.add("%s -> %d problem(s); first: %s".formatted(
                                relative(root, child), outcome.problems().size(), outcome.problems().get(0)));
                    }
                    case FAILED -> entries.add("%s -> validation failed: %s".formatted(
                            relative(root, child), String.join("; ", outcome.problems())));
                    case VALID -> {
                        // A valid file contributes no entry.
                    }
                }
                if (invalid >= limit) {
                    entries.add("... list truncated at %d entries".formatted(limit));
                    break;
                }
            }
        }
        return new ScanOutcome(checked, invalid, notValidated, noDiagnostics, entries);
    }

    /**
     * @param root folder the scanned paths are relative to
     * @param file validated file
     * @return path of the file relative to the scan root, or its name when the
     * files share no common hierarchy
     */
    private static String relative(FileObject root, FileObject file) {
        String relative = FileUtil.getRelativePath(root, file);
        return relative != null ? relative : file.getNameExt();
    }
}