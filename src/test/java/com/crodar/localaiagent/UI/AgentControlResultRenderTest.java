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
package com.crodar.localaiagent.UI;

import com.crodar.localaiagent.service.HtmlRender;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentControlResultRenderTest {

    @Test
    void formatsTokensWithBinaryUnitsAndGrouping() {
        assertEquals("0", AgentControlResultRender.formatResponseTokens(0));
        assertEquals("1 023", AgentControlResultRender.formatResponseTokens(1023));
        assertEquals("1k", AgentControlResultRender.formatResponseTokens(1024));
        assertEquals("1 023k", AgentControlResultRender.formatResponseTokens(1023L * 1024));
        assertEquals("1M", AgentControlResultRender.formatResponseTokens(1024L * 1024));
        assertEquals("52 333M", AgentControlResultRender.formatResponseTokens(52_333L * 1024 * 1024));
    }

    @Test
    void formatsOptionalContextLimit() {
        assertEquals("", AgentControlResultRender.formatContextLimit(null));
        assertEquals("", AgentControlResultRender.formatContextLimit(0L));
        assertEquals("/256k", AgentControlResultRender.formatContextLimit(262144L));
        assertEquals("/1k", AgentControlResultRender.formatContextLimit(1024L));
    }

    @Test
    void formatsDurationsWithoutZeroValuedHourOrMinuteParts() {
        assertEquals("0s", AgentControlResultRender.formatResponseTime(0));
        assertEquals("5s", AgentControlResultRender.formatResponseTime(5));
        assertEquals("1m 0s", AgentControlResultRender.formatResponseTime(60));
        assertEquals("1m 5s", AgentControlResultRender.formatResponseTime(65));
        assertEquals("1h 0s", AgentControlResultRender.formatResponseTime(3600));
        assertEquals("1h 1m 0s", AgentControlResultRender.formatResponseTime(3660));
        assertEquals("1h 1s", AgentControlResultRender.formatResponseTime(3601));
        assertEquals("1h 1m 1s", AgentControlResultRender.formatResponseTime(3661));
    }

    @Test
    void rendersMarkdownButEscapesRawHtml() {
        String html = new HtmlRender().toHtmlEscaped("**bold** <script>alert(1)</script>");
        assertTrue(html.contains("<strong>bold</strong>"));
        assertTrue(html.contains("&lt;script&gt;"));
        assertFalse(html.contains("<script>"));
    }
}
