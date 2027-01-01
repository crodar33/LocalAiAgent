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

import com.crodar.localaiagent.service.files.MediaCapabilities;
import com.crodar.localaiagent.service.projects.ProjectRegistry;
import com.crodar.localaiagent.service.resources.ResourceRegistry;
import com.crodar.localaiagent.service.toolchain.AbstractToolchain;
import com.crodar.localaiagent.service.toolchain.IdeToolchain;
import com.crodar.localaiagent.service.toolchain.OperationalToolchain;
import com.crodar.localaiagent.service.toolchain.ProjectToolchain;
import com.crodar.localaiagent.service.toolchain.ReadToolchain;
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
import java.util.Set;
import java.util.function.Supplier;

/**
 * Provides the agent toolchain tools (read/write/operate/validate/project) to
 * langchain4j. The {@link ResourceRegistry} of user-granted virtual resources
 * and the {@link ProjectRegistry} of available projects shared by all
 * toolchains are injected from outside (owned by the UI top component): the
 * project list and grants survive provider rebuilds. When no registry is
 * injected, a private fallback resource registry is created.
 *
 * @author Danil
 */
public class LocalToolProvider implements ToolProvider {

    protected boolean toolsEnabled = false;
    private final List<AbstractToolchain> toolList;
    private ResourceRegistry resourceRegistry;
    private ProjectRegistry projectRegistry;
    private Supplier<MediaCapabilities> capabilitiesSupplier = MediaCapabilities::unknown;
    private final MediaResultRegistry mediaResultRegistry = new MediaResultRegistry();

    public LocalToolProvider() {
        this(null, null);
    }

    /**
     * @param resourceRegistry shared registry of user-granted virtual
     * resources; a private registry is created when null
     * @param projectRegistry shared registry of available projects; null means
     * no projects are available
     */
    public LocalToolProvider(ResourceRegistry resourceRegistry, ProjectRegistry projectRegistry) {
        Thread.currentThread().setContextClassLoader(this.getClass().getClassLoader());
        this.resourceRegistry = resourceRegistry != null ? resourceRegistry : new ResourceRegistry();
        this.projectRegistry = projectRegistry;
        toolList = List.of(new ReadToolchain(), new WriteUpdateToolchain(), new OperationalToolchain(),
                new IdeToolchain(), new ProjectToolchain());
        toolList.forEach(toolchain -> {
            toolchain.setResourceRegistry(this.resourceRegistry);
            toolchain.setProjectRegistry(this.projectRegistry);
        });
        setCapabilitiesSupplier(capabilitiesSupplier);
    }

    /**
     * @return the registry of user-granted virtual resources
     */
    public ResourceRegistry getResourceRegistry() {
        return resourceRegistry;
    }

    /**
     * @return the registry of available projects
     */
    public ProjectRegistry getProjectRegistry() {
        return projectRegistry;
    }

    MediaResultRegistry getMediaResultRegistry() {
        return mediaResultRegistry;
    }

    /**
     * Replaces the resource registry and propagates it to all toolchains, so
     * grants stay consistent with path resolution.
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
     * Replaces the project registry and propagates it to all toolchains, so
     * projects stay consistent with path resolution.
     *
     * @param projectRegistry registry to use; null clears the project list
     */
    public void setProjectRegistry(ProjectRegistry projectRegistry) {
        this.projectRegistry = projectRegistry;
        toolList.forEach(toolchain -> toolchain.setProjectRegistry(projectRegistry));
    }

    /**
     * Sets the supplier used by media tools to check the current model.
     *
     * @param capabilitiesSupplier capability supplier; null means unknown
     */
    public void setCapabilitiesSupplier(Supplier<MediaCapabilities> capabilitiesSupplier) {
        this.capabilitiesSupplier = capabilitiesSupplier == null
                ? MediaCapabilities::unknown : capabilitiesSupplier;
        for (AbstractToolchain toolchain : toolList) {
            if (toolchain instanceof ReadToolchain readToolchain) {
                readToolchain.setCapabilitiesSupplier(this.capabilitiesSupplier);
            }
        }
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

            if (toolchain instanceof ReadToolchain readToolchain && isMediaTool(toolName)) {
                return new MediaToolExecutor(readToolchain, toolName, mediaResultRegistry);
            }
            return new DefaultToolExecutor(toolchain, method);
        } catch (SecurityException e) {
            throw new RuntimeException("Unable create executor for tool: " + toolName, e);
        }
    }

    private static boolean isMediaTool(String toolName) {
        return Set.of("readImage", "readDocument", "readAudio", "readVideo").contains(toolName);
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
