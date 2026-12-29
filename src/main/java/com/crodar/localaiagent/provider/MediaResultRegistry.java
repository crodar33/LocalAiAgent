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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Transfers typed media results from a tool executor to the provider's streaming
 * event adapter. Entries are keyed by tool request ID and consumed once.
 */
final class MediaResultRegistry {

    private final Map<String, Object> results = new ConcurrentHashMap<>();

    void put(String requestId, Object content) {
        if (requestId != null && content != null) {
            results.put(requestId, content);
        }
    }

    Object remove(String requestId) {
        return requestId == null ? null : results.remove(requestId);
    }
}
