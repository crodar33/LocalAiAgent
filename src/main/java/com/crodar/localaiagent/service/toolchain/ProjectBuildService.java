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

import com.crodar.localaiagent.service.projects.RegisteredProject;
import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.function.Supplier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.JTextComponent;
import org.netbeans.api.project.Project;
import org.netbeans.spi.project.ActionProgress;
import org.netbeans.spi.project.ActionProvider;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.lookup.AbstractLookup;
import org.openide.util.lookup.InstanceContent;
import org.openide.windows.TopComponent;
import org.openide.windows.WindowManager;

/**
 * Executes standard NetBeans project actions and collects their output.
 *
 * <p>The service deliberately uses the project supplied by the caller. It does
 * not select a main project or invoke a build tool directly. NetBeans
 * {@link ActionProgress} reports completion, while the Output Window document
 * is used as the source of the build log.</p>
 *
 * @author Danil
 */
final class ProjectBuildService {

    static final int OUTPUT_LIMIT_BYTES = 4 * 1024;
    private static final long COMPLETION_TIMEOUT_SECONDS = 120;
    private static final String OUTPUT_COMPONENT_ID = "output";

    /**
     * Runs one standard NetBeans project command.
     *
     * @param registeredProject registered project to build
     * @param command NetBeans action command
     * @return build status and a bounded, sanitized output
     */
    BuildResult build(RegisteredProject registeredProject, String command) {
        if (registeredProject == null || registeredProject.project() == null) {
            return earlyError(ProjectBuildService.Status.ERROR, "Project is not available");
        }
        if (SwingUtilities.isEventDispatchThread()) {
            return earlyError(ProjectBuildService.Status.ERROR,
                    "Build tools cannot be called on the Event Dispatch Thread");
        }

        Project project = registeredProject.project();
        FileObject projectRoot = registeredProject.projectRoot();
        ActionProvider actionProvider;
        try {
            actionProvider = project.getLookup() == null
                    ? null : project.getLookup().lookup(ActionProvider.class);
        } catch (RuntimeException ex) {
            return earlyError(ProjectBuildService.Status.ERROR, errorMessage(ex), projectRoot);
        }
        if (actionProvider == null) {
            return earlyError(ProjectBuildService.Status.UNSUPPORTED,
                    "The project does not provide an ActionProvider", projectRoot);
        }

        final boolean enabled;
        try {
            enabled = actionProvider.isActionEnabled(command, Lookup.EMPTY);
        } catch (RuntimeException ex) {
            return earlyError(ProjectBuildService.Status.ERROR, errorMessage(ex), projectRoot);
        }
        if (!enabled) {
            return earlyError(ProjectBuildService.Status.UNSUPPORTED,
                    "The project does not support the requested build action", projectRoot);
        }

        try (OutputCapture capture = OutputCapture.open()) {
            CompletableFuture<Boolean> completion = new CompletableFuture<>();
            ActionProgress progress = new ActionProgress() {
                @Override
                protected void started() {
                    // Output capture is installed before the action is invoked.
                }

                @Override
                public void finished(boolean success) {
                    completion.complete(success);
                }
            };

            try {
                Lookup projectLookup = project.getLookup();
                InstanceContent content = new InstanceContent();
                content.add(progress);
                content.add(project);
                if (projectLookup != null) {
                    for (Object instance : projectLookup.lookupAll(Object.class)) {
                        content.add(instance);
                    }
                }
                Lookup context = new AbstractLookup(content);
                SwingUtilities.invokeLater(() -> {
                    try {
                        actionProvider.invokeAction(command, context);
                    } catch (Throwable ex) {
                        completion.completeExceptionally(ex);
                    }
                });
                boolean success = completion.get(COMPLETION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                return result(success ? Status.SUCCESS : Status.FAILED, capture, projectRoot, null);
            } catch (TimeoutException ex) {
                return result(Status.TIMEOUT, capture, projectRoot,
                        "Build did not report completion within " + COMPLETION_TIMEOUT_SECONDS + " seconds");
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return result(Status.ERROR, capture, projectRoot, "Build was interrupted");
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                return result(Status.ERROR, capture, projectRoot, errorMessage(cause));
            } catch (RuntimeException ex) {
                return result(Status.ERROR, capture, projectRoot, errorMessage(ex));
            }
        }
    }

    private static BuildResult earlyError(Status status, String message) {
        return new BuildResult(status, "", false, message);
    }

    private static BuildResult earlyError(Status status, String message, FileObject projectRoot) {
        return new BuildResult(status, "", false, sanitize(message, projectRoot));
    }

    private static BuildResult result(Status status, OutputCapture capture, FileObject projectRoot, String error) {
        String output = capture.text();
        boolean outputAvailable = capture.isAvailable();
        String sanitizedError = error == null ? null : sanitize(error, projectRoot);
        if (!outputAvailable) {
            String outputError = "Build output is unavailable from the NetBeans Output Window";
            sanitizedError = sanitizedError == null
                    ? outputError : sanitizedError + "; " + outputError;
        }
        String boundedOutput = limitOutput(sanitize(output, projectRoot));
        return new BuildResult(status, boundedOutput, outputAvailable, sanitizedError);
    }

    private static String errorMessage(Throwable error) {
        if (error == null) {
            return "Unknown build error";
        }
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    /**
     * Runs a Swing or NetBeans window operation on the Event Dispatch Thread.
     */
    private static <T> T callOnEdt(Supplier<T> action) {
        if (SwingUtilities.isEventDispatchThread()) {
            return action.get();
        }
        try {
            AtomicReference<T> result = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> result.set(action.get()));
            return result.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("EDT operation was interrupted", ex);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IllegalStateException("EDT operation failed", cause);
        }
    }

    /**
     * Makes absolute paths below the project root relative. Paths outside the
     * project are intentionally left unchanged for now; see {@code todo.md}.
     *
     * @param text text to sanitize
     * @param projectRoot target project root
     * @return sanitized text
     */
    static String sanitize(String text, FileObject projectRoot) {
        if (text == null || text.isEmpty()) {
            return text == null ? "" : text;
        }
        String result = text;
        for (String root : projectRootVariants(projectRoot)) {
            result = replaceProjectRoot(result, root);
        }
        return result;
    }

    private static String replaceProjectRoot(String text, String root) {
        String quotedRoot = Pattern.quote(root);
        String withoutRootAndSeparator = text.replaceAll(quotedRoot + "[\\\\/]", "");
        return withoutRootAndSeparator.replaceAll(
                quotedRoot + "(?![\\p{L}\\p{N}_.-])", ".");
    }

    private static Set<String> projectRootVariants(FileObject projectRoot) {
        Set<String> variants = new LinkedHashSet<>();
        if (projectRoot == null) {
            return variants;
        }
        addRootVariant(variants, projectRoot.getPath());
        try {
            if (projectRoot.getFileSystem() == null) {
                return variants;
            }
            File file = FileUtil.toFile(projectRoot);
            if (file != null) {
                addRootVariant(variants, file.getPath());
                addRootVariant(variants, file.getCanonicalPath());
            }
        } catch (IOException | RuntimeException | AssertionError ignored) {
            // The FileObject path is still sufficient for sanitization.
        }
        return variants;
    }

    private static void addRootVariant(Set<String> variants, String path) {
        if (path == null || path.isBlank()) {
            return;
        }
        String normalized = path.replace('\\', '/');
        while (normalized.length() > 1 && normalized.endsWith("/")
                && !normalized.matches("^[A-Za-z]:/$")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.equals("/") || normalized.matches("^[A-Za-z]:/$")) {
            return;
        }
        variants.add(normalized);
        variants.add(normalized.replace('/', '\\'));
    }

    /**
     * Returns at most the last 4 KB of UTF-8 output without splitting a UTF-8
     * character at the truncation boundary.
     *
     * @param output output to limit
     * @return bounded output
     */
    static String limitOutput(String output) {
        if (output == null || output.isEmpty()) {
            return "";
        }
        byte[] bytes = output.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= OUTPUT_LIMIT_BYTES) {
            return output;
        }
        int start = bytes.length - OUTPUT_LIMIT_BYTES;
        while (start > 0 && (bytes[start] & 0xC0) == 0x80) {
            start--;
        }
        return new String(bytes, start, bytes.length - start, StandardCharsets.UTF_8);
    }

