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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ProjectUtils;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

import com.crodar.localaiagent.service.resources.ResourceRegistry;
import org.netbeans.api.project.ProjectInformation;

/**
 * Unit tests for {@link ProjectRegistry}: deterministic safe names, FIFO main
 * project, dedupe by root path, lookups and the state-change notice machinery.
 *
 * <p>
 * File objects and projects are mocked; {@link FileUtil} and
 * {@link ProjectUtils} are static-mocked so that hashing and display names stay
 * deterministic.</p>
 *
 * @author Danil
 */
class ProjectRegistryTest {

    private static final String PROJECT_PATH = "/home/u/myproject";
    private static final String OTHER_PATH = "/home/u/other";

    private MockedStatic<FileUtil> fileUtilMock;
    private MockedStatic<ProjectUtils> projectUtilsMock;
    private ProjectRegistry registry;

    @BeforeEach
    void setUp() {
        // FileUtil.toFile returns null for the static mock, so hashing falls
        // back to the logical path and stays deterministic.
        fileUtilMock = mockStatic(FileUtil.class);
        projectUtilsMock = mockStatic(ProjectUtils.class);
        registry = new ProjectRegistry();
    }

    @AfterEach
    void tearDown() {
        fileUtilMock.close();
        projectUtilsMock.close();
    }

    private static FileObject fileObject(String path, boolean folder) {
        FileObject fo = mock(FileObject.class);
        when(fo.getPath()).thenReturn(path);
        when(fo.isFolder()).thenReturn(folder);
        return fo;
    }

    private Project mockProject(String rootPath, String displayName) {
        FileObject root = fileObject(rootPath, true);
        Project project = mock(Project.class);
        when(project.getProjectDirectory()).thenReturn(root);
        ProjectInformation info = mock(ProjectInformation.class);
        when(info.getDisplayName()).thenReturn(displayName);
        when(ProjectUtils.getInformation(project)).thenReturn(info);
        return project;
    }

    @Test
    void safeNameIsSanitizedDisplayNamePlusRootHash() {
        FileObject root = fileObject(PROJECT_PATH, true);

        String safeName = ProjectRegistry.safeNameOf("My Project!", root);

        assertEquals("myproject_" + ResourceRegistry.shortHash(PROJECT_PATH), safeName);
        // Deterministic: the same input yields the same safe name.
        assertEquals(safeName, ProjectRegistry.safeNameOf("My Project!", root));
    }

    @Test
    void nonLatinDisplayNameFallsBackToProjectPrefix() {
        FileObject root = fileObject(PROJECT_PATH, true);

        String safeName = ProjectRegistry.safeNameOf("Проект", root);

        assertTrue(safeName.startsWith(ProjectRegistry.FALLBACK_NAME + "_"));
    }

    @Test
    void addDeduplicatesByRootPath() {
        Project project = mockProject(PROJECT_PATH, "myproject");

        RegisteredProject first = registry.add(project);
        RegisteredProject second = registry.add(project);

        assertSame(first, second);
        assertEquals(1, registry.size());
        // The second add is a no-op: the state stays announced once delivered.
        registry.markNoticeDelivered();
        registry.add(project);
        assertFalse(registry.isNoticePending());
    }

    @Test
    void addNullAndRootlessProjectsAreIgnored() {
        assertNull(registry.add(null));
        Project rootless = mock(Project.class);
        assertNull(registry.add(rootless));
        assertTrue(registry.isEmpty());
    }

    @Test
    void mainProjectIsFirstAddedAndRemovalIsFifo() {
        Project first = mockProject(PROJECT_PATH, "myproject");
        Project second = mockProject(OTHER_PATH, "otherproject");
        registry.add(first);
        registry.add(second);

        assertEquals("myproject", registry.mainProject().orElseThrow().displayName());

        assertTrue(registry.remove(first));
        assertEquals("otherproject", registry.mainProject().orElseThrow().displayName());

        assertTrue(registry.remove(second));
        assertTrue(registry.mainProject().isEmpty());
        assertTrue(registry.isEmpty());
    }

