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
package base;

import com.crodar.localaiagent.settings.SettingsProvider;
import static com.crodar.localaiagent.settings.SettingsProvider.SETTING_DEFAULT_MODEL;
import static com.crodar.localaiagent.settings.SettingsProvider.SETTING_KEY_ALL;
import static com.crodar.localaiagent.settings.SettingsProvider.SETTING_LKEY;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.MockedStatic;
import org.openide.util.NbPreferences;

/**
 *
 * @author Danil
 */
public abstract class ForTest {

    protected static MockedStatic<SettingsProvider> mockedSettings;
    protected static final String DEFAULT_SETTINGS = """
        [{"models":[{"quants":0,"price":0,"name":"Ministral-3-14B-Reasoning-2512"},{"quants":0,"price":0,"name":"Qwen3.5-9B"},{"quants":0,"price":0,"name":"gpt-oss-20b"},{"quants":0,"price":0,"name":"nomic-embed-text-v1.5"}],"api_key":"","name":"test","type":"Llama.cpp","uuid":"6ae67824-b930-4b7e-b721-735a33a5d115","url":"http:\\/\\/127.0.0.1:8033\\/"},{"models":[],"api_key":"","name":"","type":"OpenAi","uuid":"b7ad0eb5-3e14-46b6-8fb3-5f74053d280b","url":""},{"models":[],"api_key":"","name":"","type":"DeepSeek","uuid":"0c352224-8abe-4131-b714-f910b3eacc65","url":""}]
        """;
    protected static final String DEFAULT_SETTING_MODEL = "test Qwen3.5-9B";
    protected static final String DEFAULT_SETTING_PROMT = "Your are useful agent";
    protected static final String DEFAULT_TEST_MODEL = "Qwen3.5-9B";
    protected static final int DEFAULT_TIMEOUT= 30;

    @BeforeEach
    public void setUp() {
        NbPreferences.forModule(SettingsProvider.class).put(SETTING_KEY_ALL, DEFAULT_SETTINGS);
        NbPreferences.forModule(SettingsProvider.class).put(SETTING_DEFAULT_MODEL, DEFAULT_SETTING_MODEL);
        NbPreferences.forModule(SettingsProvider.class).put(SETTING_LKEY, DEFAULT_SETTING_PROMT);
    }

    @AfterEach
    public void tearDown() {
    }
}
