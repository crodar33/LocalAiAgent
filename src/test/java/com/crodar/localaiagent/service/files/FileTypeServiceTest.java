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
package com.crodar.localaiagent.service.files;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.openide.filesystems.FileObject;

class FileTypeServiceTest {

    private final FileTypeService service = new FileTypeService();

    @Test
    void readsStrictUtf8Text() throws Exception {
        FileObject file = file("notes.txt", "hello\nworld".getBytes(StandardCharsets.UTF_8));

        assertEquals(FileKind.TEXT, service.inspect(file, "notes.txt").kind());
        assertEquals("hello\nworld", service.readText(file, "notes.txt"));
    }

    @Test
    void detectsImageAndDoesNotDecodeItAsText() throws Exception {
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};
        FileObject file = file("layout.png", png);

        FileMetadata metadata = service.inspect(file, "layout.png");
        assertEquals(FileKind.IMAGE, metadata.kind());
        assertEquals("image/png", metadata.mimeType());
        assertThrows(FileReadException.class, () -> service.readText(file, "layout.png"));
        assertArrayEquals(png, service.readAttachment(file, "layout.png", FileKind.IMAGE).data());
    }

    @Test
    void detectsDocumentSignatures() throws Exception {
        FileObject pdf = file("reference.pdf", "%PDF-1.7".getBytes(StandardCharsets.US_ASCII));
        FileObject docx = file("reference.docx", new byte[]{0x50, 0x4B, 0x03, 0x04, 1, 2});

        assertEquals(FileKind.DOCUMENT, service.inspect(pdf, "reference.pdf").kind());
        assertEquals(FileKind.DOCUMENT, service.inspect(docx, "reference.docx").kind());
    }

    @Test
    void rejectsBinaryAndInvalidUtf8AsText() throws Exception {
        FileObject binary = file("data.bin", new byte[]{0, 1, 2});
        FileObject invalid = file("invalid.txt", new byte[]{(byte) 0xFF});

        assertEquals(FileKind.BINARY, service.inspect(binary, "data.bin").kind());
        assertEquals(FileKind.BINARY, service.inspect(invalid, "invalid.txt").kind());
        assertThrows(FileReadException.class, () -> service.readText(invalid, "invalid.txt"));
    }

    @Test
    void formatsSizesWithoutReadingText() {
        assertEquals("512 B", new FileMetadata("x", FileKind.BINARY, "application/octet-stream", 512, 0, false).sizeDisplay());
        assertEquals("2.00 KB", new FileMetadata("x", FileKind.BINARY, "application/octet-stream", 2048, 0, false).sizeDisplay());
        assertEquals("1.00 MB", new FileMetadata("x", FileKind.BINARY, "application/octet-stream", 1024 * 1024, 0, false).sizeDisplay());
    }

    private static FileObject file(String name, byte[] bytes) throws Exception {
        FileObject file = mock(FileObject.class);
        when(file.getNameExt()).thenReturn(name);
        when(file.isFolder()).thenReturn(false);
        when(file.getSize()).thenReturn((long) bytes.length);
        when(file.lastModified()).thenReturn(new java.util.Date(123L));
        when(file.getInputStream()).thenAnswer(invocation -> new ByteArrayInputStream(bytes));
        return file;
    }
}
