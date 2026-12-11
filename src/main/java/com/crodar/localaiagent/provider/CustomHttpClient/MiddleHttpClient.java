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

import dev.langchain4j.http.client.*;
import dev.langchain4j.http.client.sse.DefaultServerSentEventParser;
import dev.langchain4j.http.client.sse.HttpStreamingEvent;
import dev.langchain4j.http.client.sse.ServerSentEvent;
import dev.langchain4j.http.client.sse.ServerSentEventListener;
import dev.langchain4j.http.client.sse.ServerSentEventParser;
import java.util.concurrent.Flow;
import java.util.function.Consumer;

/**
 *
 * @author Danil
 */
public class MiddleHttpClient implements HttpClient {

    private final HttpClient delegate;
    private final Consumer<String> onTimingsJson;

    public MiddleHttpClient(HttpClient delegate, Consumer<String> onTimingsJson) {
        this.delegate = delegate;
        this.onTimingsJson = onTimingsJson;
    }

    @Override
    public SuccessfulHttpResponse execute(HttpRequest request) {
        return delegate.execute(request); // blocking-запросы не трогаем
    }

    @Override
    public void execute(HttpRequest request, ServerSentEventListener listener) {
        HttpRequest patchedRequest = patchRequestBody(request);

        ServerSentEventListener interceptingListener = new ServerSentEventListener() {
            @Override
            public void onEvent(ServerSentEvent event) {
                String data = event.data();
                if (data != null && data.contains("\"timings\"")) {
                    onTimingsJson.accept(data);
                }
                listener.onEvent(event);
            }

            @Override
            public void onOpen(SuccessfulHttpResponse response) {
                listener.onOpen(response);
            }

            @Override
            public void onError(Throwable error) {
                listener.onError(error);
            }

            @Override
            public void onClose() {
                listener.onClose();
            }
        };

        delegate.execute(patchedRequest, interceptingListener);
    }

    @Override
    public void execute(HttpRequest request, ServerSentEventParser parser, ServerSentEventListener listener) {
        execute(request, listener);
    }

    /**
     *
     * @param original
     * @return
     */
    private HttpRequest patchRequestBody(HttpRequest original) {
        return original;
//        String body = original.body();
//        if (body == null || body.contains("timings_per_token")) {
//            return original;
//        }
//        int lastBrace = body.lastIndexOf('}');
//        if (lastBrace < 0) {
//            return original;
//        }
//        String patched = body.substring(0, lastBrace)
//                + ",\"timings_per_token\":true"
//                + body.substring(lastBrace);
//
//        HttpRequest.Builder builder = HttpRequest.builder()
//                .method(original.method())
//                .url(original.url())
//                .body(patched);
//        original.headers().forEach((name, values)
//                -> builder.addHeader(name, values.toArray(new String[0])));
//        return builder.build();
    }

    @Override
    public Flow.Publisher<HttpStreamingEvent> stream(HttpRequest request, ServerSentEventParser parser) {
        Flow.Publisher<HttpStreamingEvent> original = delegate.stream(patchRequestBody(request), parser);
        return subscriber -> original.subscribe(new Flow.Subscriber<HttpStreamingEvent>() {
            private Flow.Subscription subscription;

            @Override
            public void onSubscribe(Flow.Subscription s) {
                this.subscription = s;
                subscriber.onSubscribe(s);
            }

            @Override
            public void onNext(HttpStreamingEvent event) {
                try {
                    if (event instanceof ServerSentEvent sse) {
                        String data = sse.data();
                        if (data != null && data.contains("\"timings\"")) {
                            onTimingsJson.accept(data);
                        }
                    }
                } catch (Throwable err) {
                    err.printStackTrace();
                }
                subscriber.onNext(event);
            }

            @Override
            public void onError(Throwable t) {
                subscriber.onError(t);
            }

            @Override
            public void onComplete() {
                subscriber.onComplete();
            }
        });
    }

    @Override
    public Flow.Publisher<HttpStreamingEvent> stream(HttpRequest request) {
        return stream(request, new DefaultServerSentEventParser());
    }
}
