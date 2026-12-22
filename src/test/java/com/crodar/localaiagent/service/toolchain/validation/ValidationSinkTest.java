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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Tests the flag-to-status mapping and the per-file problem cap of
 * {@link ValidationSink}.
 *
 * <p>The assertions are written as invariants relative to the cap
 * ({@code MAX_PROBLEMS_PER_FILE}), so they keep holding when the cap value
 * changes and never encode hand-computed counts.</p>
 *
 * @author Danil
 */
public class ValidationSinkTest {

    @Test
    void fileWithoutParserIsNeverValid() {
        ParseOutcome outcome = new ValidationSink().toOutcome();

        assertEquals(ValidationStatus.NOT_VALIDATED, outcome.status());
        assertFalse(outcome.validated());
        assertTrue(outcome.problems().isEmpty());
    }

    @Test
    void parsedWithoutDiagnosticsIsNotValid() {
        ValidationSink sink = new ValidationSink();
        sink.parserRan();

        ParseOutcome outcome = sink.toOutcome();

        assertEquals(ValidationStatus.NO_DIAGNOSTICS, outcome.status());
        assertFalse(outcome.validated());
        assertTrue(outcome.problems().isEmpty());
    }

    @Test
    void parsedWithDiagnosticsAndNoProblemsIsValid() {
        ValidationSink sink = new ValidationSink();
        sink.parserRan();
        sink.diagnosticsAvailable();

        ParseOutcome outcome = sink.toOutcome();

        assertEquals(ValidationStatus.VALID, outcome.status());
        assertTrue(outcome.validated());
        assertTrue(outcome.problems().isEmpty());
    }

    @Test
    void problemsWinOverDiagnosticsAvailability() {
        ValidationSink sink = new ValidationSink();
        sink.parserRan();
        sink.diagnosticsAvailable();

        assertTrue(sink.addProblem("offset 1-2 [ERROR]: bad token"));

        ParseOutcome outcome = sink.toOutcome();
        assertEquals(ValidationStatus.ERRORS, outcome.status());
        assertTrue(outcome.validated());
        assertEquals(1, outcome.problems().size());
    }

    @Test
    void failureWinsOverEverything() {
        ValidationSink sink = new ValidationSink();
        sink.parserRan();
        sink.diagnosticsAvailable();

        sink.fail("Parser task failed: no CSL API");

        ParseOutcome outcome = sink.toOutcome();
        assertEquals(ValidationStatus.FAILED, outcome.status());
        assertFalse(outcome.validated());
        assertFalse(outcome.problems().isEmpty());
    }

    @Test
    void problemsBelowTheCapAreKeptWithoutAMarker() {
        ValidationSink sink = new ValidationSink();

        for (int i = 0; i < ValidationSink.MAX_PROBLEMS_PER_FILE - 1; i++) {
            assertTrue(sink.addProblem("problem " + i));
        }

        assertFalse(sink.capReached());
        assertTrue(sink.problemCount() < ValidationSink.MAX_PROBLEMS_PER_FILE);
        assertEquals(0, countMarkers(sink));
    }

    @Test
    void capIsEnforcedWithoutDuplicatingTheMarker() {
        ValidationSink sink = new ValidationSink();
        int offered = ValidationSink.MAX_PROBLEMS_PER_FILE * 2;

        for (int i = 0; i < offered; i++) {
            sink.addProblem("problem " + i);
        }

        assertTrue(sink.capReached());
        assertTrue(sink.problemCount() <= ValidationSink.MAX_PROBLEMS_PER_FILE + 1);
        assertEquals(1, countMarkers(sink));

        // Nothing offered after the cap is accepted anymore.
        int stored = sink.problemCount();
        assertFalse(sink.addProblem("problem offered after the cap"));
        assertEquals(stored, sink.problemCount());
    }

    /**
     * @param sink sink to inspect
     * @return amount of truncation markers stored in the sink
     */
    private static int countMarkers(ValidationSink sink) {
        return (int) sink.problems().stream()
                .filter(problem -> ValidationSink.TRUNCATION_MARKER.equals(problem))
                .count();
    }
}