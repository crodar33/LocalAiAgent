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
import dev.langchain4j.data.message.UserMessage;
import com.crodar.localaiagent.service.resources.ResourceRegistry;
import com.crodar.localaiagent.service.resources.GrantedResource;
import com.crodar.localaiagent.settings.AIModelLink;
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
    protected LocalToolProvider toolProvider;
    protected ResourceRegistry resourceRegistry;
    protected Assistant assistant;
    protected final StringBuilder thoughtBuffer = new StringBuilder();
    protected final StringBuilder responseBuffer = new StringBuilder();
    protected final Object bufferLock = new Object();
    protected Flow.Subscription lastSubscription;
    protected long responseTime = 0;
    protected long responseTokens = 0;
    protected double tokensPerSecond = 0;

    abstract public void init(AIModelLink modelObj);

    public interface UIUpdate {

        void senUIUnLock();

        void setErrorMessage(String message);
    }

    /**
     * Sends a user prompt to the model. The prompt box text is the only
     * user-visible content; granted resources are announced to the model via
     * a chat-history notice inserted by the provider itself (see
     * {@link #insertResourceNotice()}), never inlined into the prompt.
     *
     * @param prompt    user message text
     * @param callback  UI callbacks
     */
    abstract public void request(String prompt, UIUpdate callback);

    /**
     * Inserts the granted-resource notice into the chat history right before
     * the user message, but only once per registry state: the registry version
     * counter decides whether the notice is pending. The notice survives in
     * chat memory for the whole session (grants are not revoked on send), so
     * the model keeps knowing the granted resources in later turns. The model
     * is told not to respond to the notice itself.
     */
    protected void insertResourceNotice() {
        if (resourceRegistry == null || !resourceRegistry.isNoticePending()) {
            return;
        }
        String notice = composeResourceNotice(resourceRegistry.grantedResources());
        chatMemory.add(UserMessage.from(notice));
        resourceRegistry.markNoticeDelivered();
    }

    /**
     * Builds the notice text: a header telling the model not to respond to
     * the message, then one line per granted resource in the
     * {@code kind path} form, where kind is {@code file} or {@code dir} and
     * path is the granted virtual path.
     */
    protected static String composeResourceNotice(List<GrantedResource> grantedResources) {
        StringBuilder notice = new StringBuilder();
        notice.append("Notice: you do not need to respond to this message. ")
                .append("The user has granted you access to the following file resources:");
        for (GrantedResource resource : grantedResources) {
            notice.append('\n')
                    .append(resource.file().isFolder() ? "dir " : "file ")
                    .append(ResourceRegistry.virtualPathOf(resource));
        }
        return notice.toString();
    }

    /**
     * Resets the notice-delivered state: a freshly initialized provider has a
     * fresh chat memory, so it must receive the notice again even if another
     * provider already announced the grants. Call from provider init.
     */
    protected void resetResourceNoticeState() {
        if (resourceRegistry != null) {
            resourceRegistry.resetNoticeState();
        }
    }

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
    public LocalToolProvider getToolProvider() {
        if (toolProvider == null) {
            toolProvider = new LocalToolProvider(resourceRegistry);
        }
        return toolProvider;
    }

    /**
     * Injects the shared registry of user-granted resources: the registry is
     * owned by the UI top component and outlives providers, so grants survive
     * provider rebuilds. Propagates to an already created tool provider.
     */
    public void setResourceRegistry(ResourceRegistry resourceRegistry) {
        this.resourceRegistry = resourceRegistry;
        if (toolProvider != null) {
            toolProvider.setResourceRegistry(resourceRegistry);
        }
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

    public abstract StatusIndicatorBase getStatusBar();

    public record ThinkLevelDisplay(String value, String display) {

        @Override
        public String toString() {
            return display;
        }
    }

    public abstract ThinkLevelDisplay[] getThinkLevelList();
    public abstract void setReasoningEffort(String level);
}
