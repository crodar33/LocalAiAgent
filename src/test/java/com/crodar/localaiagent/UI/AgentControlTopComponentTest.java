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
package com.crodar.localaiagent.UI;

import base.ForTest;
import com.crodar.localaiagent.settings.AIModelLinck;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Tag;

/**
 *
 * @author Danil
 */
public class AgentControlTopComponentTest extends ForTest {

    /**
     * Extended response listener
     */
    static class TestableComponent extends AgentControlTopComponent {

        final CountDownLatch responseLatch = new CountDownLatch(1);
        final AtomicReference<String> lastMessage = new AtomicReference<>();
        final AtomicReference<Throwable> lastError = new AtomicReference<>();

        @Override
        public void appendResponseToken(String message) {
            lastMessage.set(message);
            try {
                super.appendResponseToken(message);
            } finally {
                responseLatch.countDown();
            }
        }
    }

    public AgentControlTopComponentTest() {
    }

    @Test
    @Tag("manual")
    public void testCommunication() throws Exception {
        System.out.println("addResponseMessage");
        String message = "";

        JSONObject provider = new JSONObject();
        provider.put("name", "test");

        JSONArray mockModels = new JSONArray();
        mockModels.add(new AIModelLinck(provider, DEFAULT_TEST_MODEL));

        TestableComponent instance = new TestableComponent();
        instance.jUserRequest.setText("hello");
        instance.jRunButton.doClick();

        boolean arrived = instance.responseLatch.await(DEFAULT_TIMEOUT, TimeUnit.SECONDS);
        assertNotNull(instance.lastMessage.get());
        assertFalse(instance.lastMessage.get().isEmpty());

    }

}
