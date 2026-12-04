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

import com.crodar.localaiagent.service.Assistant;
import com.crodar.localaiagent.service.toolchain.OperationalToolchain;
import com.crodar.localaiagent.service.toolchain.ReadToolchain;
import com.crodar.localaiagent.service.toolchain.WriteUpdateToolchain;
import com.crodar.localaiagent.settings.AIModelLinck;
import com.crodar.localaiagent.settings.ProviderOpenAi;
import com.crodar.localaiagent.settings.SettingsProvider;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.http.client.sse.ServerSentEvent;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.response.RawStreamingEvent;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.service.AiServiceStreamingEvent;
import dev.langchain4j.service.AiServices;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Flow;
import org.slf4j.LoggerFactory;
import dev.langchain4j.http.client.HttpClient;
import dev.langchain4j.http.client.jdk.JdkHttpClient;
import com.crodar.localaiagent.provider.CustomHttpClient.HttpBuilder;
import org.json.simple.JSONAware;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;
import org.openide.util.Exceptions;

/**
 *
 * @author Danil
 */
public class OpenAi extends Provider {

    @Override
    public void init(AIModelLinck modelObj) {

        JSONParser parser = new JSONParser();
        HttpBuilder middleHttpClientBuilder = new HttpBuilder(json -> {
            try {
                System.out.println("TIMINGS: " + json);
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
                .customParameters(Map.of("timings_per_token", true))
                .logRequests(true)
                .logResponses(true)
                .logger(LoggerFactory.getLogger("LocalAiAgent.Model." + modelObj.getModelName()))
                .returnThinking(true)
                .sendThinking(true)
                .httpClientBuilder(middleHttpClientBuilder)
                .build();
        chatMemory = MessageWindowChatMemory.withMaxMessages(MAX_CHAT_MESSAGE_MEMORY);
        toolsList = List.of(new ReadToolchain(), new WriteUpdateToolchain(), new OperationalToolchain());
        assistant = AiServices.builder(Assistant.class)
                .streamingChatModel(getChatObject())
                .chatMemory(getChatMemory())
                .systemMessage(SettingsProvider.getSystemMessage())
                .tools(getToolsList().toArray())
                .build();
    }

    @Override
    public void request(String prompt, UIUpdate callback) {
        startTimer();
        assistant.chatFlow(prompt).subscribe(new Flow.Subscriber<>() {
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
                    case AiServiceStreamingEvent.FinalResponseEvent finalMEssage -> {
                        synchronized (bufferLock) {
                            responseTokens = finalMEssage.chatResponse().tokenUsage().totalTokenCount();
                            String resp = finalMEssage.chatResponse().aiMessage().text();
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
                System.err.println(throwable.getMessage());
                callback.setErrorMessage(throwable.getMessage());
                callback.senUIUnLock();
            }

            @Override
            public void onComplete() {
                callback.senUIUnLock();
            }
        });
    }

}
