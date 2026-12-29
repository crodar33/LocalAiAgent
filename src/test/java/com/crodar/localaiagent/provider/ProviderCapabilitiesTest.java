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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.crodar.localaiagent.settings.AIModelLink;
import com.crodar.localaiagent.settings.provider.ProviderOpenAi;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

class ProviderCapabilitiesTest {

    @Test
    void readsCapabilitiesFromSavedModelSettings() {
        JSONObject model = new JSONObject();
        model.put(ProviderOpenAi.PARAMETER_NAME, "current");
        JSONArray modalities = new JSONArray();
        modalities.add("image");
        model.put("input_modalities", modalities);
        JSONObject provider = new JSONObject();
        JSONArray models = new JSONArray();
        models.add(model);
        provider.put(ProviderOpenAi.PARAMETER_MODELS, models);

        LlamaCpp runtimeProvider = new LlamaCpp();
        runtimeProvider.modelObj = new AIModelLink(provider, "current");

        assertTrue(runtimeProvider.getMediaCapabilities().supports("image"));
    }

    @Test
    void missingSavedCapabilitiesFailClosed() {
        LlamaCpp runtimeProvider = new LlamaCpp();
        runtimeProvider.modelObj = new AIModelLink(new JSONObject(), "current");

        assertFalse(runtimeProvider.getMediaCapabilities().known());
    }
}
