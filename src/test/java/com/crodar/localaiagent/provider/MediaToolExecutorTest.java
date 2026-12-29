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
package com.crodar.localaiagent.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.crodar.localaiagent.service.toolchain.ReadToolchain;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.service.tool.ToolExecutionResult;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

class MediaToolExecutorTest {

    @Test
    void transfersTypedResultWithoutPuttingMediaBytesInText() {
        ReadToolchain tools = mock(ReadToolchain.class);
        MediaResultRegistry registry = new MediaResultRegistry();
        ToolExecutionResult typedResult = ToolExecutionResult.builder()
                .resultContents(List.of(ImageContent.from(
                        Base64.getEncoder().encodeToString(new byte[]{1, 2, 3}), "image/png")))
                .build();
        when(tools.readImage("safe/image.png")).thenReturn(typedResult);
        ToolExecutionRequest request = mock(ToolExecutionRequest.class);
        when(request.arguments()).thenReturn("{\"path\":\"safe/image.png\"}");
        when(request.id()).thenReturn("request-1");

        String actual = new MediaToolExecutor(tools, "readImage", registry).execute(request, null);

        assertEquals(MediaToolExecutor.MULTIMODAL_MESSAGE_NOTICE, actual);
        assertTrue(registry.remove("request-1") instanceof ImageContent);
        assertNull(registry.remove("request-1"));
    }

    @Test
    void invalidArgumentsBecomeTextError() {
        ReadToolchain tools = mock(ReadToolchain.class);
        ToolExecutionRequest request = mock(ToolExecutionRequest.class);
        when(request.arguments()).thenReturn("{}");

        String result = new MediaToolExecutor(tools, "readImage", new MediaResultRegistry())
                .execute(request, null);

        assertTrue(result.contains("invalid arguments or I/O error"));
    }
}
