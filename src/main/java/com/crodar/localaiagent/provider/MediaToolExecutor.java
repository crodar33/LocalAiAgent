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

import com.crodar.localaiagent.service.toolchain.ReadToolchain;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.service.tool.DefaultToolExecutor;
import dev.langchain4j.service.tool.ToolExecutionResult;
import dev.langchain4j.service.tool.ToolExecutor;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

/**
 * Executes media tools through the text-only langchain4j tool executor API.
 * Typed results are transferred to the provider adapter instead of being
 * converted to text. If the adapter cannot deliver them, the executor fails
 * closed with an explicit message and no media bytes.
 */
final class MediaToolExecutor implements ToolExecutor {

    static final String MULTIMODAL_MESSAGE_NOTICE =
            "The media attachment is provided in a separate multimodal message.";
    private static final String UNSUPPORTED_TRANSPORT =
            "Multimodal tool results are not supported by the current langchain4j tool executor. "
            + "No media bytes were sent; use getFileInfo for metadata.";

    private final ReadToolchain readToolchain;
    private final String toolName;
    private final MediaResultRegistry mediaResults;

    MediaToolExecutor(ReadToolchain readToolchain, String toolName, MediaResultRegistry mediaResults) {
        this.readToolchain = readToolchain;
        this.toolName = toolName;
        this.mediaResults = mediaResults;
    }

    @Override
    public String execute(ToolExecutionRequest request, Object context) {
        try {
            String path = extractPath(request.arguments());
            ToolExecutionResult result = switch (toolName) {
                case "readImage" -> readToolchain.readImage(path);
                case "readDocument" -> readToolchain.readDocument(path);
                case "readAudio" -> readToolchain.readAudio(path);
                case "readVideo" -> readToolchain.readVideo(path);
                default -> throw new IllegalArgumentException("Unknown media tool: " + toolName);
            };
            if (result == null) {
                return UNSUPPORTED_TRANSPORT;
            }

            List<?> contents = contentsOf(result);
            if (contents != null && contents.size() == 1 && contents.get(0) != null
                    && request.id() != null && mediaResults != null) {
                mediaResults.put(request.id(), contents.get(0));
                return MULTIMODAL_MESSAGE_NOTICE;
            }

            String text = textOf(result);
            if (text != null) {
                return text;
            }
            return UNSUPPORTED_TRANSPORT;
        } catch (Exception ex) {
            return "Media tool execution failed: invalid arguments or I/O error.";
        }
    }

    @Override
    public CompletableFuture<ToolExecutionResult> executeAsync(
            ToolExecutionRequest request, InvocationContext context) {
        return CompletableFuture.completedFuture(executeWithContext(request, context));
    }

    private static List<?> contentsOf(ToolExecutionResult result) {
        try {
            return result.resultContents();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String textOf(ToolExecutionResult result) {
        try {
            return result.resultText();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String extractPath(String arguments) throws ParseException {
        if (arguments == null || arguments.isBlank()) {
            throw new IllegalArgumentException("Missing tool arguments.");
        }
        Object parsed = new JSONParser().parse(arguments);
        if (!(parsed instanceof JSONObject object)) {
            throw new IllegalArgumentException("Tool arguments must be a JSON object.");
        }
        Object path = object.get("path");
        if (!(path instanceof String value) || value.isBlank()) {
            throw new IllegalArgumentException("Missing path argument.");
        }
        return value;
    }
}
