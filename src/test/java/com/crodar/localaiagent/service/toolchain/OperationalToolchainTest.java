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

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.crodar.localaiagent.service.resources.ResourceRegistry;
import com.crodar.localaiagent.settings.SettingsProvider;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 * Tests that recursive operational tools do not touch filtered descendants.
 */
class OperationalToolchainTest {

    private MockedStatic<SettingsProvider> settingsMock;
    private MockedStatic<FileUtil> fileUtilMock;
    private ResourceRegistry resources;
    private OperationalToolchain tools;

    @BeforeEach
    void setUp() {
        settingsMock = mockStatic(SettingsProvider.class);
        settingsMock.when(SettingsProvider::getFileFilterHide).thenReturn(List.of());
        settingsMock.when(SettingsProvider::getFileFilterReadOnly).thenReturn(List.of());
        fileUtilMock = mockStatic(FileUtil.class);
        resources = new ResourceRegistry();
        tools = new OperationalToolchain();
        tools.setResourceRegistry(resources);
        tools.fileFilterHide = List.of(".git");
        tools.fileFilterReadOnly = List.of("build");
    }

    @AfterEach
    void tearDown() {
        fileUtilMock.close();
        settingsMock.close();
    }

    private static FileObject fileObject(String path, boolean folder) {
        FileObject file = mock(FileObject.class);
        when(file.getPath()).thenReturn(path);
        when(file.getNameExt()).thenReturn(path.substring(path.lastIndexOf('/') + 1));
        when(file.isFolder()).thenReturn(folder);
        when(file.isValid()).thenReturn(true);
        return file;
    }

    private FileObject grantSource(FileObject child) {
        FileObject source = fileObject("/project/folder", true);
        when(source.getChildren()).thenReturn(new FileObject[]{child});
        resources.grant(source);
        return source;
    }

    private String grantDestination() {
        FileObject destination = fileObject("/destination", true);
        resources.grant(destination);
        return resources.virtualRootOf(destination);
    }

    @Test
    void recursiveDeleteRejectsNestedHiddenDescendant() throws Exception {
        FileObject hidden = fileObject("/project/folder/nested/.git", true);
        FileObject nested = fileObject("/project/folder/nested", true);
        when(nested.getChildren()).thenReturn(new FileObject[]{hidden});
        FileObject source = grantSource(nested);

        String result = tools.deleteFile(resources.virtualRootOf(source), true);

        assertTrue(result.contains("hidden descendant"));
        verify(hidden, never()).delete();
        verify(nested, never()).delete();
        verify(source, never()).delete();
    }

    @Test
    void moveRejectsHiddenDescendantBeforeFileUtil() throws Exception {
        FileObject hidden = fileObject("/project/folder/.git", true);
        FileObject source = grantSource(hidden);
        String destination = grantDestination();

        String result = tools.moveFile(resources.virtualRootOf(source), destination + "/moved");

        assertTrue(result.contains("hidden descendant"));
        fileUtilMock.verify(
                () -> FileUtil.moveFile(any(FileObject.class), any(FileObject.class), anyString()),
                never());
    }

    @Test
    void copyRejectsReadOnlyDescendantBeforeFileUtil() throws Exception {
        FileObject readOnly = fileObject("/project/folder/build", true);
        FileObject source = grantSource(readOnly);
        String destination = grantDestination();

        String result = tools.copyFile(resources.virtualRootOf(source), destination + "/copied");

        assertTrue(result.contains("read-only descendant"));
        fileUtilMock.verify(
                () -> FileUtil.copyFile(any(FileObject.class), any(FileObject.class), anyString()),
                never());
    }
}
