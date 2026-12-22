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

import java.util.ArrayList;
import java.util.List;

/**
 * Mutable accumulator shared between parse callbacks: whether any parser ran,
 * whether any parser result provided diagnostics, whether parsing failed, and
 * the collected problems (capped at {@link #MAX_PROBLEMS_PER_FILE} with a
 * single truncation marker).
 *
 * <p>This is the only place where the accumulated flags are translated into a
 * {@link ParseOutcome}, so the status mapping cannot diverge between validators.</p>
 *
 * @author Danil
 */
final class ValidationSink {

    /**
     * Safety cap for the amount of problems reported for a single file.
     */
    static final int MAX_PROBLEMS_PER_FILE = 50;

    /**
     * Marker appended once when the per-file cap is reached.
     */
    static final String TRUNCATION_MARKER = "... truncated at %d problems".formatted(MAX_PROBLEMS_PER_FILE);

    private boolean parserRan;
    private boolean diagnosticsAvailable;
    private boolean failed;
    private final List<String> problems = new ArrayList<>();

    /**
     * Marks that at least one parser produced a result for the file.
     */
    void parserRan() {
        parserRan = true;
    }

    /**
     * Marks that at least one parser result provided diagnostics.
     */
    void diagnosticsAvailable() {
        diagnosticsAvailable = true;
    }

    /**
     * Records a parsing failure; the outcome becomes {@link ValidationStatus#FAILED}.
     *
     * @param message failure description
     */
    void fail(String message) {
        failed = true;
        problems.add(message);
    }

    /**
     * @return {@code true} if the per-file problem cap is reached, so further
     * problems must be dropped and nested parsing must stop
     */
    boolean capReached() {
        return problems.size() >= MAX_PROBLEMS_PER_FILE;
    }

    /**
     * Appends a problem description unless the per-file cap is already reached;
     * the truncation marker is appended once when the cap is hit.
     *
     * @param problem problem description to append
     * @return {@code true} if the problem was appended, {@code false} if the cap
     * was already reached and the problem was dropped
     */
    boolean addProblem(String problem) {
        if (capReached()) {
            return false;
        }
        problems.add(problem);
        if (capReached()) {
            problems.add(TRUNCATION_MARKER);
        }
        return true;
    }

    /**
     * @return amount of collected problem descriptions (including the
     * truncation marker, when the cap was hit)
     */
    int problemCount() {
        return problems.size();
    }

    /**
     * @return immutable copy of the collected problem descriptions
     */
    List<String> problems() {
        return List.copyOf(problems);
    }

    /**
     * @return immutable outcome of the accumulated flags and problems
     */
    ParseOutcome toOutcome() {
        if (failed) {
            return new ParseOutcome(ValidationStatus.FAILED, problems);
        }
        if (!parserRan) {
            return new ParseOutcome(ValidationStatus.NOT_VALIDATED, problems);
        }
        if (!problems.isEmpty()) {
            return new ParseOutcome(ValidationStatus.ERRORS, problems);
        }
        if (!diagnosticsAvailable) {
            return new ParseOutcome(ValidationStatus.NO_DIAGNOSTICS, problems);
        }
        return new ParseOutcome(ValidationStatus.VALID, problems);
    }
}