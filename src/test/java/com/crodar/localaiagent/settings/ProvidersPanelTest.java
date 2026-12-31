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
package com.crodar.localaiagent.settings;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class ProvidersPanelTest {

    @Test
    void reloadWithEmptySettingsDoesNotFailOnClearedSelection() {
        JSONObject row = new JSONObject();
        row.put("uuid", "uuid");
        row.put("type", "OpenAi");
        row.put("name", "test");
        row.put("models", new JSONArray());
        JSONArray settings = new JSONArray();
        settings.add(row);

        try (MockedStatic<SettingsProvider> settingsMock = Mockito.mockStatic(SettingsProvider.class)) {
            settingsMock.when(SettingsProvider::getProvidersSettings)
                    .thenReturn(settings, new JSONArray());
            ProvidersPanel panel = new ProvidersPanel(new ProvidersOptionsPanelController());

            assertDoesNotThrow(panel::load);
            assertDoesNotThrow(panel::load);
        }
    }
}
