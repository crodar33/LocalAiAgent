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
package functional;

import base.ForTest;
import com.crodar.localaiagent.UI.AgentControlTopComponent;
import com.crodar.localaiagent.settings.AIModelLinck;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Assertions;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 *
 * @author Danil
 */
public class TestMemory extends ForTest {

    protected static final String AGEN_TEST_NAME = "MrHelperBot";

    /**
     * Extended response listener
     */
    static class TestableComponent extends AgentControlTopComponent {

        public Semaphore responseReady = new Semaphore(0);
        public AtomicReference<String> lastMessage = new AtomicReference<>();
        public AtomicReference<Throwable> lastError = new AtomicReference<>();

        @Override
        public void setResponseMessage(String message) {
            lastMessage.set(message);
            try {
                super.setResponseMessage(message);
            } finally {
                responseReady.release();
            }
        }
    }

    public TestMemory() {
    }

    @Test
    @Tag("manual")
    public void testMemory() throws Exception {
        System.out.println("addResponseMessage");
        String message = "";

        JSONObject provider = new JSONObject();
        provider.put("name", "test");

        JSONArray mockModels = new JSONArray();
        mockModels.add(new AIModelLinck(provider, DEFAULT_TEST_MODEL));

        TestableComponent instance = new TestableComponent();
        /* Step 1 */
        instance.jUserRequest.setText("Hello, I will cal you as " + AGEN_TEST_NAME + ". Answer me that you name is " + AGEN_TEST_NAME);
        instance.jRunButton.doClick();

        boolean arrived = instance.responseReady.tryAcquire(DEFAULT_TIMEOUT, TimeUnit.SECONDS);
        System.out.println("Step1. Full response is: " + instance.lastMessage.get());
        assertNotNull(instance.lastMessage.get());
        assertFalse(instance.lastMessage.get().isEmpty());
        /* Step 2 */
        instance.jUserRequest.setText("What is you name?");
        instance.jRunButton.doClick();
        arrived = instance.responseReady.tryAcquire(DEFAULT_TIMEOUT, TimeUnit.SECONDS);
        System.out.println("Step 2. Full response is: " + instance.lastMessage.get());
        assertNotNull(instance.lastMessage.get());
        Assertions.assertTrue(instance.lastMessage.get().contains(AGEN_TEST_NAME));
        assertFalse(instance.lastMessage.get().isEmpty());

    }
}
