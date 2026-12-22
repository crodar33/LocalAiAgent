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
 * Result of validating a single file: a {@link ValidationStatus} plus the
 * collected problem descriptions. Problems are reported as character offsets
 * into the file (start/end), not as line numbers. This record is the single
 * owner of the wording shown to the agent, so tool classes stay free of
 * formatting logic.
 *
 * @param status outcome of the validation attempt
 * @param problems problem descriptions, normally empty unless the status is
 * {@link ValidationStatus#ERRORS} or {@link ValidationStatus#FAILED}
 * @author Danil
 */
public record ParseOutcome(ValidationStatus status, List<String> problems) {

    public ParseOutcome {
        problems = problems == null ? List.of() : List.copyOf(problems);
    }

    /**
     * @return {@code true} if the file was actually checked and its diagnostics
     * were available, so the result says something about its correctness
     */
    public boolean validated() {
        return status == ValidationStatus.VALID || status == ValidationStatus.ERRORS;
    }

    /**
     * Renders the outcome for the agent.
     *
     * @param path path as the agent referred to the file
     * @return human readable description of the outcome
     */
    public String describe(String path) {
        return switch (status) {
            case NOT_VALIDATED -> "No IDE parser ran for %s; validation was NOT performed"
                    .formatted(path);
            case NO_DIAGNOSTICS -> ("File %s was parsed, but its parser provides no diagnostics;"
                    + " errors may not be detected").formatted(path);
            case FAILED -> "Validation failed for %s\n%s".formatted(path, String.join("\n", problems));
            case VALID -> "File %s is valid: no errors found".formatted(path);
            case ERRORS -> "File %s has %d problem(s):\n%s"
                    .formatted(path, problems.size(), String.join("\n", problems));
        };
    }
}