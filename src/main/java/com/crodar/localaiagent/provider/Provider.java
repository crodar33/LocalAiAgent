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

import com.crodar.localaiagent.UI.StatusIndecatorBase;
import com.crodar.localaiagent.service.Assistant;
import com.crodar.localaiagent.service.toolchain.AbstractToolchain;
import com.crodar.localaiagent.settings.AIModelLinck;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import java.util.List;
import java.util.concurrent.Flow;

/**
 *
 * @author Danil
 */
public abstract class Provider {

    /**
     * @return the thoughtBuffer
     */
    public StringBuilder getThoughtBuffer() {
        return thoughtBuffer;
    }

    /**
     * @return the responseBuffer
     */
    public StringBuilder getResponseBuffer() {
        return responseBuffer;
    }

    /**
     * @return the responseTime
     */
    public long getResponseTime() {
        return responseTime;
    }

    /**
     * @return the responseTokens
     */
    public long getResponseTokens() {
        return responseTokens;
    }

    /**
     * @return the tokensPerSecond
     */
    public double getTokensPerSecond() {
        return tokensPerSecond;
    }

    static final int MAX_CHAT_MESSAGE_MEMORY = 1024;
    protected OpenAiStreamingChatModel chatObject;
    protected MessageWindowChatMemory chatMemory;
    protected LocalToolProvideer toolProvider;
    protected Assistant assistant;
    protected final StringBuilder thoughtBuffer = new StringBuilder();
    protected final StringBuilder responseBuffer = new StringBuilder();
    protected final Object bufferLock = new Object();
    protected Flow.Subscription lastSubscription;
    protected long responseTime = 0;
    protected long responseTokens = 0;
    protected double tokensPerSecond = 0;

    abstract public void init(AIModelLinck modelObj);

    public interface UIUpdate {

        void senUIUnLock();

        void setErrorMessage(String message);
    }

    abstract public void request(String prompt, String reasoning, UIUpdate callback);

    /**
     * @return the chatObject
     */
    public OpenAiStreamingChatModel getChatObject() {
        return chatObject;
    }

    /**
     * @return the chatMemory
     */
    public MessageWindowChatMemory getChatMemory() {
        return chatMemory;
    }

    /**
     * @return the toolProvider
     */
    public LocalToolProvideer getToolProvider() {
        if (toolProvider == null) {
            toolProvider = new LocalToolProvideer();
        }
        return toolProvider;
    }

    /**
     * @return the assistant
     */
    public Assistant getAssistant() {
        return assistant;
    }

    public void resetBuffers() {
        synchronized (bufferLock) {
            thoughtBuffer.setLength(0);
            responseBuffer.setLength(0);
        }
    }

    public record AiResults(String thought, String response) {

    }

    public AiResults getResults() {
        synchronized (bufferLock) {
            return new AiResults(thoughtBuffer.toString(), responseBuffer.toString());
        }
    }

    public void stopCommunication() {
        if (lastSubscription != null) {
            lastSubscription.cancel();
        }
        lastSubscription = null;
    }

    public void startTimer() {
        responseTime = System.currentTimeMillis();
    }

    public abstract StatusIndecatorBase getStatusBar();

    public record ThinkLevelDisplay(String value, String display) {

        @Override
        public String toString() {
            return display;
        }
    }

    public abstract ThinkLevelDisplay[] getThinkLevelList();
    public abstract void setReasoningEffort(String level);
}
