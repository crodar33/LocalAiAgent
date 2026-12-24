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
package com.crodar.localaiagent.service.projects;

import com.crodar.localaiagent.service.resources.Resource;

/**
 * List entry representing an available project in the UI added-resources
 * list. Renders as {@code project: DisplayName}.
 *
 * @param project the registered project
 * @author Danil
 */
public record ProjectResource(RegisteredProject project) implements Resource {

    @Override
    public String display() {
        return "project: " + project.displayName();
    }

    @Override
    public String toString() {
        return display();
    }
}