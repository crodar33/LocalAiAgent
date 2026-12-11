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

import static base.ForTest.DEFAULT_TIMEOUT;
import com.crodar.localaiagent.settings.provider.ProviderOpenAi;
import com.crodar.localaiagent.settings.SettingsProvider;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 *
 * @author Danil
 */
public class ChatObjectTest extends ForTest {

    @Test
    @Tag("manual")
    public void testChatObject() throws Exception {

        var aiModels = SettingsProvider.getFlatModelsList();
        var lastDefaultModel = SettingsProvider.getDefaultModelName();
        OpenAiStreamingChatModel chatObject = null;
        for (var modelObj : aiModels) {
            if (lastDefaultModel.equals(modelObj.toString())) {
                chatObject = OpenAiStreamingChatModel.builder()
                        .apiKey((String) modelObj.getProvider().get(ProviderOpenAi.PARAMETER_API_KEY))
                        .baseUrl((String) modelObj.getProvider().get(ProviderOpenAi.PARAMETER_URL))
                        .modelName(modelObj.getModelName())
                        .returnThinking(true)
                        .logRequests(true)
                        .logResponses(true)
                        .build();
            }
        }

        assertNotNull(chatObject);
        Semaphore responseReady = new Semaphore(0);
        long startTime = System.currentTimeMillis();
        chatObject.chat("hi, tell me what you can do.", new StreamingChatResponseHandler() {
            private long firstResponse;
            private long thinkResponse;

            public void onPartialThinking(String t) {
                System.out.println(System.currentTimeMillis() + " partial: " + t);
                if (thinkResponse == 0) {
                    thinkResponse = System.currentTimeMillis();
                }
            }
            
            public void onPartialResponse(String t) {
                System.out.println(System.currentTimeMillis() + " partial: " + t);
                if (firstResponse == 0) {
                    firstResponse = System.currentTimeMillis();
                }
            }

            public void onCompleteResponse(ChatResponse r) {
                System.out.println("done in " + (System.currentTimeMillis() - startTime) + " ms, "
                        + "first response : " + (firstResponse - startTime) + " ms, "
                        + "first think: " + (thinkResponse - startTime) + " ms, "
                        + " responsed in " + (System.currentTimeMillis() - firstResponse) + " ms.");
                responseReady.release();
            }

            public void onError(Throwable e) {
                e.printStackTrace();
            }
        });

        responseReady.tryAcquire(DEFAULT_TIMEOUT, TimeUnit.SECONDS);
    }
}
