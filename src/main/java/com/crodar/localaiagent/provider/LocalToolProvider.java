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

import com.crodar.localaiagent.service.resources.ResourceRegistry;
import com.crodar.localaiagent.service.toolchain.AbstractToolchain;
import com.crodar.localaiagent.service.toolchain.OperationalToolchain;
import com.crodar.localaiagent.service.toolchain.ReadToolchain;
import com.crodar.localaiagent.service.toolchain.IdeToolchain;
import com.crodar.localaiagent.service.toolchain.WriteUpdateToolchain;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.agent.tool.ToolSpecifications;
import dev.langchain4j.service.tool.DefaultToolExecutor;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.netbeans.api.project.Project;

/**
 * Provides the agent toolchain tools (read/write/operate/validate) to
 * langchain4j. The {@link ResourceRegistry} of user-granted virtual resources
 * shared by all toolchains is injected from outside (owned by the UI top
 * component): grants survive provider rebuilds. When no registry is injected,
 * a private fallback registry is created.
 *
 * @author Danil
 */
public class LocalToolProvider implements ToolProvider {

    protected boolean toolsEnabled = false;
    private final List<AbstractToolchain> toolList;
    private ResourceRegistry resourceRegistry;

    public LocalToolProvider() {
        this(null);
    }

    /**
     * @param resourceRegistry shared registry of user-granted resources;
     *                         a private registry is created when null
     */
    public LocalToolProvider(ResourceRegistry resourceRegistry) {
        this.resourceRegistry = resourceRegistry != null ? resourceRegistry : new ResourceRegistry();
        toolList = List.of(new ReadToolchain(), new WriteUpdateToolchain(), new OperationalToolchain(), new IdeToolchain());
        toolList.forEach(toolchain -> toolchain.setResourceRegistry(this.resourceRegistry));
    }

    /**
     * @return the registry of user-granted virtual resources
     */
    public ResourceRegistry getResourceRegistry() {
        return resourceRegistry;
    }

    /**
     * Replaces the registry and propagates it to all toolchains, so grants
     * stay consistent with path resolution.
     *
     * @param resourceRegistry registry to use; null is ignored
     */
    public void setResourceRegistry(ResourceRegistry resourceRegistry) {
        if (resourceRegistry == null) {
            return;
        }
        this.resourceRegistry = resourceRegistry;
        toolList.forEach(toolchain -> toolchain.setResourceRegistry(resourceRegistry));
    }

    /**
     * Sets the active project for all toolchains, updates the registry
     * display context and revokes all resource grants: virtual paths of the
     * previous project no longer apply.
     */
    public void setActiveProject(Project newProject) {
        resourceRegistry.setActiveProject(newProject);
        resourceRegistry.revokeAll();
        toolList.forEach((itm) -> {
            itm.setProject(newProject);
        });
    }

    /**
     * Re-reads file filters from settings for all toolchains.
     */
    public void reloadFileFilters() {
        toolList.forEach(AbstractToolchain::reloadFileFilters);
    }

    /**
     * @return the toolsEnabled
     */
    public boolean isToolsEnabled() {
        return toolsEnabled;
    }

    /**
     * @param toolsEnabled the toolsEnabled to set
     */
    public void setToolsEnabled(boolean toolsEnabled) {
        this.toolsEnabled = toolsEnabled;
    }

    private ToolExecutor createExecutor(Object toolchain, String toolName) {
        try {
            Method method = Arrays.stream(toolchain.getClass().getDeclaredMethods())
                    .filter(m -> m.isAnnotationPresent(Tool.class))
                    .filter(m -> {
                        Tool annotation = m.getAnnotation(Tool.class);
                        String name = annotation.name().isEmpty() ? m.getName() : annotation.name();
                        return name.equals(toolName);
                    })
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Method wasn't found: " + toolName));

            return new DefaultToolExecutor(toolchain, method);
        } catch (SecurityException e) {
            throw new RuntimeException("Unable create executor for tool: " + toolName, e);
        }
    }

    @Override
    public ToolProviderResult provideTools(ToolProviderRequest tpr) {
        ToolProviderResult.Builder resultBuilder = ToolProviderResult.builder();
        if (toolsEnabled) {
            for (Object toolchain : toolList) {
                List<ToolSpecification> specs = ToolSpecifications.toolSpecificationsFrom(toolchain);
                for (ToolSpecification spec : specs) {
                    ToolExecutor executor = createExecutor(toolchain, spec.name());
                    resultBuilder.add(spec, executor);
                }
            }
        }
        return resultBuilder.build();
    }

    @Override
    public boolean isDynamic() {
        return true;
    }
}