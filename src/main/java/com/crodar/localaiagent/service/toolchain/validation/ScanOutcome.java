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

import java.util.List;

/**
 * Aggregate of a project-wide validation scan. Problems are reported as
 * character offsets into the file (start/end), not as line numbers.
 *
 * @param checked amount of source files validated
 * @param invalid amount of files with at least one problem
 * @param notValidated amount of files no parser handled
 * @param noDiagnostics amount of files parsed without available diagnostics
 * @param entries per-file entries, paths relative to the scan root
 * @author Danil
 */
public record ScanOutcome(int checked, int invalid, int notValidated, int noDiagnostics, List<String> entries) {

    public ScanOutcome {
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    /**
     * @return human readable summary of the scan
     */
    public String describe() {
        if (entries.isEmpty() && notValidated == 0 && noDiagnostics == 0) {
            return "No invalid files found (checked %d source file(s))".formatted(checked);
        }
        return ("Checked %d source file(s), %d invalid, %d not validated (no parser ran),"
                + " %d without diagnostics:\n%s").formatted(
                checked, invalid, notValidated, noDiagnostics, String.join("\n", entries));
    }
}
