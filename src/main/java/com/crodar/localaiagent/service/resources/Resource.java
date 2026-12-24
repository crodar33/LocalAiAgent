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
package com.crodar.localaiagent.service.resources;

/**
 * Something the agent can see in the UI added-resources list: an available
 * project or a granted resource (file or folder). Implementations render
 * through {@code toString()}: {@code project: Name}, {@code file: path},
 * {@code dir: path}. The JList default renderer uses {@code toString()}, so
 * the list model can stay a plain {@code List<Resource>}.
 *
 * @author Danil
 */
public interface Resource {

    /**
     * @return the human readable representation shown in the list
     *         (for example {@code project: MyApp}, {@code file: path},
     *         {@code dir: path})
     */
    String display();
}