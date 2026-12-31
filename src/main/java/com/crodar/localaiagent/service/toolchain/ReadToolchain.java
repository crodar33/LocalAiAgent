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

import com.crodar.localaiagent.service.files.FileAttachment;
import com.crodar.localaiagent.service.files.FileKind;
import com.crodar.localaiagent.service.files.FileMetadata;
import com.crodar.localaiagent.service.files.FileReadException;
import com.crodar.localaiagent.service.files.FileTypeService;
import com.crodar.localaiagent.service.files.MediaCapabilities;
import com.crodar.localaiagent.service.projects.RegisteredProject;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.PdfFileContent;
import dev.langchain4j.service.tool.ToolExecutionResult;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.openide.filesystems.FileObject;

/**
 * Read tools. Paths are project-prefixed ({@code {projectName}/...}),
 * main-project-relative, or granted virtual paths ({@code /tmp...}) announced
 * in the state notice.
 *
 * @author Danil
 */
public class ReadToolchain extends AbstractToolchain {

    private static final String PATH_HINT =
            "path may be {projectName}/relative/path of an available project, "
            + "relative to the main project, or a granted virtual path (/tmp...)";

    private static final int DEFAULT_TREE_DEPTH = 4;

    private final FileTypeService fileTypeService = new FileTypeService();
    private Supplier<MediaCapabilities> capabilitiesSupplier = MediaCapabilities::unknown;

    /**
     * Sets the current model capability supplier used by media readers.
     *
     * @param capabilitiesSupplier supplier of the current model capabilities
     */
    public void setCapabilitiesSupplier(Supplier<MediaCapabilities> capabilitiesSupplier) {
        this.capabilitiesSupplier = capabilitiesSupplier == null
                ? MediaCapabilities::unknown : capabilitiesSupplier;
    }

    private FileObject resolveForRead(String path) throws FileReadException {
        // Security invariant: paths resolve only inside a registered project
        // (prefixed or the main-project fallback) or through explicitly
        // granted virtual paths; arbitrary absolute paths outside projects
        // are never allowed. Filters apply in every branch.
        var result = resolveForOperations(path);
        if (result instanceof AbstractToolchain.PathResult.Err err) {
            throw new FileReadException(err.message());
        }
        FileObject file = ((AbstractToolchain.PathResult.Ok) result).file();
        if (file == null || !file.canRead()) {
            throw new FileReadException("File can't be read: " + path);
        }
        return file;
    }

    @Tool("Return file structure of a project. Optional path parameter limits the tree to a subfolder ({projectName}/..., main-project-relative, or a granted virtual resource /tmp...). Empty means the whole main project. Optional depth parameter limits descendants below the root; 0 shows only the root and the default is 4")
    public String projectTree(
            @P(value = "optional path: {projectName}/relative folder, main-project-relative folder or granted /tmp... path; empty means the whole main project", defaultValue = "") String path,
            @P(value = "maximum depth below the root; 0 shows only the root", defaultValue = "4") Integer depth
    ) {
        int maxDepth = depth != null && depth >= 0 ? depth : DEFAULT_TREE_DEPTH;
        if (path == null || path.isBlank()) {
            Optional<RegisteredProject> main = mainProject();
            if (main.isEmpty()) {
                return "No project is available. Add a project to the agent";
            }
            return buildTreeFor(main.get().projectRoot(), maxDepth);
        }

        // resolveForOperations handles granted virtual paths, project-prefixed
        // paths and the main-project fallback in one place.
        var result = resolveForOperations(path);
        if (result instanceof AbstractToolchain.PathResult.Err err) {
            return err.message();
        }
        FileObject target = ((AbstractToolchain.PathResult.Ok) result).file();
        if (!target.isFolder()) {
            return "Path is not a folder: " + path;
        }
        return buildTreeFor(target, maxDepth);
    }

    private String buildTreeFor(FileObject root, int maxDepth) {
        StringBuilder sb = new StringBuilder();
        sb.append(root.getNameExt()).append("/\n");
        buildChildren(root, sb, "", 0, maxDepth);
        return sb.toString();
    }

