package com.crodar.localaiagent.service;

import com.crodar.localaiagent.UI.AgentControlTopComponent;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.PartialResponse;
import dev.langchain4j.model.chat.response.PartialResponseContext;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;

/**
 *
 * @author Danil
 */
public class StreamingResponseHandler implements StreamingChatResponseHandler {

    private final AgentControlTopComponent uiComponent;

    public StreamingResponseHandler(AgentControlTopComponent uiComponent) {
        this.uiComponent = uiComponent;
    }

    @Override
    public void onPartialResponse(PartialResponse partialResponse, PartialResponseContext context) {
        System.out.println(partialResponse.text());
    }

    @Override
    public void onCompleteResponse(ChatResponse cr) {
        uiComponent.addResponseMessage(cr.aiMessage().text());
        uiComponent.senUIUnLock();
    }

    @Override
    public void onError(Throwable thrwbl) {
        System.err.println(thrwbl.getMessage());
        uiComponent.senUIUnLock();
    }

}
