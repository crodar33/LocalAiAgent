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

import java.util.HashMap;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.function.Consumer;

/**
 *
 * @author Danil
 */
public final class ProviderRegistry {

    private static final Map<String, Class<? extends Provider>> REGISTRY = new HashMap<>();

    static {
        ServiceLoader.load(Provider.class).forEach(new Consumer<Provider>() {
            @Override
            public void accept(Provider provider) {
                var key = provider.getClass().getSimpleName();
                REGISTRY.put(key, (Class<Provider>) provider.getClass());
            }
        });
    }

    public static Provider build(String key) {
        Class<? extends Provider> clazz = REGISTRY.get(key);
        if (clazz == null) {
            throw new IllegalArgumentException("Unknown provider: " + key);
        }
        try {
            return clazz.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Cannot instantiate " + clazz.getName(), e);
        }
    }
}
