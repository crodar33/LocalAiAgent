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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.crodar.localaiagent.service.files.MediaCapabilities;
import com.crodar.localaiagent.service.resources.ResourceRegistry;
import com.crodar.localaiagent.settings.SettingsProvider;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.agent.tool.ToolSpecifications;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.PdfFileContent;
import dev.langchain4j.service.tool.ToolExecutionResult;
import java.io.ByteArrayInputStream;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

class ReadToolchainTest {

    private MockedStatic<SettingsProvider> settingsMock;
    private MockedStatic<FileUtil> fileUtilMock;

    @BeforeEach
    void setUp() {
        settingsMock = mockStatic(SettingsProvider.class);
        settingsMock.when(SettingsProvider::getFileFilterHide).thenReturn(List.of());
        settingsMock.when(SettingsProvider::getFileFilterReadOnly).thenReturn(List.of());
        fileUtilMock = mockStatic(FileUtil.class);
    }

    @AfterEach
    void tearDown() {
        fileUtilMock.close();
        settingsMock.close();
    }

    @Test
    void mediaToolsAreExposedToLangchain4j() {
        ReadToolchain tools = new ReadToolchain();

        List<ToolSpecification> specifications = ToolSpecifications.toolSpecificationsFrom(tools);

        assertTrue(specifications.stream().anyMatch(spec -> spec.name().equals("readImage")));
        assertTrue(specifications.stream().anyMatch(spec -> spec.name().equals("readDocument")));
        assertTrue(specifications.stream().anyMatch(spec -> spec.name().equals("readAudio")));
        assertTrue(specifications.stream().anyMatch(spec -> spec.name().equals("readVideo")));
    }

    @Test
    void textReaderRejectsImagesAndInfoDoesNotCountBinaryLines() throws Exception {
        ReadToolchain tools = new ReadToolchain();
        ResourceRegistry resources = new ResourceRegistry();
        FileObject image = file("/project/image.png", false, new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2
        });
        String path = grant(resources, image);
        tools.setResourceRegistry(resources);
        tools.setProjectRegistry(null);

        assertTrue(tools.readFile(path).contains("intended only for text files"));
        String info = tools.getFileInfo(path);
        assertTrue(info.contains("Kind: IMAGE"));
        assertTrue(info.contains("Mime-Type: image/png"));
        assertFalse(info.contains("Lines:"));

        tools.setCapabilitiesSupplier(() -> new MediaCapabilities(Set.of("image"), true));
        ToolExecutionResult imageResult = tools.readImage(path);
        assertNotNull(imageResult);
        assertTrue(imageResult.resultContents().stream()
                .anyMatch(content -> content instanceof ImageContent));
        tools.setCapabilitiesSupplier(MediaCapabilities::unknown);
        ToolExecutionResult unsupported = tools.readImage(path);
        assertTrue(unsupported.resultText().contains("does not report image input support"));
    }

    @Test
    void documentReaderReturnsTypedAttachmentAndFailsClosed() throws Exception {
        ReadToolchain tools = new ReadToolchain();
        ResourceRegistry resources = new ResourceRegistry();
        FileObject pdf = file("/project/reference.pdf", false,
                "%PDF-1.7".getBytes());
        String path = grant(resources, pdf);
        tools.setResourceRegistry(resources);
        tools.setProjectRegistry(null);

        tools.setCapabilitiesSupplier(() -> new MediaCapabilities(Set.of("document"), true));
        ToolExecutionResult documentResult = tools.readDocument(path);
        assertTrue(documentResult.resultContents().stream()
                .anyMatch(content -> content instanceof PdfFileContent));

        tools.setCapabilitiesSupplier(MediaCapabilities::unknown);
        ToolExecutionResult unsupported = tools.readDocument(path);
        assertTrue(unsupported.resultText().contains("does not report document input support"));
    }

    @Test
    void textReaderStillReturnsText() throws Exception {
        ReadToolchain tools = new ReadToolchain();
        ResourceRegistry resources = new ResourceRegistry();
        FileObject text = file("/project/note.txt", false, "hello".getBytes());
        String path = grant(resources, text);
        tools.setResourceRegistry(resources);
        tools.setProjectRegistry(null);

        assertEquals("hello", tools.readFile(path));
    }

    @Test
    void projectTreeHonorsDepthAndDefaultsToFour() throws Exception {
        FileObject note = file("/project/one/two/three/four/five/note.txt", false, new byte[0]);
        FileObject five = folder("/project/one/two/three/four/five", note);
        FileObject four = folder("/project/one/two/three/four", five);
        FileObject three = folder("/project/one/two/three", four);
        FileObject two = folder("/project/one/two", three);
        FileObject one = folder("/project/one", two);
        FileObject root = folder("/project", one);

        ResourceRegistry resources = new ResourceRegistry();
        resources.grant(root);
        ReadToolchain tools = new ReadToolchain();
        tools.setResourceRegistry(resources);
        String path = resources.virtualRootOf(root);

        assertEquals("project/\n", tools.projectTree(path, 0));
        assertEquals("project/\n└── one/\n    └── two/\n", tools.projectTree(path, 2));
        assertEquals(tools.projectTree(path, 4), tools.projectTree(path, null));
        assertTrue(tools.projectTree(path, 4).contains("four/"));
        assertFalse(tools.projectTree(path, 4).contains("five/"));
        assertTrue(tools.projectTree(path, 5).contains("five/"));
    }

    private static String grant(ResourceRegistry resources, FileObject file) {
        FileObject parent = mock(FileObject.class);
        when(parent.getPath()).thenReturn("/project");
        when(parent.isFolder()).thenReturn(true);
        when(parent.isValid()).thenReturn(true);
        when(file.getParent()).thenReturn(parent);
        resources.grant(file);
        return ResourceRegistry.virtualPathOf(resources.grantedResources().get(0));
    }

    private static FileObject folder(String path, FileObject... children) throws Exception {
        FileObject folder = file(path, true, new byte[0]);
        when(folder.getChildren()).thenReturn(children);
        return folder;
    }

    private static FileObject file(String path, boolean folder, byte[] bytes) throws Exception {
        FileObject file = mock(FileObject.class);
        when(file.getPath()).thenReturn(path);
        when(file.getNameExt()).thenReturn(path.substring(path.lastIndexOf('/') + 1));
        when(file.isFolder()).thenReturn(folder);
        when(file.isValid()).thenReturn(true);
        when(file.canRead()).thenReturn(true);
        when(file.getSize()).thenReturn((long) bytes.length);
        when(file.lastModified()).thenReturn(new Date(123L));
        when(file.getInputStream()).thenAnswer(invocation -> new ByteArrayInputStream(bytes));
        return file;
    }
}
