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
package com.crodar.localaiagent.service.toolchain;

import com.crodar.localaiagent.service.projects.RegisteredProject;
import com.crodar.localaiagent.service.resources.GrantedResource;
import com.crodar.localaiagent.service.resources.ResourceRegistry;
import dev.langchain4j.agent.tool.Tool;
import java.util.List;

/**
 * Tools about the agent access state itself: the list of projects available
 * to the agent and the list of resources granted by the user.
 *
 * @author Danil
 */
public class ProjectToolchain extends AbstractToolchain {

    @Tool("List projects available to the agent: safe name (use it as the path prefix {projectName}/...) and display name. The main project (first added) is marked; unprefixed paths resolve inside it")
    public String listProjects() {
        List<RegisteredProject> projects = projectRegistry == null
                ? List.of()
                : projectRegistry.projects();
        if (projects.isEmpty()) {
            return "No projects are available. The user must add a project to the agent";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < projects.size(); i++) {
            RegisteredProject project = projects.get(i);
            sb.append("- ").append(project.displayName())
                    .append(" (prefix: ").append(project.safeName()).append(')');
            if (i == 0) {
                sb.append(" [main: unprefixed paths resolve here]");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    @Tool("List resources granted by the user to the agent (files and folders) with their resolvable virtual paths (/tmp...)")
    public String listGrantedResources() {
        if (resourceRegistry == null || resourceRegistry.isEmpty()) {
            return "No resources are granted";
        }
        StringBuilder sb = new StringBuilder();
        for (GrantedResource resource : resourceRegistry.grantedResources()) {
            sb.append("- ").append(resource.file().isFolder() ? "dir: " : "file: ")
                    .append(ResourceRegistry.virtualPathOf(resource))
                    .append('\n');
        }
        return sb.toString();
    }
}
