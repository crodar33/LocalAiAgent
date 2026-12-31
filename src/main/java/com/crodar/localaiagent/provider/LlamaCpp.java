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

import com.crodar.localaiagent.UI.StatusIndicatorBase;
import com.crodar.localaiagent.service.Assistant;
import com.crodar.localaiagent.settings.AIModelLink;
import com.crodar.localaiagent.settings.provider.ProviderOpenAi;
import com.crodar.localaiagent.settings.SettingsProvider;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.service.AiServiceStreamingEvent;
import dev.langchain4j.service.AiServices;
import java.util.Map;
import java.util.concurrent.Flow;
import org.slf4j.LoggerFactory;
import com.crodar.localaiagent.provider.CustomHttpClient.HttpBuilder;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.model.openai.OpenAiChatRequestParameters;
import dev.langchain4j.service.tool.ToolArgumentsErrorHandler;
import dev.langchain4j.service.tool.ToolErrorHandlerResult;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;
import org.openide.util.Exceptions;

/**
 *
 * @author Danil
 */
public class LlamaCpp extends Provider {

    protected String reasoningEffort;
    protected Long reasoningBudgetTokens;
    protected StatusIndecator statusIndecator;
    protected final javax.swing.Timer statusCheck = new javax.swing.Timer(500, e -> updateStatus());

    @Override
    public void init(AIModelLink modelObj) {
        this.modelObj = modelObj;
        // Fresh chat memory: the granted-resource notice must be re-inserted
        // for this provider even if another provider already announced it.
        resetResourceNoticeState();
        JSONParser parser = new JSONParser();
        HttpBuilder middleHttpClientBuilder = new HttpBuilder(json -> {
            try {
                JSONObject jsonObject = (JSONObject) parser.parse(json);
                JSONObject timings = (JSONObject) jsonObject.get("timings");
                long cache_n = (Long) timings.get("cache_n");
                long prompt_n = (Long) timings.get("prompt_n");
                long predicted_n = (Long) timings.get("predicted_n");
                double predicted_per_second = (Double) timings.get("predicted_per_second");
                responseTokens = cache_n + prompt_n + predicted_n;
                tokensPerSecond = predicted_per_second;
            } catch (ParseException ex) {
                Exceptions.printStackTrace(ex);
            }
        });
        chatObject = OpenAiStreamingChatModel.builder()
                .apiKey((String) modelObj.getProvider().get(ProviderOpenAi.PARAMETER_API_KEY))
                .baseUrl((String) modelObj.getProvider().get(ProviderOpenAi.PARAMETER_URL))
                .modelName(modelObj.getModelName())
                //.customParameters(Map.of("timings_per_token", true, "thinking_budget_tokens", 21))
                .logRequests(true)
                .logResponses(true)
                .logger(LoggerFactory.getLogger("LocalAiAgent.Model." + modelObj.getModelName()))
                .returnThinking(true)
                .sendThinking(true)
                .httpClientBuilder(middleHttpClientBuilder)
                .build();
        chatMemory = MessageWindowChatMemory.withMaxMessages(MAX_CHAT_MESSAGE_MEMORY);
        assistant = AiServices.builder(Assistant.class)
                .streamingChatModel(chatObject)
                .chatMemory(chatMemory)
                .systemMessage(SettingsProvider.getSystemMessage())
                .toolProvider(getToolProvider())
                .toolExecutionErrorHandler((error, errorContext) -> ToolErrorHandlerResult.text("Tool execution failed."))
                .toolArgumentsErrorHandler(ToolArgumentsErrorHandler.sendExceptionMessageToLlm())
                .build();
    }

    @Override
    public Long getContextTokenLimit() {
        Object modelsValue = modelObj.getProvider().get(ProviderOpenAi.PARAMETER_MODELS);
        if (!(modelsValue instanceof JSONArray)) {
            return null;
        }
        JSONArray models = (JSONArray) modelsValue;

        return ((List<JSONObject>) (List<?>) models).stream()
                .filter(row -> java.util.Objects.equals(
                        modelObj.getModelName(),
                        (row).get(ProviderOpenAi.PARAMETER_NAME)))
                .findFirst()
                .<Long>map(row -> parseContextTokenLimit(row.get("c_size")))
                .orElse(null);
    }

