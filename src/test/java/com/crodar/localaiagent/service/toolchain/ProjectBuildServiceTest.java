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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.crodar.localaiagent.service.projects.RegisteredProject;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.netbeans.api.project.Project;
import org.netbeans.spi.project.ActionProgress;
import org.netbeans.spi.project.ActionProvider;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

class ProjectBuildServiceTest {

    @Test
    void sanitizeMakesProjectPathsRelativeAndKeepsExternalPaths() {
        FileObject root = mock(FileObject.class);
        when(root.getPath()).thenReturn("/home/user/project");
        try (MockedStatic<FileUtil> fileUtil = mockStatic(FileUtil.class)) {
            fileUtil.when(() -> FileUtil.toFile(root)).thenReturn(null);
            String input = "Compiling /home/user/project/src/A.java\n"
                    + "/home/user/project\n"
                    + "/home/user/project2/A.java\n"
                    + "/home/user/.m2/repository/example.jar";
            String result = ProjectBuildService.sanitize(input, root);
            assertEquals("Compiling src/A.java\n.\n"
                    + "/home/user/project2/A.java\n"
                    + "/home/user/.m2/repository/example.jar", result);
        }
    }

    @Test
    void sanitizeSupportsWindowsProjectPaths() {
        FileObject root = mock(FileObject.class);
        when(root.getPath()).thenReturn("C:\\work\\project");
        try (MockedStatic<FileUtil> fileUtil = mockStatic(FileUtil.class)) {
            fileUtil.when(() -> FileUtil.toFile(root)).thenReturn(null);
            String result = ProjectBuildService.sanitize(
                    "Compiling C:\\work\\project\\src\\A.java", root);
            assertEquals("Compiling src\\A.java", result);
        }
    }

    @Test
    void limitOutputKeepsLastFourKilobytes() {
        assertEquals(4 * 1024, ProjectBuildService.OUTPUT_LIMIT_BYTES);
        String output = "x".repeat(ProjectBuildService.OUTPUT_LIMIT_BYTES + 100) + "END";
        String result = ProjectBuildService.limitOutput(output);
        assertEquals(ProjectBuildService.OUTPUT_LIMIT_BYTES,
                result.getBytes(StandardCharsets.UTF_8).length);
        assertTrue(result.endsWith("END"));
    }

    @Test
    void buildInvokesActionProviderAndWaitsForCompletion() {
        Project project = mock(Project.class);
        ActionProvider actions = mock(ActionProvider.class);
        Lookup projectLookup = mock(Lookup.class);
        FileObject root = mock(FileObject.class);
        when(project.getLookup()).thenReturn(projectLookup);
        when(projectLookup.lookup(ActionProvider.class)).thenReturn(actions);
        when(projectLookup.lookupAll(Object.class)).thenReturn(List.of());
        when(root.getPath()).thenReturn("/project");
        when(actions.isActionEnabled(eq(ActionProvider.COMMAND_BUILD), any(Lookup.class)))
                .thenReturn(true);
        doAnswer(invocation -> {
            Lookup context = invocation.getArgument(1);
            ActionProgress progress = context.lookup(ActionProgress.class);
            progress.finished(true);
            return null;
        }).when(actions).invokeAction(eq(ActionProvider.COMMAND_BUILD), any(Lookup.class));

        RegisteredProject registered = new RegisteredProject(project, "safe_project", "Project", root);
        ProjectBuildService.BuildResult result = new ProjectBuildService()
                .build(registered, ActionProvider.COMMAND_BUILD);

        assertEquals(ProjectBuildService.Status.SUCCESS, result.status());
        verify(actions).invokeAction(eq(ActionProvider.COMMAND_BUILD), any(Lookup.class));
    }

    @Test
    void unsupportedActionIsNotInvoked() {
        Project project = mock(Project.class);
        ActionProvider actions = mock(ActionProvider.class);
        Lookup projectLookup = mock(Lookup.class);
        FileObject root = mock(FileObject.class);
        when(project.getLookup()).thenReturn(projectLookup);
        when(projectLookup.lookup(ActionProvider.class)).thenReturn(actions);
        when(projectLookup.lookupAll(Object.class)).thenReturn(List.of());
        when(root.getPath()).thenReturn("/project");
        when(actions.isActionEnabled(eq(ActionProvider.COMMAND_BUILD), any(Lookup.class)))
                .thenReturn(false);

        try (MockedStatic<FileUtil> fileUtil = mockStatic(FileUtil.class)) {
            fileUtil.when(() -> FileUtil.toFile(root)).thenReturn(null);
            RegisteredProject registered = new RegisteredProject(project, "safe_project", "Project", root);
            ProjectBuildService.BuildResult result = new ProjectBuildService()
                    .build(registered, ActionProvider.COMMAND_BUILD);

            assertEquals(ProjectBuildService.Status.UNSUPPORTED, result.status());
            verify(actions, never()).invokeAction(eq(ActionProvider.COMMAND_BUILD), any(Lookup.class));
        }
    }
}