    enum Status {
        SUCCESS,
        FAILED,
        ERROR,
        TIMEOUT,
        UNSUPPORTED
    }

    record BuildResult(Status status, String output, boolean outputAvailable, String error) {

    }

    /**
     * Captures text inserted into NetBeans Output Window documents during a
     * build. Output tabs can be created or replaced while a build runs, so
     * documents are rediscovered when the result is read.
     */
    private static final class OutputCapture implements AutoCloseable {

        private final List<DocumentCapture> captures = new ArrayList<>();
        private volatile boolean available;

        private OutputCapture(List<DocumentCapture> captures) {
            this.captures.addAll(captures);
            this.available = !captures.isEmpty();
        }

        private static OutputCapture open() {
            try {
                return callOnEdt(OutputCapture::openOnEdt);
            } catch (RuntimeException ex) {
                return new OutputCapture(List.of());
            }
        }

        private static OutputCapture openOnEdt() {
            List<DocumentCapture> result = new ArrayList<>();
            for (Document document : findOutputDocuments()) {
                result.add(new DocumentCapture(document, false));
            }
            return new OutputCapture(result);
        }

        private static List<Document> findOutputDocuments() {
            Set<Document> documents = new LinkedHashSet<>();
            try {
                WindowManager manager = WindowManager.getDefault();
                if (manager != null) {
                    TopComponent component = manager.findTopComponent(OUTPUT_COMPONENT_ID);
                    findDocuments(component, documents);
                }
            } catch (RuntimeException ex) {
                // Output capture is optional; keep documents found so far.
            }
            return new ArrayList<>(documents);
        }

