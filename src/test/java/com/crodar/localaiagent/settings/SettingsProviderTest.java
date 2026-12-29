/*
 * Copyright 2026 Danil.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the specific
 * language governing permissions and limitations under the License.
 */
package com.crodar.localaiagent.settings;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsProviderTest {

    @Test
    void acceptsOnlyPositiveCssAbsoluteFontSizes() {
        assertTrue(SettingsProvider.isValidBaseFontSize("14px"));
        assertTrue(SettingsProvider.isValidBaseFontSize("14pt"));
        assertTrue(SettingsProvider.isValidBaseFontSize("0.5px"));
        assertTrue(SettingsProvider.isValidBaseFontSize("14.5pt"));

        assertFalse(SettingsProvider.isValidBaseFontSize("14em"));
        assertFalse(SettingsProvider.isValidBaseFontSize("14%"));
        assertFalse(SettingsProvider.isValidBaseFontSize("14"));
        assertFalse(SettingsProvider.isValidBaseFontSize("14 px"));
        assertFalse(SettingsProvider.isValidBaseFontSize("-1px"));
        assertFalse(SettingsProvider.isValidBaseFontSize("0px"));
        assertFalse(SettingsProvider.isValidBaseFontSize("NaNpx"));
        assertFalse(SettingsProvider.isValidBaseFontSize(null));
    }

    @Test
    void rejectsInvalidValuesBeforeWritingPreferences() {
        assertEquals("14px", SettingsProvider.DEFAULT_BASE_FONT_SIZE);
        assertThrows(IllegalArgumentException.class,
                () -> SettingsProvider.saveBaseFontSize("14em"));
    }

    @Test
    void soundSettingsRoundTrip() {
        boolean oldEnabled = SettingsProvider.isSoundNotificationEnabled();
        String oldVariant = SettingsProvider.getSoundVariant();
        String oldPath = SettingsProvider.getCustomSoundPath();
        try {
            SettingsProvider.saveSoundNotificationEnabled(true);
            SettingsProvider.saveSoundVariant("Sound3");
            SettingsProvider.saveCustomSoundPath("~/notification.wav");
            assertTrue(SettingsProvider.isSoundNotificationEnabled());
            assertEquals("Sound3", SettingsProvider.getSoundVariant());
            assertEquals("~/notification.wav", SettingsProvider.getCustomSoundPath());
            SettingsProvider.saveCustomSoundPath(null);
            assertEquals("", SettingsProvider.getCustomSoundPath());
        } finally {
            SettingsProvider.saveSoundNotificationEnabled(oldEnabled);
            SettingsProvider.saveSoundVariant(oldVariant);
            SettingsProvider.saveCustomSoundPath(oldPath);
        }
    }

    @Test
    void soundSettingsHaveSafeDefaultsAndValidatePresets() {
        assertFalse(SettingsProvider.DEFAULT_SOUND_NOTIFICATION_ENABLED);
        assertEquals("Sound1", SettingsProvider.DEFAULT_SOUND_VARIANT);
        assertThrows(IllegalArgumentException.class,
                () -> SettingsProvider.saveSoundVariant("Unknown"));
    }

}
