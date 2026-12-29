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
package com.crodar.localaiagent.service.files;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Input and output modalities reported by a model. Unknown capabilities fail
 * closed for media input.
 *
 * @param inputModalities normalized input modality names
 * @param outputModalities normalized output modality names
 * @param known whether the model response contained capability information
 */
public record MediaCapabilities(
        Set<String> inputModalities, Set<String> outputModalities, boolean known) {

    /**
     * Creates capabilities with input modalities only. This constructor keeps
     * the existing input-only API compatible.
     *
     * @param inputModalities normalized input modality names
     * @param known whether capability information is known
     */
    public MediaCapabilities(Set<String> inputModalities, boolean known) {
        this(inputModalities, Set.of(), known);
    }

    public MediaCapabilities {
        inputModalities = normalize(inputModalities);
        outputModalities = normalize(outputModalities);
    }

    /**
     * @return capabilities with no reliable information
     */
    public static MediaCapabilities unknown() {
        return new MediaCapabilities(Set.of(), Set.of(), false);
    }

    /**
     * @param modality modality name, for example {@code image} or
     *                 {@code document}
     * @return true only when the model explicitly reported the input modality
     */
    public boolean supports(String modality) {
        return supportsInput(modality);
    }

    /**
     * @param modality input modality name
     * @return true only when the model explicitly reported the input modality
     */
    public boolean supportsInput(String modality) {
        return known && modality != null
                && inputModalities.contains(modality.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * @param modality output modality name
     * @return true only when the model explicitly reported the output modality
     */
    public boolean supportsOutput(String modality) {
        return known && modality != null
                && outputModalities.contains(modality.trim().toLowerCase(Locale.ROOT));
    }

    private static Set<String> normalize(Set<String> modalities) {
        Set<String> normalized = new HashSet<>();
        if (modalities != null) {
            for (String modality : modalities) {
                if (modality != null && !modality.isBlank()) {
                    normalized.add(modality.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return Set.copyOf(normalized);
    }
}
