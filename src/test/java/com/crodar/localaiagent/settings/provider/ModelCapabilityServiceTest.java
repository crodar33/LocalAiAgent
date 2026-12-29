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
package com.crodar.localaiagent.settings.provider;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.crodar.localaiagent.service.files.MediaCapabilities;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

class ModelCapabilityServiceTest {

    @Test
    void readsInputAndOutputModalitiesForCurrentModel() {
        String body = """
                {"data":[{"id":"current","aliases":["alias"],"architecture":{"input_modalities":["text","image","video"],"output_modalities":["text","audio"]}}]}
                """;

        MediaCapabilities capabilities = ModelCapabilityService.parseResponse(body, "current");

        assertTrue(capabilities.known());
        assertTrue(capabilities.supportsInput("text"));
        assertTrue(capabilities.supportsInput("image"));
        assertTrue(capabilities.supportsInput("video"));
        assertFalse(capabilities.supportsInput("audio"));
        assertTrue(capabilities.supportsOutput("audio"));
        assertFalse(capabilities.supportsOutput("image"));
    }

    @Test
    void matchesAliasesAndFailsClosedForMissingInformation() {
        String body = """
                {"data":[{"id":"current","aliases":["alias"],"architecture":{"input_modalities":["image"]}}]}
                """;

        assertTrue(ModelCapabilityService.parseResponse(body, "alias").supports("image"));
        assertFalse(ModelCapabilityService.parseResponse(body, "other").known());
        assertFalse(ModelCapabilityService.parseResponse("not json", "current").known());
        assertFalse(ModelCapabilityService.parseResponse("{\"data\":[]}", "current").known());
    }

    @Test
    void readsAndSerializesSavedCapabilities() {
        JSONObject row = new JSONObject();
        JSONArray input = new JSONArray();
        input.add("video");
        input.add("text");
        row.put(ModelCapabilityService.INPUT_MODALITIES, input);
        JSONArray output = new JSONArray();
        output.add("audio");
        output.add("document");
        row.put(ModelCapabilityService.OUTPUT_MODALITIES, output);

        MediaCapabilities capabilities = ModelCapabilityService.fromSettings(row);

        assertTrue(capabilities.known());
        assertTrue(capabilities.supportsInput("text"));
        assertTrue(capabilities.supportsInput("video"));
        assertTrue(capabilities.supportsOutput("audio"));
        assertTrue(capabilities.supportsOutput("document"));
        assertTrue(ModelCapabilityService.toJson(capabilities).toJSONString().contains("text"));
        assertTrue(ModelCapabilityService.outputToJson(capabilities).toJSONString().contains("audio"));
    }

    @Test
    void missingSavedCapabilitiesFailClosed() {
        assertFalse(ModelCapabilityService.fromSettings(new JSONObject()).known());
        assertFalse(ModelCapabilityService.capabilities(new JSONObject()).known());
    }
}