        private static void findDocuments(Component component, Set<Document> documents) {
            if (component == null) {
                return;
            }
            if (component instanceof JTextComponent textComponent) {
                Document document = textComponent.getDocument();
                if (document != null) {
                    documents.add(document);
                }
            }
            if (component instanceof Container container) {
                for (Component child : container.getComponents()) {
                    findDocuments(child, documents);
                }
            }
        }

        private DocumentCapture findCapture(Document document) {
            for (DocumentCapture capture : captures) {
                if (capture.document == document) {
                    return capture;
                }
            }
            return null;
        }

        private boolean isAvailable() {
            return available;
        }

        private String text() {
            try {
                return callOnEdt(this::readTextOnEdt);
            } catch (RuntimeException ex) {
                return insertedText();
            }
        }

        private String readTextOnEdt() {
            List<Document> documents = findOutputDocuments();
            List<DocumentCapture> current = new ArrayList<>();
            for (Document document : documents) {
                DocumentCapture capture = findCapture(document);
                if (capture == null) {
                    capture = new DocumentCapture(document, true);
                    captures.add(capture);
                }
                current.add(capture);
            }
            if (current.isEmpty()) {
                String inserted = insertedText();
                available = !inserted.isEmpty();
                return inserted;
            }
            available = !current.isEmpty();

            String bestText = "";
            int bestScore = -1;
            for (DocumentCapture capture : current) {
                String text = capture.readText();
                int score = capture.newDocument ? 2
                        : (!text.isEmpty() || capture.removed ? 1 : 0);
                if (score > bestScore
                        || (score == bestScore && text.length() > bestText.length())) {
                    bestText = text;
                    bestScore = score;
                }
            }
            return bestText;
        }

        private String insertedText() {
            StringBuilder fallback = new StringBuilder();
            for (DocumentCapture capture : captures) {
                synchronized (capture.inserted) {
                    fallback.append(capture.inserted);
                }
            }
            return fallback.toString();
        }

        @Override
        public void close() {
            if (captures.isEmpty()) {
                return;
            }
            try {
                callOnEdt(() -> {
                    for (DocumentCapture capture : captures) {
                        capture.closeOnEdt();
                    }
                    return null;
                });
            } catch (RuntimeException ignored) {
                // The document may already be disposed.
            }
        }

        private static final class DocumentCapture {

            private final Document document;
            private final int initialLength;
            private final boolean newDocument;
            private final StringBuilder inserted = new StringBuilder();
            private final DocumentListener listener;
            private volatile boolean removed;

            private DocumentCapture(Document document, boolean newDocument) {
                this.document = document;
                this.newDocument = newDocument;
                this.initialLength = newDocument ? 0 : document.getLength();
                this.removed = newDocument;
                this.listener = new DocumentListener() {
                    @Override
                    public void insertUpdate(DocumentEvent event) {
                        try {
                            String text = event.getDocument().getText(event.getOffset(), event.getLength());
                            synchronized (inserted) {
                                inserted.append(text);
                            }
                        } catch (BadLocationException ignored) {
                            // The final document read below is the fallback.
                        }
                    }

                    @Override
                    public void removeUpdate(DocumentEvent event) {
                        removed = true;
                    }

                    @Override
                    public void changedUpdate(DocumentEvent event) {
                        // Plain text documents do not need attribute changes.
                    }
                };
                document.addDocumentListener(listener);
            }

            private String readText() {
                try {
                    String current = document.getText(0, document.getLength());
                    if (removed || current.length() < initialLength) {
                        return current;
                    }
                    if (current.length() > initialLength) {
                        return current.substring(initialLength);
                    }
                } catch (BadLocationException ignored) {
                    // Use the listener buffer below.
                }
                synchronized (inserted) {
                    return inserted.toString();
                }
            }

            private void closeOnEdt() {
                try {
                    document.removeDocumentListener(listener);
                } catch (RuntimeException ignored) {
                    // The document may already be disposed.
                }
            }
        }
    }
}
