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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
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
 * Tests for path resolution security, especially filters on the real paths
 * behind granted virtual roots.
 */
class AbstractToolchainTest {

    private MockedStatic<SettingsProvider> settingsMock;
    private MockedStatic<FileUtil> fileUtilMock;
    private ResourceRegistry resources;
    private TestToolchain tools;

    @BeforeEach
    void setUp() {
        settingsMock = mockStatic(SettingsProvider.class);
        settingsMock.when(SettingsProvider::getFileFilterHide).thenReturn(List.of());
        settingsMock.when(SettingsProvider::getFileFilterReadOnly).thenReturn(List.of());
        fileUtilMock = mockStatic(FileUtil.class);
        resources = new ResourceRegistry();
        tools = new TestToolchain();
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

    private static FileObject fileWithParent(String path, FileObject parent) {
        FileObject file = fileObject(path, false);
        when(file.getParent()).thenReturn(parent);
        return file;
    }

    @Test
    void grantedOperationsUseRealPathForHiddenAndReadOnlyFilters() {
        FileObject git = fileObject("/project/.git", true);
        FileObject config = fileWithParent("/project/.git/config", git);
        resources.grant(config);
        String configPath = resources.virtualRootOf(config) + "/config";

        assertTrue(tools.operations(configPath) instanceof AbstractToolchain.PathResult.Err);

        FileObject build = fileObject("/project/build", true);
        FileObject output = fileWithParent("/project/build/output.txt", build);
        resources.grant(output);
        String outputPath = resources.virtualRootOf(output) + "/output.txt";

        AbstractToolchain.PathResult result = tools.operations(outputPath);
        assertTrue(result instanceof AbstractToolchain.PathResult.Ok);
        assertTrue(((AbstractToolchain.PathResult.Ok) result).readOnly());
    }

    @Test
    void grantedCreateChecksRealParentAndNewFileName() {
        FileObject git = fileObject("/project/.git", true);
        resources.grant(git);
        String gitRoot = resources.virtualRootOf(git);
        assertTrue(tools.create(gitRoot + "/new.txt") instanceof AbstractToolchain.NewPathResult.Err);

        FileObject build = fileObject("/project/build", true);
        resources.grant(build);
        String buildRoot = resources.virtualRootOf(build);
        assertTrue(tools.create(buildRoot + "/new.txt") instanceof AbstractToolchain.NewPathResult.Err);

        FileObject src = fileObject("/project/src", true);
        resources.grant(src);
        String srcRoot = resources.virtualRootOf(src);
        assertTrue(tools.create(srcRoot + "/.git") instanceof AbstractToolchain.NewPathResult.Err);
    }

    @Test
    void allowedGrantedFileCanStillBeReplaced() {
        FileObject parent = fileObject("/project/src", true);
        FileObject file = fileWithParent("/project/src/App.java", parent);
        resources.grant(file);
        String path = resources.virtualRootOf(file) + "/App.java";

        AbstractToolchain.NewPathResult result = tools.create(path);

        assertTrue(result instanceof AbstractToolchain.NewPathResult.Ok);
        AbstractToolchain.NewPathResult.Ok ok = (AbstractToolchain.NewPathResult.Ok) result;
        assertEquals(parent, ok.parent());
        assertEquals("App.java", ok.name());
    }

    private static final class TestToolchain extends AbstractToolchain {

        private AbstractToolchain.PathResult operations(String path) {
            return resolveForOperations(path);
        }

        private AbstractToolchain.NewPathResult create(String path) {
            return resolveForCreate(path);
        }
    }
}
