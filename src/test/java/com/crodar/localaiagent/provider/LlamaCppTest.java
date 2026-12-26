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

import com.crodar.localaiagent.settings.AIModelLink;
import com.crodar.localaiagent.settings.provider.ProviderOpenAi;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LlamaCppTest {

    @Test
    void readsContextLimitForCurrentModel() {
        LlamaCpp provider = new LlamaCpp();
        provider.modelObj = new AIModelLink(providerSettings(
                modelRow("other", 131072L), modelRow("current", 262144L)), "current");

        assertEquals(Long.valueOf(262144L), provider.getContextTokenLimit());
    }

    @Test
    void acceptsNumericStringContextLimit() {
        LlamaCpp provider = new LlamaCpp();
        provider.modelObj = new AIModelLink(providerSettings(
                modelRow("current", " 262144 ")), "current");

        assertEquals(Long.valueOf(262144L), provider.getContextTokenLimit());
    }

    @Test
    void returnsNullWhenContextLimitIsMissingOrInvalid() {
        LlamaCpp provider = new LlamaCpp();
        provider.modelObj = new AIModelLink(providerSettings(
                modelRow("current", null)), "current");
        assertNull(provider.getContextTokenLimit());

        provider.modelObj = new AIModelLink(providerSettings(
                modelRow("current", 0L)), "current");
        assertNull(provider.getContextTokenLimit());

        provider.modelObj = new AIModelLink(providerSettings(
                modelRow("current", "not-a-number")), "current");
        assertNull(provider.getContextTokenLimit());
    }

    private static JSONObject providerSettings(JSONObject... models) {
        JSONObject settings = new JSONObject();
        JSONArray modelArray = new JSONArray();
        for (JSONObject model : models) {
            modelArray.add(model);
        }
        settings.put(ProviderOpenAi.PARAMETER_MODELS, modelArray);
        return settings;
    }

    private static JSONObject modelRow(String name, Object contextSize) {
        JSONObject row = new JSONObject();
        row.put(ProviderOpenAi.PARAMETER_NAME, name);
        row.put("c_size", contextSize);
        return row;
    }
}
