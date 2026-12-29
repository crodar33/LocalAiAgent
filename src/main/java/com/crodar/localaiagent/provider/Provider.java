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
import com.crodar.localaiagent.service.files.MediaCapabilities;
import com.crodar.localaiagent.service.resources.ResourceRegistry;
import com.crodar.localaiagent.service.resources.GrantedResource;
import com.crodar.localaiagent.service.projects.ProjectRegistry;
import com.crodar.localaiagent.service.projects.RegisteredProject;
import com.crodar.localaiagent.settings.AIModelLink;
import com.crodar.localaiagent.settings.provider.ModelCapabilityService;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.PdfFileContent;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.service.AiServiceStreamingEvent;
import java.util.ArrayList;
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
     * Returns the context token limit for the current model, if supported.
     *
     * @return context token limit, or {@code null} when unavailable
     */
    public Long getContextTokenLimit() {
        return null;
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
    protected ProjectRegistry projectRegistry;
    protected Assistant assistant;
    protected AIModelLink modelObj;
    protected final StringBuilder thoughtBuffer = new StringBuilder();
    protected final StringBuilder responseBuffer = new StringBuilder();
    protected final Object bufferLock = new Object();
    protected Flow.Subscription lastSubscription;
    protected long responseTime = 0;
    protected long responseTokens = 0;
    protected double tokensPerSecond = 0;

    abstract public void init(AIModelLink modelObj);

    public interface UIUpdate {

        void sendUIUnLock();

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
     * Returns capabilities saved in the selected model settings. Missing or
     * malformed settings produce unknown capabilities and fail closed for media.
     *
     * @return saved model input capabilities
     */
    public MediaCapabilities getMediaCapabilities() {
        return ModelCapabilityService.fromSettings(modelObj);
    }

    /**
     * Inserts the state-change notice into the chat history right before the
     * user message, but only once per registry state: the version counters of
     * both registries decide whether the notice is pending. The notice states
     * the revoked access (revoked/removed logs) and the new available state
     * (projects list + granted resources). It survives in chat memory for the
     * whole session; old messages are never removed. The model is told not to
     * respond to the notice itself.
     */
    protected void insertResourceNotice() {
        boolean projectsPending = projectRegistry != null && projectRegistry.isNoticePending();
        boolean resourcesPending = resourceRegistry != null && resourceRegistry.isNoticePending();
        if (!projectsPending && !resourcesPending) {
            return;
        }
        String notice = composeStateNotice();
        chatMemory.add(UserMessage.from(notice));
        if (resourceRegistry != null) {
            resourceRegistry.markNoticeDelivered();
        }
        if (projectRegistry != null) {
            projectRegistry.markNoticeDelivered();
        }
    }

    /**
     * Builds the notice text: a header telling the model not to respond to
     * the message, then the revoked access lines, the available projects
     * (safe names and the main flag) and the granted resources.
     */
    protected String composeStateNotice() {
        StringBuilder notice = new StringBuilder();
        notice.append("Notice: you do not need to respond to this message. ")
                .append("The available access state has changed. Revoked access:");
        List<String> revoked = new ArrayList<>();
        if (resourceRegistry != null) {
            revoked.addAll(resourceRegistry.revokedLog());
        }
        if (projectRegistry != null) {
            revoked.addAll(projectRegistry.removedLog());
        }
        if (revoked.isEmpty()) {
            notice.append(" none");
        } else {
            for (String item : revoked) {
                notice.append('\n').append("- ").append(item);
            }
        }
        notice.append('\n').append("Available projects:");
        List<RegisteredProject> projects = projectRegistry == null
                ? List.of() : projectRegistry.projects();
        if (projects.isEmpty()) {
            notice.append(" none");
        } else {
            for (int i = 0; i < projects.size(); i++) {
                RegisteredProject project = projects.get(i);
                notice.append('\n')
                        .append("- project: ").append(project.displayName())
                        .append(" (path prefix: ").append(project.safeName()).append(')');
                if (i == 0) {
                    notice.append(" [main: unprefixed paths resolve here]");
                }
            }
        }
        notice.append('\n').append("Granted resources:");
        List<GrantedResource> granted = resourceRegistry == null
                ? List.of() : resourceRegistry.grantedResources();
        if (granted.isEmpty()) {
            notice.append(" none");
        } else {
            for (GrantedResource resource : granted) {
                notice.append('\n')
                        .append("- ").append(resource.file().isFolder() ? "dir: " : "file: ")
                        .append(ResourceRegistry.virtualPathOf(resource));
            }
        }
        return notice.toString();
    }

    /**
     * Resets the notice-delivered state: a freshly initialized provider has a
     * fresh chat memory, so it must receive the notice again even if another
     * provider already announced it. Call from provider init.
     */
    protected void resetResourceNoticeState() {
        if (resourceRegistry != null) {
            resourceRegistry.resetNoticeState();
        }
        if (projectRegistry != null) {
            projectRegistry.resetNoticeState();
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
            toolProvider = new LocalToolProvider(resourceRegistry, projectRegistry);
        }
        toolProvider.setCapabilitiesSupplier(this::getMediaCapabilities);
        return toolProvider;
    }

    /**
     * Converts a typed media result into a separate multimodal user message
     * before the next model request. The text-only tool result contains only
     * a placeholder, never media bytes.
     */
    protected void handleMediaToolResult(AiServiceStreamingEvent.AfterToolExecutionEvent event) {
        if (event == null || toolProvider == null || chatMemory == null) {
            return;
        }
        String requestId = event.toolExecution().request().id();
        Object content = toolProvider.getMediaResultRegistry().remove(requestId);
        if (content instanceof ImageContent image) {
            chatMemory.add(UserMessage.from(image));
        } else if (content instanceof PdfFileContent pdf) {
            chatMemory.add(UserMessage.from(pdf));
        }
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
     * Injects the shared registry of available projects: the registry is
     * owned by the UI top component and outlives providers, so the project
     * list survives provider rebuilds. Propagates to an already created tool
     * provider.
     */
    public void setProjectRegistry(ProjectRegistry projectRegistry) {
        this.projectRegistry = projectRegistry;
        if (toolProvider != null) {
            toolProvider.setProjectRegistry(projectRegistry);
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
