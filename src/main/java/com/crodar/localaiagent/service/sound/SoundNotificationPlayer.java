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

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineEvent;
import org.openide.util.Exceptions;

/**
 * Plays bundled preset sounds and custom WAV files without blocking the UI.
 */
public final class SoundNotificationPlayer {

    private static final String RESOURCE_ROOT = "/com/crodar/localaiagent/sounds/";
    private static final Map<String, String> PRESET_RESOURCES = Map.of(
            "Sound1", "sound1.wav",
            "Sound2", "sound2.wav",
            "Sound3", "sound3.wav"
    );
    private static final Set<Clip> ACTIVE_CLIPS = ConcurrentHashMap.newKeySet();
    private static final ExecutorService PLAYBACK_EXECUTOR =
            Executors.newCachedThreadPool(runnable -> {
                Thread thread = new Thread(runnable, "LocalAIAgentSoundPlayer");
                thread.setDaemon(true);
                return thread;
            });

    private SoundNotificationPlayer() {
    }

    /**
     * Returns whether the value identifies one of the bundled presets.
     *
     * @param variant preset value from the settings panel
     * @return {@code true} when the preset is known
     */
    public static boolean isPreset(String variant) {
        return presetResource(variant) != null;
    }

    static String presetResource(String variant) {
        String fileName = variant == null ? null : PRESET_RESOURCES.get(variant);
        return fileName == null ? null : RESOURCE_ROOT + fileName;
    }

    /**
     * Plays a bundled preset asynchronously.
     *
     * @param variant preset value, such as {@code Sound1}
     */
    public static void playPreset(String variant) {
        String resource = requirePresetResource(variant);
        PLAYBACK_EXECUTOR.execute(() -> {
            try {
                playResource(resource);
            } catch (Exception ex) {
                Exceptions.printStackTrace(ex);
            }
        });
    }

    /**
     * Plays only the specified custom WAV file asynchronously. Playback
     * failures are logged and do not trigger a preset fallback.
     *
     * @param path custom file path
     */
    public static void playCustom(String path) {
        String value = requireCustomPath(path);
        PLAYBACK_EXECUTOR.execute(() -> {
            try {
                playFile(value);
            } catch (Exception ex) {
                Exceptions.printStackTrace(ex);
            }
        });
    }

    /**
     * Plays a custom WAV file asynchronously and falls back to the selected
     * preset if custom playback fails. Used for agent completion notifications.
     *
     * @param path custom file path
     * @param fallbackPreset preset to play when custom playback fails
     */
    public static void playCustomWithFallback(String path, String fallbackPreset) {
        String value = requireCustomPath(path);
        String fallbackResource = requirePresetResource(fallbackPreset);
        PLAYBACK_EXECUTOR.execute(() -> runWithFallback(
                () -> playFile(value),
                () -> playResource(fallbackResource)));
    }

    private static String requireCustomPath(String path) {
        String value = path == null ? "" : path.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Custom sound path is empty");
        }
        return value;
    }

    private static String requirePresetResource(String variant) {
        String resource = presetResource(variant);
        if (resource == null) {
            throw new IllegalArgumentException("Unknown sound preset: " + variant);
        }
        return resource;
    }

    static Path resolvePath(String value) {
        String path = value.trim();
        if (path.equals("~")) {
            return Path.of(System.getProperty("user.home"));
        }
        if (path.startsWith("~/") || path.startsWith("~\\")) {
            return Path.of(System.getProperty("user.home"), path.substring(2));
        }
        return Path.of(path);
    }

    @FunctionalInterface
    interface PlaybackAction {
        void run() throws Exception;
    }

    static void runWithFallback(PlaybackAction primary, PlaybackAction fallback) {
        try {
            primary.run();
        } catch (Exception primaryFailure) {
            try {
                fallback.run();
            } catch (Exception fallbackFailure) {
                fallbackFailure.addSuppressed(primaryFailure);
                Exceptions.printStackTrace(fallbackFailure);
            }
        }
    }

    private static void playResource(String resource) throws Exception {
        try (InputStream input = SoundNotificationPlayer.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IOException("Sound resource not found: " + resource);
            }
            try (AudioInputStream audio = AudioSystem.getAudioInputStream(input)) {
                startClip(audio);
            }
        }
    }

    private static void playFile(String value) throws Exception {
        try (AudioInputStream audio = AudioSystem.getAudioInputStream(resolvePath(value).toFile())) {
            startClip(audio);
        }
    }

    private static void startClip(AudioInputStream audio) throws Exception {
        Clip clip = AudioSystem.getClip();
        try {
            clip.open(audio);
            ACTIVE_CLIPS.add(clip);
            clip.addLineListener(event -> {
                if (event.getType() == LineEvent.Type.STOP) {
                    clip.close();
                    ACTIVE_CLIPS.remove(clip);
                }
            });
            clip.start();
        } catch (Exception ex) {
            ACTIVE_CLIPS.remove(clip);
            clip.close();
            throw ex;
        }
    }
}
