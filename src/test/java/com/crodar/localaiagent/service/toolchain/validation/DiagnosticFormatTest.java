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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.junit.jupiter.api.Test;

/**
 * Tests that {@link DiagnosticFormat} formats both diagnostic families
 * (CSL-style severity/description and {@code javax.tools.Diagnostic}-style
 * kind/message) and that accessors of a non-public implementation class stay
 * reachable through their public declaring type.
 *
 * <p>The assertions are invariants: every reported problem must carry the
 * offsets, the severity/kind and the message of the diagnostic it was built
 * from, and the collected amount must stay within the per-file cap. No
 * hand-computed counts are encoded, so the tests survive both cap and layout
 * changes.</p>
 *
 * @author Danil
 */
public class DiagnosticFormatTest {

    private static final int OFFSET_START = 3;
    private static final int OFFSET_END = 12;
    private static final String SEVERITY = "ERROR";
    private static final String DESCRIPTION = "cannot resolve symbol";
    private static final String MESSAGE = "bad token";
    private static final String UNUSED_FALLBACK = "unused fallback";

    /**
     * Diagnostic shaped like a CSL diagnostic: severity plus description.
     */
    public static class CslLike {

        public int getStartPosition() {
            return OFFSET_START;
        }

        public int getEndPosition() {
            return OFFSET_END;
        }

        public String getSeverity() {
            return SEVERITY;
        }

        public String getDescription() {
            return DESCRIPTION;
        }
    }

    /**
     * Diagnostic shaped like a {@code javax.tools.Diagnostic}: kind plus
     * locale-aware message.
     */
    public static class JdkLike {

        public int getStartPosition() {
            return OFFSET_START;
        }

        public int getEndPosition() {
            return OFFSET_END;
        }

        public String getKind() {
            return SEVERITY;
        }

        public String getMessage(Locale locale) {
            return locale == null ? MESSAGE : MESSAGE + " " + locale;
        }

        public String getMessage() {
            return UNUSED_FALLBACK;
        }
    }

    /**
     * Diagnostic without the locale-aware message: the no-arg variant must be
     * used as a fallback.
     */
    public static class MessageOnly {

        public int getStartPosition() {
            return OFFSET_START;
        }

        public int getEndPosition() {
            return OFFSET_END;
        }

        public String getKind() {
            return SEVERITY;
        }

        public String getMessage() {
            return MESSAGE;
        }
    }

    /**
     * Non-public implementation class, like the compiler's internal diagnostic:
     * its own accessors must not be used for the reflective call.
     */
    private static final class PackagePrivateImplementation extends JdkLike {

    }

    @Test
    void cslStyleDiagnosticReportsOffsetsSeverityAndDescription() throws Exception {
        String formatted = DiagnosticFormat.format(new CslLike());

        assertReports(formatted, SEVERITY, DESCRIPTION);
    }

    @Test
    void jdkStyleDiagnosticPrefersTheLocaleAwareMessage() throws Exception {
        String formatted = DiagnosticFormat.format(new JdkLike());

        assertReports(formatted, SEVERITY, MESSAGE);
        assertFalse(formatted.contains(UNUSED_FALLBACK), formatted);
    }

    @Test
    void noArgMessageIsUsedWhenTheLocaleAwareOneIsMissing() throws Exception {
        String formatted = DiagnosticFormat.format(new MessageOnly());

        assertReports(formatted, SEVERITY, MESSAGE);
    }

    @Test
    void packagePrivateImplementationIsFormattedThroughItsPublicType() throws Exception {
        String formatted = DiagnosticFormat.format(new PackagePrivateImplementation());

        assertReports(formatted, SEVERITY, MESSAGE);
    }

    @Test
    void appendAllIgnoresNullDiagnostics() {
        ValidationSink sink = new ValidationSink();

        DiagnosticFormat.appendAll(diagnosticsWithNulls(2), sink);

        assertTrue(sink.problems().isEmpty());
        assertFalse(sink.capReached());
    }

    @Test
    void appendAllCountsOnlyReadableDiagnostics() {
        ValidationSink sink = new ValidationSink();
        // Well below the cap: every readable diagnostic must be kept as is.
        List<Object> offered = diagnosticsOf(ValidationSink.MAX_PROBLEMS_PER_FILE - 1, true);

        DiagnosticFormat.appendAll(offered, sink);

        assertEquals((int) countReadable(offered), sink.problemCount());
        assertEquals(0, countMarkers(sink));
    }

    @Test
    void appendAllNeverExceedsTheCapAndKeepsASingleMarker() {
        ValidationSink sink = new ValidationSink();
        List<Object> offered = diagnosticsOf(ValidationSink.MAX_PROBLEMS_PER_FILE * 2, false);

        DiagnosticFormat.appendAll(offered, sink);

        assertTrue(sink.capReached());
        assertTrue(sink.problemCount() <= ValidationSink.MAX_PROBLEMS_PER_FILE + 1);
        assertEquals(1, countMarkers(sink));
    }

    /**
     * Asserts that a formatted problem carries the offsets of the diagnostic and
     * both of its reported values, without pinning the exact layout.
     *
     * @param formatted formatted problem description
     * @param severity severity or kind reported by the diagnostic
     * @param message message reported by the diagnostic
     */
    private static void assertReports(String formatted, String severity, String message) {
        assertTrue(formatted.startsWith("offset "), formatted);
        assertTrue(formatted.contains("%d-%d".formatted(OFFSET_START, OFFSET_END)), formatted);
        assertTrue(formatted.contains(severity), formatted);
        assertTrue(formatted.contains(message), formatted);
    }

    /**
     * @param amount amount of diagnostics to offer
     * @param interleaveNulls whether every second entry is {@code null}
     * @return the offered diagnostics
     */
    private static List<Object> diagnosticsOf(int amount, boolean interleaveNulls) {
        List<Object> diagnostics = new ArrayList<>();
        for (int i = 0; i < amount; i++) {
            diagnostics.add(interleaveNulls && i % 2 != 0 ? null : new CslLike());
        }
        return diagnostics;
    }

    /**
     * Builds a list of {@code null} entries; unlike {@code List.of}, a mutable
     * list is used because {@code List.of} rejects null elements.
     *
     * @param amount amount of null diagnostics to offer
     * @return the offered diagnostics
     */
    private static List<Object> diagnosticsWithNulls(int amount) {
        List<Object> diagnostics = new ArrayList<>();
        for (int i = 0; i < amount; i++) {
            diagnostics.add(null);
        }
        return diagnostics;
    }

    /**
     * @param diagnostics offered diagnostics
     * @return amount of non-null entries
     */
    private static long countReadable(List<Object> diagnostics) {
        return diagnostics.stream().filter(Objects::nonNull).count();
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