    private static Long parseContextTokenLimit(Object value) {
        if (value instanceof Number number) {
            long limit = number.longValue();
            if (limit > 0) {
                return limit;
            }
            return null;
        }
        if (value instanceof String string) {
            try {
                long limit = Long.parseLong(string.trim());
                if (limit > 0) {
                    return limit;
                }
                return null;
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    @Override
    public void request(String prompt, UIUpdate callback) {
        startTimer();
        OpenAiChatRequestParameters.Builder params = OpenAiChatRequestParameters.builder();
        if (reasoningEffort != null) {
            params.reasoningEffort(reasoningEffort);
        }

        if (reasoningBudgetTokens == null) {
            params.customParameters(Map.of("timings_per_token", true));
        } else if (reasoningBudgetTokens == 0) {
            params.customParameters(Map.of(
                    "timings_per_token", true,
                    "chat_template_kwargs", Map.of("enable_thinking", false)
            ));
        } else if (reasoningBudgetTokens == -1) {
            params.customParameters(Map.of(
                    "timings_per_token", true,
                    "chat_template_kwargs", Map.of("enable_thinking", true)
            ));
        } else if (reasoningBudgetTokens > 0) {
            params.customParameters(Map.of(
                    "timings_per_token", true,
                    "chat_template_kwargs", Map.of("enable_thinking", true),
                    "thinking_budget_tokens", reasoningBudgetTokens
            ));
        } else {
            params.customParameters(Map.of("timings_per_token", true));
        }
        insertResourceNotice();
        assistant.chatFlow(TextContent.from(prompt), params.build()).subscribe(new Flow.Subscriber<>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                lastSubscription = subscription;
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(AiServiceStreamingEvent item) {
                switch (item) {
                    case AiServiceStreamingEvent.PartialResponseEvent partial -> {
                        synchronized (bufferLock) {
                            responseBuffer.append(partial.partialResponse().text() != null ? partial.partialResponse().text() : "");
                        }
                    }
                    case AiServiceStreamingEvent.PartialThinkingEvent partial -> {
                        synchronized (bufferLock) {
                            thoughtBuffer.append(partial.partialThinking().text());
                        }
                    }
                    case AiServiceStreamingEvent.BeforeToolExecutionEvent partial -> {
                        synchronized (bufferLock) {
                            ToolExecutionRequest request = partial.beforeToolExecution().request();
                            thoughtBuffer.append("\n\r\n\r`");
                            thoughtBuffer.append(request.name());
                            thoughtBuffer.append("` `");
                            var callArguments = request.arguments();
                            if (callArguments.length() > 128) {
                                callArguments = callArguments.substring(0, 128) + "...";
                            }
                            thoughtBuffer.append(callArguments);
                            thoughtBuffer.append("`\n\r\n\r");
                        }
                    }
                    case AiServiceStreamingEvent.AfterToolExecutionEvent after -> {
                        handleMediaToolResult(after);
                    }
                    case AiServiceStreamingEvent.FinalResponseEvent finalMessage -> {
                        synchronized (bufferLock) {
                            responseTokens = finalMessage.chatResponse().tokenUsage().totalTokenCount();
                            String resp = finalMessage.chatResponse().aiMessage().text();
                            resp = resp != null ? resp : "<div class='error'>Model haven't responded by text </div>";
                            responseBuffer.setLength(0);
                            responseBuffer.append(resp);
                        }
                    }
//                    case AiServiceStreamingEvent.RawEvent rawEvent -> {
//                        RawStreamingEvent rawStreamingEvent = rawEvent.rawStreamingEvent();
//                        if (rawStreamingEvent instanceof ServerSentEvent sse) {
//                            System.out.println(sse.data());
//
//                        } else {
//                            System.out.println("Raw: " + item.getClass());
//                        }
//                    }
                    default -> {
                        //System.out.println(item.getClass());
                        //System.out.println(item.toString());
                    }
                }
            }

            @Override

            public void onError(Throwable throwable) {
                throwable.printStackTrace();
                callback.onError(throwable.getMessage() == null ? throwable.toString() : throwable.getMessage());
            }

            @Override
            public void onComplete() {
                callback.onComplete();
            }
        });

        statusCheck.start();
    }

    /**
     * @return the reasoningEffort
     */
    public String getReasoningEffort() {
        return reasoningEffort;
    }

    /**
     * @param reasoningEffort the reasoningEffort to set
     */
    public void setReasoningEffort(String reasoningEffort) {
        reasoningBudgetTokens = reasoningEffort == null ? null : Long.valueOf(reasoningEffort);
    }

    @Override
    public StatusIndicatorBase getStatusBar() {
        if (statusIndecator == null) {
            statusIndecator = new StatusIndecator();
        }
        updateStatus();
        return statusIndecator;
    }

    private void updateStatus() {
        if (statusIndecator == null) {
            return;
        }
        try {
            URI uri = URI.create(((String) modelObj.getProvider().get(ProviderOpenAi.PARAMETER_URL)).trim().replaceAll("/+$", ""));

            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(uri.toURL() + "/v1/models"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Accept-Encoding", "gzip")
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                return;
            }
            JSONObject root = (JSONObject) new JSONParser().parse(response.body());
            JSONArray data = (JSONArray) root.get("data");
            if (data == null) {
                return;
            }
            for (Object item : data) {
                JSONObject model = (JSONObject) item;
                if (modelObj.getModelName().equals(model.getOrDefault("id", ""))) {
                    JSONObject status = (JSONObject) model.get("status");
                    switch ((String) status.getOrDefault("value", "")) {
                        case "loaded" -> {
                            statusIndecator.setStatus(StatusIndecator.Status.ONLINE);
                            statusCheck.stop();
                        }
                        case "unloaded" -> {
                            statusIndecator.setStatus(StatusIndecator.Status.OFFLINE);
                            statusCheck.stop();
                        }
                        default ->
                            statusIndecator.setStatus(StatusIndecator.Status.LOADING);
                    }
                }
            }

        } catch (InterruptedException | ParseException | IOException ex) {
            Exceptions.printStackTrace(ex);
        }
    }

    @Override
    public ThinkLevelDisplay[] getThinkLevelList() {
        return new ThinkLevelDisplay[]{
            new ThinkLevelDisplay(null, "Default"),
            new ThinkLevelDisplay("0", "Off (0 tokens)"),
            new ThinkLevelDisplay("512", "Low (512 tokens)"),
            new ThinkLevelDisplay("2048", "Medium (2 048 tokens)"),
            new ThinkLevelDisplay("8192", "Hight (8 192 tokes)"),
            new ThinkLevelDisplay("-1", "Max (unlimited)")
        };
    }
}