    private void buildChildren(FileObject parent, StringBuilder sb, String indent,
            int currentDepth, int maxDepth) {
        if (currentDepth >= maxDepth) {
            return;
        }
        FileObject[] children = parent.getChildren();
        Arrays.sort(children, Comparator
                .comparing((FileObject fo) -> !fo.isFolder())
                .thenComparing(FileObject::getNameExt));

        for (int i = 0; i < children.length; i++) {
            FileObject child = children[i];
            if (isHiddenSegment(child.getNameExt())) {
                continue;
            }
            boolean isLast = (i == children.length - 1);
            String connector = isLast ? "└── " : "├── ";
            sb.append(indent).append(connector).append(child.getNameExt());
            if (child.isFolder()) {
                sb.append("/");
            }
            sb.append("\n");

            if (child.isFolder()) {
                String childIndent = indent + (isLast ? "    " : "│   ");
                buildChildren(child, sb, childIndent, currentDepth + 1, maxDepth);
            }
        }
    }

    @Tool("Read a text file in a project or in a granted virtual resource. Non-text files are rejected. " + PATH_HINT)
    public String readFile(@P("path to requested text file") String path) {
        try {
            FileObject file = resolveForRead(path);
            FileMetadata metadata = fileTypeService.inspect(file, path);
            if (metadata.kind() != FileKind.TEXT) {
                return textOnlyMessage("readFile", metadata);
            }
            return fileTypeService.readText(file, path);
        } catch (IOException | IllegalArgumentException ex) {
            return readError(ex);
        }
    }

