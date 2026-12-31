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
package com.crodar.localaiagent.service.toolchain.ide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class IdeSearchServiceTest {

    @Test
    void abbreviatesMatchTextWithoutChangingSearchInput() {
        assertEquals("", IdeSearchService.abbreviate(null, 10));
        assertEquals("a b", IdeSearchService.abbreviate("a\nb", 10));
        assertEquals("abc...", IdeSearchService.abbreviate("abcdef", 3));
    }

    @Test
    void describesMatchesWithSafePathsAndTruncation() {
        IdeSearchService.SearchOutcome outcome = new IdeSearchService.SearchOutcome(
                2, List.of(new IdeSearchService.Match("src/App.java", 2, 4, "query")), true);

        String description = outcome.describe();
        assertTrue(description.contains("Searched 2 parser-supported file(s)"));
        assertTrue(description.contains("src/App.java:2:4: query"));
        assertTrue(description.contains("Result list truncated."));
    }
}
