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

import com.crodar.localaiagent.service.files.MediaCapabilities;
import com.crodar.localaiagent.settings.AIModelLink;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

/**
 * Discovers and reads model input and output modalities in the settings layer.
 * Network discovery is performed only when models are imported.
 */
public final class ModelCapabilityService {

    public static final String INPUT_MODALITIES = "input_modalities";
    public static final String OUTPUT_MODALITIES = "output_modalities";
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private final HttpClient httpClient;

    public ModelCapabilityService() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .build();
    }

    /**
     * Loads the raw model entries from an OpenAI-compatible {@code /v1/models}
     * endpoint.
     *
     * @param baseUrl provider base URL
     * @param apiKey optional API key
     * @return raw model entries
     * @throws IOException if the endpoint or response is invalid
     * @throws InterruptedException if the request is interrupted
     */
    public JSONArray loadModels(String baseUrl, String apiKey) throws IOException, InterruptedException {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IOException("Provider URL is empty.");
        }
        try {
            String normalizedBase = baseUrl.trim().replaceAll("/+$", "");
            String endpoint = normalizedBase.endsWith("/v1")
                    ? normalizedBase + "/models" : normalizedBase + "/v1/models";
            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(TIMEOUT)
                    .header("Accept", "application/json")
                    .GET();
            if (apiKey != null && !apiKey.isBlank()) {
                requestBuilder.header("Authorization", "Bearer " + apiKey.trim());
            }
            HttpResponse<String> response = httpClient.send(
                    requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IOException("Model endpoint returned HTTP " + response.statusCode());
            }
            Object parsed = new JSONParser().parse(response.body());
            if (!(parsed instanceof JSONObject root)
                    || !(root.get("data") instanceof JSONArray data)) {
                throw new IOException("Model endpoint returned an invalid response.");
            }
            return data;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ex;
        } catch (IOException ex) {
            throw ex;
        } catch (ParseException | RuntimeException ex) {
            throw new IOException("Model endpoint returned an invalid response.", ex);
        }
    }

    /**
     * Extracts input and output capabilities from a raw model entry.
     *
     * @param model raw model entry
     * @return discovered capabilities, or unknown capabilities
     */
    public static MediaCapabilities capabilities(JSONObject model) {
        if (model == null || !(model.get("architecture") instanceof JSONObject architecture)) {
            return MediaCapabilities.unknown();
        }
        Object inputValue = architecture.get(INPUT_MODALITIES);
        Object outputValue = architecture.get(OUTPUT_MODALITIES);
        if (!(inputValue instanceof Iterable<?>) && !(outputValue instanceof Iterable<?>)) {
            return MediaCapabilities.unknown();
        }
        return new MediaCapabilities(normalize(inputValue), normalize(outputValue), true);
    }

    /**
     * Reads input and output capabilities from a saved model row.
     *
     * @param modelRow saved model row
     * @return saved capabilities, or unknown capabilities when both fields are absent
     */
    public static MediaCapabilities fromSettings(JSONObject modelRow) {
        if (modelRow == null) {
            return MediaCapabilities.unknown();
        }
        Object inputValue = modelRow.get(INPUT_MODALITIES);
        Object outputValue = modelRow.get(OUTPUT_MODALITIES);
        if (!(inputValue instanceof Iterable<?>) && !(outputValue instanceof Iterable<?>)) {
            return MediaCapabilities.unknown();
        }
        return new MediaCapabilities(normalize(inputValue), normalize(outputValue), true);
    }

    /**
     * Finds the selected model in saved provider settings and reads its
     * capabilities.
     *
     * @param modelObj selected model configuration
     * @return saved capabilities, or unknown capabilities
     */
    public static MediaCapabilities fromSettings(AIModelLink modelObj) {
        if (modelObj == null || modelObj.getProvider() == null
                || !(modelObj.getProvider().get(ProviderOpenAi.PARAMETER_MODELS) instanceof JSONArray models)) {
            return MediaCapabilities.unknown();
        }
        for (Object item : models) {
            if (item instanceof JSONObject modelRow && Objects.equals(
                    modelObj.getModelName(), modelRow.get(ProviderOpenAi.PARAMETER_NAME))) {
                return fromSettings(modelRow);
            }
        }
        return MediaCapabilities.unknown();
    }

    /**
     * Converts input capabilities to the JSON representation stored in settings.
     *
     * @param capabilities capabilities to serialize
     * @return sorted input modality names
     */
    public static JSONArray toJson(MediaCapabilities capabilities) {
        return modalitiesToJson(capabilities != null && capabilities.known()
                ? capabilities.inputModalities() : Set.of());
    }

    /**
     * Converts output capabilities to the JSON representation stored in settings.
     *
     * @param capabilities capabilities to serialize
     * @return sorted output modality names
     */
    public static JSONArray outputToJson(MediaCapabilities capabilities) {
        return modalitiesToJson(capabilities != null && capabilities.known()
                ? capabilities.outputModalities() : Set.of());
    }

    private static JSONArray modalitiesToJson(Set<String> modalities) {
        JSONArray result = new JSONArray();
        modalities.stream().sorted().forEach(result::add);
        return result;
    }

    /**
     * Parses a model response for a specific model name or alias.
     *
     * @param body response body
     * @param modelName model name or alias
     * @return discovered or unknown capabilities
     */
    static MediaCapabilities parseResponse(String body, String modelName) {
        try {
            Object parsed = new JSONParser().parse(body);
            if (!(parsed instanceof JSONObject root)
                    || !(root.get("data") instanceof JSONArray data)) {
                return MediaCapabilities.unknown();
            }
            for (Object item : data) {
                if (item instanceof JSONObject model && matches(model, modelName)) {
                    return capabilities(model);
                }
            }
            return MediaCapabilities.unknown();
        } catch (ParseException | RuntimeException ex) {
            return MediaCapabilities.unknown();
        }
    }

    private static Set<String> normalize(Object value) {
        Set<String> normalized = new HashSet<>();
        if (value instanceof Iterable<?> values) {
            for (Object item : values) {
                if (item == null) {
                    continue;
                }
                String modality = item.toString().trim();
                if (!modality.isEmpty()) {
                    normalized.add(modality.toLowerCase(Locale.ROOT));
                }
            }
        }
        return normalized;
    }

    private static boolean matches(JSONObject model, String modelName) {
        if (modelName == null) {
            return false;
        }
        if (modelName.equals(model.get("id"))) {
            return true;
        }
        if (model.get("aliases") instanceof Iterable<?> aliases) {
            for (Object alias : aliases) {
                if (modelName.equals(alias)) {
                    return true;
                }
            }
        }
        return false;
    }
}