    @Tool("Read part of a text file in a project or in a granted virtual resource. Non-text files are rejected. " + PATH_HINT)
    public String readFileRange(
            @P("path to requested text file") String path,
            @P("start line, 1-based") Long start,
            @P("end line, inclusive") Long end
    ) {
        if (start == null || end == null || start < 1 || end < start) {
            return "Invalid line range: start must be at least 1 and end must be greater than or equal to start.";
        }
        try {
            FileObject file = resolveForRead(path);
            FileMetadata metadata = fileTypeService.inspect(file, path);
            if (metadata.kind() != FileKind.TEXT) {
                return textOnlyMessage("readFileRange", metadata);
            }
            String text = fileTypeService.readText(file, path);
            StringBuilder content = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new StringReader(text))) {
                String line;
                int n = 0;
                while ((line = reader.readLine()) != null) {
                    n++;
                    if (n > end) {
                        break;
                    }
                    if (n >= start) {
                        content.append(line).append('\n');
                    }
                }
            }
            return content.toString();
        } catch (IOException | IllegalArgumentException ex) {
            return readError(ex);
        }
    }

    @Tool("Get file metadata without decoding the file as text. " + PATH_HINT)
    public String getFileInfo(@P("path to requested file") String path) {
        try {
            FileObject file = resolveForRead(path);
            FileMetadata metadata = fileTypeService.inspect(file, path);
            return "File: " + metadata.path() + "\n"
                    + "Kind: " + metadata.kind() + "\n"
                    + "Mime-Type: " + metadata.mimeType() + "\n"
                    + "Size: " + metadata.size() + " b (" + metadata.sizeDisplay() + ")\n"
                    + "Last modified: " + metadata.lastModified() + "\n"
                    + "Is-Directory: " + metadata.directory();
        } catch (IOException | IllegalArgumentException ex) {
            return readError(ex);
        }
    }

    @Tool("Read an image as a multimodal attachment. The current model must report image input support. " + PATH_HINT)
    public ToolExecutionResult readImage(@P("path to requested image") String path) {
        try {
            return readMedia(path, FileKind.IMAGE, "image");
        } catch (IOException | IllegalArgumentException ex) {
            return textResult(readError(ex));
        }
    }

    @Tool("Read a PDF as a multimodal document attachment. The current model must report document input support. Other document formats return an unsupported message. " + PATH_HINT)
    public ToolExecutionResult readDocument(@P("path to requested document") String path) {
        try {
            return readMedia(path, FileKind.DOCUMENT, "document");
        } catch (IOException | IllegalArgumentException ex) {
            return textResult(readError(ex));
        }
    }

    @Tool("Audio reader stub. Audio files are not decoded as text. " + PATH_HINT)
    public ToolExecutionResult readAudio(@P("path to requested audio file") String path) {
        return mediaStub(path, FileKind.AUDIO, "readAudio");
    }

    @Tool("Video reader stub. Video files are not decoded as text. " + PATH_HINT)
    public ToolExecutionResult readVideo(@P("path to requested video file") String path) {
        return mediaStub(path, FileKind.VIDEO, "readVideo");
    }

    private ToolExecutionResult readMedia(String path, FileKind expectedKind, String modality) throws IOException {
        FileObject file = resolveForRead(path);
        FileMetadata metadata = fileTypeService.inspect(file, path);
        if (metadata.kind() != expectedKind) {
            return textResult("Expected " + expectedKind + " but detected " + metadata.kind()
                    + ". Use getFileInfo to inspect the file.");
        }
        if (!supports(modality)) {
            return textResult("The current model does not report " + modality
                    + " input support. File metadata: " + metadata.kind() + ", "
                    + metadata.mimeType() + ", " + metadata.sizeDisplay() + ".");
        }
        if (expectedKind == FileKind.DOCUMENT && !"application/pdf".equals(metadata.mimeType())) {
            return textResult("Document attachments are not supported for " + metadata.mimeType()
                    + ". File metadata: " + metadata.kind() + ", " + metadata.mimeType()
                    + ", " + metadata.sizeDisplay() + ".");
        }
        FileAttachment attachment = fileTypeService.readAttachment(file, path, expectedKind);
        if (expectedKind == FileKind.IMAGE) {
            return typedResult(ImageContent.from(base64(attachment), attachment.mimeType()));
        }
        if (expectedKind == FileKind.DOCUMENT) {
            return typedResult(PdfFileContent.from(base64(attachment), attachment.mimeType()));
        }
        return textResult("Unsupported media reader for " + expectedKind + ".");
    }

    private static ToolExecutionResult typedResult(Content content) {
        return ToolExecutionResult.builder().resultContents(List.of(content)).build();
    }

    private static ToolExecutionResult textResult(String text) {
        return ToolExecutionResult.builder().resultText(text).build();
    }

    private static String base64(FileAttachment attachment) {
        return Base64.getEncoder().encodeToString(attachment.data());
    }

    private ToolExecutionResult mediaStub(String path, FileKind expectedKind, String methodName) {
        try {
            FileObject file = resolveForRead(path);
            FileMetadata metadata = fileTypeService.inspect(file, path);
            if (metadata.kind() != expectedKind) {
                return textResult("Expected " + expectedKind + " but detected " + metadata.kind()
                        + ". Use getFileInfo to inspect the file.");
            }
            return textResult(methodName + " is not implemented for this stage. File metadata: "
                    + metadata.kind() + ", " + metadata.mimeType() + ", " + metadata.sizeDisplay() + ".");
        } catch (IOException | IllegalArgumentException ex) {
            return textResult(readError(ex));
        }
    }

    private boolean supports(String modality) {
        MediaCapabilities capabilities = capabilitiesSupplier.get();
        return capabilities != null && capabilities.supports(modality);
    }

    private static String textOnlyMessage(String methodName, FileMetadata metadata) {
        return methodName + " is intended only for text files. Detected " + metadata.kind()
                + " (" + metadata.mimeType() + "). Use getFileInfo or the appropriate media/document reader.";
    }

    private static String readError(Exception ex) {
        String reason = ex instanceof FileReadException
                ? ex.getMessage() : "I/O error while reading the file.";
        return "File can't be read.\n" + reason;
    }
}
