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
package com.crodar.localaiagent.service.sound;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sound.sampled.UnsupportedAudioFileException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SoundNotificationPlayerTest {

    @Test
    void mapsPresetsToBundledResources() {
        assertEquals("/com/crodar/localaiagent/sounds/sound1.wav",
                SoundNotificationPlayer.presetResource("Sound1"));
        assertEquals("/com/crodar/localaiagent/sounds/sound2.wav",
                SoundNotificationPlayer.presetResource("Sound2"));
        assertEquals("/com/crodar/localaiagent/sounds/sound3.wav",
                SoundNotificationPlayer.presetResource("Sound3"));
        assertNull(SoundNotificationPlayer.presetResource("Unknown"));
        assertNull(SoundNotificationPlayer.presetResource(null));

        for (String preset : new String[]{"Sound1", "Sound2", "Sound3"}) {
            assertTrue(SoundNotificationPlayer.isPreset(preset));
            assertNotNull(SoundNotificationPlayer.class.getResource(
                    SoundNotificationPlayer.presetResource(preset)));
        }
    }

    @Test
    void expandsCurrentUserHomeAndRetainsNativePaths() {
        String home = System.getProperty("user.home");
        assertEquals(Path.of(home), SoundNotificationPlayer.resolvePath("~"));
        assertEquals(Path.of(home, "sounds", "custom.wav"),
                SoundNotificationPlayer.resolvePath("~/sounds/custom.wav"));
        assertEquals(Path.of("relative", "custom.wav"),
                SoundNotificationPlayer.resolvePath("relative/custom.wav"));
    }

    @Test
    void fallsBackToPresetWhenCustomPlaybackFails() {
        AtomicInteger presetPlays = new AtomicInteger();
        SoundNotificationPlayer.runWithFallback(
                () -> {
                    throw new UnsupportedAudioFileException("Unsupported custom format");
                },
                () -> presetPlays.incrementAndGet());
        assertEquals(1, presetPlays.get());
    }

    @Test
    void doesNotFallBackWhenCustomPlaybackSucceeds() {
        AtomicInteger customPlays = new AtomicInteger();
        AtomicInteger presetPlays = new AtomicInteger();
        SoundNotificationPlayer.runWithFallback(
                () -> customPlays.incrementAndGet(),
                () -> presetPlays.incrementAndGet());
        assertEquals(1, customPlays.get());
        assertEquals(0, presetPlays.get());
    }

    @Test
    void rejectsUnknownFallbackPreset() {
        assertThrows(IllegalArgumentException.class,
                () -> SoundNotificationPlayer.playCustomWithFallback("custom.wav", "Unknown"));
    }
}
