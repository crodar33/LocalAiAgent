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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.swing.table.DefaultTableModel;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

class ProviderSettingsTableTest {

    @Test
    void openAiSettingsRoundTripContainsRawModalities() {
        JSONObject settings = providerSettings("OpenAi");
        ProviderOpenAi panel = new ProviderOpenAi(settings);

        JSONArray models = panel.getModels();
        JSONObject row = (JSONObject) models.get(0);
        DefaultTableModel tableModel = (DefaultTableModel) panel.jModelsList.getModel();

        assertEquals(7, tableModel.getColumnCount());
        assertEquals("Input", tableModel.getColumnName(5));
        assertEquals("Output", tableModel.getColumnName(6));
        assertTrue(row.get("input_modalities") instanceof JSONArray);
        assertTrue(row.get("output_modalities") instanceof JSONArray);
        assertEquals("current", row.get(ProviderOpenAi.PARAMETER_NAME));
        assertFalse(tableModel.isCellEditable(0, 5));
        assertFalse(tableModel.isCellEditable(0, 6));
    }

    @Test
    void llamaSettingsRoundTripContainsRawModalities() {
        JSONObject settings = providerSettings("LlamaCpp");
        ProviderLlamaCpp panel = new ProviderLlamaCpp(settings);
        DefaultTableModel tableModel = (DefaultTableModel) panel.jModelsList.getModel();
        JSONObject row = (JSONObject) panel.getModels().get(0);

        assertEquals(5, tableModel.getColumnCount());
        assertEquals("Input", tableModel.getColumnName(3));
        assertEquals("Output", tableModel.getColumnName(4));
        assertFalse(tableModel.isCellEditable(0, 3));
        assertFalse(tableModel.isCellEditable(0, 4));
        assertTrue(row.get("input_modalities") instanceof JSONArray);
        assertTrue(row.get("output_modalities") instanceof JSONArray);
    }

    private static JSONObject providerSettings(String type) {
        JSONObject model = new JSONObject();
        model.put(ProviderOpenAi.PARAMETER_NAME, "current");
        JSONArray input = new JSONArray();
        input.add("text");
        input.add("image");
        model.put("input_modalities", input);
        JSONArray output = new JSONArray();
        output.add("text");
        output.add("audio");
        model.put("output_modalities", output);
        JSONArray models = new JSONArray();
        models.add(model);
        JSONObject settings = new JSONObject();
        settings.put(ProviderOpenAi.PARAMETER_UUID, "uuid");
        settings.put(ProviderOpenAi.PARAMETER_TYPE, type);
        settings.put(ProviderOpenAi.PARAMETER_MODELS, models);
        return settings;
    }
}
