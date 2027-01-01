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

import java.util.List;
import org.junit.jupiter.api.Test;

class ScanOutcomeTest {

    @Test
    void formatsEverySummaryValue() {
        ScanOutcome outcome = new ScanOutcome(
                3, 1, 1, 1, List.of("Example.java -> 1 problem(s)"));

        assertEquals("Checked 3 source file(s), 1 invalid, 1 not validated (no parser ran),"
                + " 1 without diagnostics:\nExample.java -> 1 problem(s)", outcome.describe());
    }
}
