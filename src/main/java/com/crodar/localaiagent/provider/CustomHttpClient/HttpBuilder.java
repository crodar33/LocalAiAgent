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
package com.crodar.localaiagent.provider.CustomHttpClient;

import dev.langchain4j.http.client.HttpClient;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.jdk.JdkHttpClient;
import java.time.Duration;
import java.util.function.Consumer;

/**
 *
 * @author Danil
 */
public class HttpBuilder implements HttpClientBuilder {

    private final Consumer<String> onTimingsJson;
    private Duration connectTimeout;
    private Duration readTimeout;

    public HttpBuilder(Consumer<String> onTimingsJson) {
        this.onTimingsJson = onTimingsJson;
    }

    @Override
    public HttpClient build() {
        JdkHttpClient jdkClient = JdkHttpClient.builder()
                .connectTimeout(connectTimeout)
                .readTimeout(readTimeout)
                .build();

        return new MiddleHttpClient(jdkClient, onTimingsJson);
    }

    @Override
    public Duration connectTimeout() {
        return connectTimeout;
    }

    @Override
    public HttpClientBuilder connectTimeout(Duration timeout) {
        this.connectTimeout = timeout;
        return this;
    }

    @Override
    public Duration readTimeout() {
        return readTimeout;
    }

    @Override
    public HttpClientBuilder readTimeout(Duration timeout) {
        this.readTimeout = timeout;
        return this;
    }
}