    @Test
    void findBySafeNameAndFindByPath() {
        Project project = mockProject(PROJECT_PATH, "myproject");
        RegisteredProject record = registry.add(project);
        FileObject inside = fileObject(PROJECT_PATH + "/src/App.java", false);
        FileObject unrelated = fileObject("/etc/hosts", false);

        assertEquals(record, registry.findBySafeName(record.safeName()).orElseThrow());
        assertEquals(record, registry.findByPath(inside).orElseThrow());
        assertEquals(record, registry.findByPath(record.projectRoot()).orElseThrow());
        assertTrue(registry.findByPath(unrelated).isEmpty());
        assertTrue(registry.findBySafeName("unknown_name").isEmpty());
        assertTrue(registry.findBySafeName(null).isEmpty());
    }

    @Test
    void partialSegmentMatchesAreRejectedByFindByPath() {
        Project project = mockProject(PROJECT_PATH, "myproject");
        registry.add(project);
        // "/home/u/myprojectx" must not match the "/home/u/myproject" root.
        assertTrue(registry.findByPath(fileObject(PROJECT_PATH + "x/App.java", false)).isEmpty());
    }

    @Test
    void removedLogAndNoticePending() {
        Project project = mockProject(PROJECT_PATH, "myproject");
        RegisteredProject record = registry.add(project);

        assertTrue(registry.isNoticePending());
        registry.markNoticeDelivered();
        assertFalse(registry.isNoticePending());

        registry.removeBySafeName(record.safeName());

        assertTrue(registry.isNoticePending());
        assertEquals(1, registry.removedLog().size());
        assertTrue(registry.removedLog().get(0).startsWith("project: myproject"));

        registry.markNoticeDelivered();
        assertTrue(registry.removedLog().isEmpty());
    }

    @Test
    void removeBySafeNameUnknownReturnsFalse() {
        assertFalse(registry.removeBySafeName("unknown_name"));
        assertFalse(registry.removeBySafeName(null));
        assertFalse(registry.remove(null));
    }

    @Test
    void projectsAndSafeNamesAreInInsertionOrder() {
        registry.add(mockProject(PROJECT_PATH, "myproject"));
        registry.add(mockProject(OTHER_PATH, "otherproject"));

        assertEquals(2, registry.size());
        assertEquals("myproject", registry.projects().get(0).displayName());
        assertEquals("otherproject", registry.projects().get(1).displayName());
        assertEquals(registry.safeNames(),
                registry.projects().stream().map(RegisteredProject::safeName).toList());
    }

    @Test
    void clearRemovesAllProjectsAndLogsThem() {
        registry.add(mockProject(PROJECT_PATH, "myproject"));
        registry.add(mockProject(OTHER_PATH, "otherproject"));

        registry.clear();

        assertTrue(registry.isEmpty());
        assertEquals(2, registry.removedLog().size());
        assertTrue(registry.isNoticePending());
    }

    @Test
    void displayNameFallsBackToRootNameWhenProjectInfoIsUnavailable() {
        FileObject root = fileObject(PROJECT_PATH, true);
        when(root.getNameExt()).thenReturn("myproject");
        Project project = mock(Project.class);
        when(project.getProjectDirectory()).thenReturn(root);
        // ProjectUtils.getInformation is not stubbed: it throws and the
        // registry falls back to the root name.
        RegisteredProject record = registry.add(project);

        assertEquals("myproject", record.displayName());
    }

    @Test
    void resetNoticeStateForcesResendForFreshProviders() {
        registry.add(mockProject(PROJECT_PATH, "myproject"));
        registry.markNoticeDelivered();
        assertFalse(registry.isNoticePending());

        registry.resetNoticeState();

        assertTrue(registry.isNoticePending());
    }
}
