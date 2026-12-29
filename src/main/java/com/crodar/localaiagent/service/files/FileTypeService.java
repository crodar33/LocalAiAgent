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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.openide.filesystems.FileObject;

/**
 * Detects file categories and reads files using a safe representation.
 * Text decoding is strict UTF-8; binary payloads are never decoded as text.
 */
public final class FileTypeService {

    public static final long MAX_TEXT_BYTES = 4L * 1024L * 1024L;
    public static final long MAX_ATTACHMENT_BYTES = 16L * 1024L * 1024L;
    private static final int PREFIX_SIZE = 256;

    private static final byte[] PDF_SIGNATURE = ascii("%PDF-");
    private static final byte[] OLE_SIGNATURE = new byte[]{
            (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
            (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1
    };
    private static final byte[] ZIP_SIGNATURE = new byte[]{0x50, 0x4B, 0x03, 0x04};
    private static final byte[] PNG_SIGNATURE = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };
    private static final byte[] JPEG_SIGNATURE = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] GIF_SIGNATURE = ascii("GIF8");
    private static final byte[] OGG_SIGNATURE = ascii("OggS");
    private static final byte[] FLAC_SIGNATURE = ascii("fLaC");
    private static final byte[] EBML_SIGNATURE = new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3};

    /**
     * Inspects a file without decoding its complete contents.
     *
     * @param file resolved file object
     * @param path safe model-facing path
     * @return file metadata
     * @throws IOException if the file cannot be inspected
     */
    public FileMetadata inspect(FileObject file, String path) throws IOException {
        if (file == null) {
            throw new FileReadException("File does not exist.");
        }
        long size = Math.max(0, file.getSize());
        var lastModifiedDate = file.lastModified();
        long lastModified = lastModifiedDate == null ? 0L : lastModifiedDate.getTime();
        if (file.isFolder()) {
            return new FileMetadata(path, FileKind.DIRECTORY, "inode/directory", size, lastModified, true);
        }

        String extension = extension(file.getNameExt());
        byte[] prefix = readPrefix(file);
        Detection detection = detectSignature(prefix, extension);
        if (detection == null) {
            FileKind extensionKind = kindFromExtension(extension);
            if (extensionKind != null && extensionKind != FileKind.TEXT) {
                detection = new Detection(FileKind.UNKNOWN, mimeForExtension(extension, extensionKind));
            } else {
                byte[] textCandidate = size <= MAX_TEXT_BYTES
                        ? readAll(file, MAX_TEXT_BYTES) : prefix;
                if (isText(textCandidate)) {
                    detection = new Detection(FileKind.TEXT, mimeForExtension(extension, FileKind.TEXT));
                } else {
                    detection = new Detection(size == 0 ? FileKind.TEXT : FileKind.BINARY,
                            size == 0 ? "text/plain" : "application/octet-stream");
                }
            }
        }
        return new FileMetadata(path, detection.kind(), detection.mimeType(), size, lastModified, false);
    }

    /**
     * Reads a complete text file using strict UTF-8 decoding.
     *
     * @param file resolved file object
     * @param path safe model-facing path
     * @return decoded text
     * @throws IOException if the file is not text, is too large, or is invalid UTF-8
     */
    public String readText(FileObject file, String path) throws IOException {
        FileMetadata metadata = inspect(file, path);
        if (metadata.kind() != FileKind.TEXT) {
            throw new FileReadException("Text reading is only supported for text files; detected " + metadata.kind() + ".");
        }
        if (metadata.size() > MAX_TEXT_BYTES) {
            throw new FileReadException("Text file exceeds the " + MAX_TEXT_BYTES + " byte limit.");
        }
        byte[] bytes = readAll(file, MAX_TEXT_BYTES);
        try {
            String text = decode(bytes);
            if (!isTextValue(text)) {
                throw new FileReadException("File contains binary control characters and is not text.");
            }
            return text;
        } catch (CharacterCodingException ex) {
            throw new FileReadException("File is not valid UTF-8 text.");
        }
    }

    /**
     * Reads a bounded binary payload for a multimodal attachment.
     *
     * @param file resolved file object
     * @param path safe model-facing path
     * @param expectedKind required file category
     * @return typed attachment payload
     * @throws IOException if the type does not match or the file is too large
     */
    public FileAttachment readAttachment(FileObject file, String path, FileKind expectedKind) throws IOException {
        FileMetadata metadata = inspect(file, path);
        if (metadata.kind() != expectedKind) {
            throw new FileReadException("Expected " + expectedKind + " but detected " + metadata.kind() + ".");
        }
        if (metadata.size() > MAX_ATTACHMENT_BYTES) {
            throw new FileReadException("Attachment exceeds the " + MAX_ATTACHMENT_BYTES + " byte limit.");
        }
        return new FileAttachment(path, expectedKind, metadata.mimeType(), readAll(file, MAX_ATTACHMENT_BYTES));
    }

    private static Detection detectSignature(byte[] prefix, String extension) {
        if (matches(prefix, 0, "{\\rtf")) {
            return new Detection(FileKind.DOCUMENT, "application/rtf");
        }
        if (startsWith(prefix, PDF_SIGNATURE)) {
            return new Detection(FileKind.DOCUMENT, "application/pdf");
        }
        if (startsWith(prefix, OLE_SIGNATURE)) {
            return "doc".equals(extension)
                    ? new Detection(FileKind.DOCUMENT, "application/msword")
                    : new Detection(FileKind.BINARY, "application/octet-stream");
        }
        if (startsWith(prefix, ZIP_SIGNATURE)) {
            return isZipDocument(extension)
                    ? new Detection(FileKind.DOCUMENT, mimeForExtension(extension, FileKind.DOCUMENT))
                    : new Detection(FileKind.BINARY, "application/zip");
        }
        if (startsWith(prefix, PNG_SIGNATURE)) {
            return new Detection(FileKind.IMAGE, "image/png");
        }
        if (startsWith(prefix, JPEG_SIGNATURE)) {
            return new Detection(FileKind.IMAGE, "image/jpeg");
        }
        if (startsWith(prefix, GIF_SIGNATURE)) {
            return new Detection(FileKind.IMAGE, "image/gif");
        }
        if (matches(prefix, 0, "RIFF") && prefix.length >= 12) {
            String fourCc = asciiAt(prefix, 8, 4);
            return switch (fourCc) {
                case "WEBP" -> new Detection(FileKind.IMAGE, "image/webp");
                case "WAVE" -> new Detection(FileKind.AUDIO, "audio/wav");
                case "AVI " -> new Detection(FileKind.VIDEO, "video/x-msvideo");
                default -> null;
            };
        }
        if (matches(prefix, 4, "ftyp") && prefix.length >= 12) {
            return "m4a".equals(extension) || "aac".equals(extension)
                    ? new Detection(FileKind.AUDIO, mimeForExtension(extension, FileKind.AUDIO))
                    : new Detection(FileKind.VIDEO, "video/mp4");
        }
        if (startsWith(prefix, OGG_SIGNATURE)) {
            return new Detection(FileKind.AUDIO, "audio/ogg");
        }
        if (startsWith(prefix, FLAC_SIGNATURE)) {
            return new Detection(FileKind.AUDIO, "audio/flac");
        }
        if (matches(prefix, 0, "ID3") || (prefix.length >= 2
                && (prefix[0] & 0xFF) == 0xFF && (prefix[1] & 0xE0) == 0xE0)) {
            return new Detection(FileKind.AUDIO, "audio/mpeg");
        }
        if (startsWith(prefix, EBML_SIGNATURE)) {
            return new Detection(FileKind.VIDEO, "video/webm");
        }
        if (matches(prefix, 0, "BM")) {
            return new Detection(FileKind.IMAGE, "image/bmp");
        }
        if (matches(prefix, 0, "II*\0") || matches(prefix, 0, "MM\0*")) {
            return new Detection(FileKind.IMAGE, "image/tiff");
        }
        if ("svg".equals(extension)
                && new String(prefix, StandardCharsets.UTF_8).contains("<svg")) {
            return new Detection(FileKind.IMAGE, "image/svg+xml");
        }
        return null;
    }

    private static FileKind kindFromExtension(String extension) {
        return switch (extension) {
            case "png", "jpg", "jpeg", "gif", "webp", "bmp", "tif", "tiff", "svg" -> FileKind.IMAGE;
            case "pdf", "doc", "docx", "docm", "odt", "rtf" -> FileKind.DOCUMENT;
            case "mp3", "wav", "ogg", "flac", "m4a", "aac" -> FileKind.AUDIO;
            case "mp4", "webm", "mkv", "avi", "mov" -> FileKind.VIDEO;
            default -> null;
        };
    }

    private static boolean isZipDocument(String extension) {
        return switch (extension) {
            case "docx", "docm", "odt" -> true;
            default -> false;
        };
    }

    private static String mimeForExtension(String extension, FileKind kind) {
        if (kind == FileKind.TEXT) {
            return switch (extension) {
                case "java" -> "text/x-java-source";
                case "json" -> "application/json";
                case "xml", "html", "htm" -> "text/xml";
                case "css" -> "text/css";
                case "js" -> "text/javascript";
                case "md" -> "text/markdown";
                default -> "text/plain";
            };
        }
        return switch (extension) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "bmp" -> "image/bmp";
            case "tif", "tiff" -> "image/tiff";
            case "svg" -> "image/svg+xml";
            case "pdf" -> "application/pdf";
            case "doc" -> "application/msword";
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "docm" -> "application/vnd.ms-word.document.macroEnabled.12";
            case "odt" -> "application/vnd.oasis.opendocument.text";
            case "rtf" -> "application/rtf";
            case "mp3" -> "audio/mpeg";
            case "wav" -> "audio/wav";
            case "ogg" -> "audio/ogg";
            case "flac" -> "audio/flac";
            case "m4a" -> "audio/mp4";
            case "aac" -> "audio/aac";
            case "mp4" -> "video/mp4";
            case "webm" -> "video/webm";
            case "mkv" -> "video/x-matroska";
            case "avi" -> "video/x-msvideo";
            case "mov" -> "video/quicktime";
            default -> "application/octet-stream";
        };
    }

    private static boolean isText(byte[] bytes) {
        try {
            return isTextValue(decode(bytes));
        } catch (CharacterCodingException ex) {
            return false;
        }
    }

    private static String decode(byte[] bytes) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString();
    }

    private static boolean isTextValue(String value) {
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character == 0 || (character < 0x20
                    && character != '\n' && character != '\r' && character != '\t' && character != '\f')) {
                return false;
            }
        }
        return true;
    }

    private static byte[] readPrefix(FileObject file) throws IOException {
        try (InputStream input = file.getInputStream()) {
            return input.readNBytes(PREFIX_SIZE);
        }
    }

    private static byte[] readAll(FileObject file, long maxBytes) throws IOException {
        try (InputStream input = file.getInputStream()) {
            byte[] bytes = input.readNBytes(Math.toIntExact(maxBytes) + 1);
            if (bytes.length > maxBytes) {
                throw new FileReadException("File exceeds the allowed read size.");
            }
            return bytes;
        }
    }

    private static String extension(String nameExt) {
        if (nameExt == null) {
            return "";
        }
        int dot = nameExt.lastIndexOf('.');
        return dot < 0 ? "" : nameExt.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean startsWith(byte[] data, byte[] signature) {
        if (data.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (data[i] != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean matches(byte[] data, int offset, String value) {
        if (offset < 0 || offset + value.length() > data.length) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (data[offset + i] != (byte) value.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static String asciiAt(byte[] data, int offset, int length) {
        return new String(data, offset, length, StandardCharsets.US_ASCII);
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    private record Detection(FileKind kind, String mimeType) {
    }
}
