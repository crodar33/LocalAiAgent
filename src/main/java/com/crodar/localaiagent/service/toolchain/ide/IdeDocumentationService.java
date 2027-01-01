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
package com.crodar.localaiagent.service.toolchain.ide;

import com.crodar.localaiagent.service.projects.RegisteredProject;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.function.Predicate;
import javax.swing.JEditorPane;
import javax.swing.JToolTip;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.EditorKit;
import javax.swing.text.JTextComponent;
import org.netbeans.api.java.source.CompilationController;
import org.netbeans.api.java.source.JavaSource;
import org.netbeans.api.java.source.Task;
import org.netbeans.modules.parsing.api.Source;

import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;
import org.openide.util.Lookup;

/**
 * Language-neutral completion hints and symbol information supplied by
 * NetBeans editor and Jumpto APIs.
 *
 * <p>Completion providers are selected from the source document's MIME lookup;
 * symbol information comes from registered Jumpto symbol and type providers.
 * Optional NetBeans APIs are accessed through {@link IdeReflection}, so the
 * module can be compiled without those APIs on its compile classpath. The NBM
 * declares the corresponding runtime module dependencies.</p>
 *
 * @author Danil
 */
public final class IdeDocumentationService {

    private static final int MAX_DOCUMENTATION_LENGTH = 180;
    private static final int MAX_TOOLTIP_LENGTH = 120;
    private static final int MAX_COMPLETION_TEXT_LENGTH = 200;

    private static final String MIME_LOOKUP_CLASS =
            "org.netbeans.api.editor.mimelookup.MimeLookup";
    private static final String COMPLETION_PROVIDER_CLASS =
            "org.netbeans.spi.editor.completion.CompletionProvider";
    private static final String COMPLETION_TASK_CLASS =
            "org.netbeans.spi.editor.completion.CompletionTask";
    private static final String COMPLETION_RESULT_SET_CLASS =
            "org.netbeans.spi.editor.completion.CompletionResultSet";
    private static final String COMPLETION_ITEM_CLASS =
            "org.netbeans.spi.editor.completion.CompletionItem";
    private static final String COMPLETION_DOCUMENTATION_CLASS =
            "org.netbeans.spi.editor.completion.CompletionDocumentation";
    private static final String COMPLETION_IMPL_CLASS =
            "org.netbeans.modules.editor.completion.CompletionImpl";
    private static final String COMPLETION_RESULT_SET_IMPL_CLASS =
            "org.netbeans.modules.editor.completion.CompletionResultSetImpl";
    private static final String DOCUMENT_UTILITIES_CLASS =
            "org.netbeans.lib.editor.util.swing.DocumentUtilities";
    private static final String TOKEN_HIERARCHY_CLASS =
            "org.netbeans.api.lexer.TokenHierarchy";
    private static final String TOKEN_SEQUENCE_CLASS =
            "org.netbeans.api.lexer.TokenSequence";
    private static final String LANGUAGE_PATH_CLASS =
            "org.netbeans.api.lexer.LanguagePath";
    private static final String SYMBOL_PROVIDER_CLASS =
            "org.netbeans.spi.jumpto.symbol.SymbolProvider";
    private static final String SYMBOL_DESCRIPTOR_CLASS =
            "org.netbeans.spi.jumpto.symbol.SymbolDescriptor";
    private static final String SYMBOL_ACCESSOR_CLASS =
            "org.netbeans.modules.jumpto.symbol.SymbolProviderAccessor";
    private static final String TYPE_PROVIDER_CLASS =
            "org.netbeans.spi.jumpto.type.TypeProvider";
    private static final String TYPE_DESCRIPTOR_CLASS =
            "org.netbeans.spi.jumpto.type.TypeDescriptor";
    private static final String TYPE_ACCESSOR_CLASS =
            "org.netbeans.modules.jumpto.type.TypeProviderAccessor";
    private static final String SEARCH_TYPE_CLASS =
            "org.netbeans.spi.jumpto.type.SearchType";

    /**
     * Returns completion hints and their available documentation at a position.
     *
     * @param project owning registered project, or {@code null} for a granted
     * file outside a registered project
     * @param file source file
     * @param line 1-based line
     * @param column 1-based column
     * @param maxItems maximum number of hints
     * @param skippable predicate for entries excluded by access filters
     * @return formatted hints, or an explicit unavailable message
     */
    public String completionAt(
            RegisteredProject project, FileObject file, int line, int column, int maxItems,
            Predicate<FileObject> skippable) {
        if (file == null) {
            return "A source file is required for IDE completion";
        }
        if (line < 1 || column < 1) {
            return "Invalid source position: line and column must be at least 1";
        }
        int itemLimit = maxItems > 0 ? maxItems : 20;
        OpenDocument openDocument;
        try {
            openDocument = openDocument(file);
        } catch (Exception | LinkageError ex) {
            return "The IDE document could not be opened for this file";
        }
        Document document = openDocument.document();
        if (document == null) {
            return "The IDE document is unavailable for this file";
        }
        initializeJavaSource(file, document);

        int offset;
        try {
            offset = offsetForPosition(document, line, column);
            if (offset < 0) {
                return "The requested source position is outside the document";
            }
        } catch (BadLocationException ex) {
            return "The IDE document could not be read at the requested position";
        }

        try {
            return queryCompletion(project, file, document, openDocument.editor(),
                    offset, line, column, itemLimit);
        } catch (RuntimeException | LinkageError ex) {
            return "IDE completion providers are unavailable for this file: "
                    + failureType(ex);
        } catch (Exception ex) {
            return "IDE completion providers could not be queried: "
                    + failureType(ex);
        }
    }

    private static String queryCompletion(
            RegisteredProject project, FileObject file, Document document, JTextComponent editor,
            int offset, int line, int column, int itemLimit) throws Exception {
        return queryCompletionInternal(project, file, document, editor,
                offset, line, column, itemLimit);
    }

    private static String queryCompletionInternal(
            RegisteredProject project, FileObject file, Document document, JTextComponent editor,
            int offset, int line, int column, int itemLimit) throws Exception {
        MimeContext mimeContext = mimeContext(document, offset, file);
        JTextComponent completionEditor = callOnEdt(() -> {
            JTextComponent component = editor;
            if (component == null) {
                component = createFallbackEditor(document, file, mimeContext.mimeType());
            }
            setCompletionPosition(component, offset);
            return component;
        });

        Lookup defaultLookup = Lookup.getDefault();
        StringBuilder text = new StringBuilder();
        if (project != null) {
            text.append("Project: ").append(project.safeName()).append('\n');
        }
        text.append("File: ").append(IdeFileSupport.displayPath(
                project == null ? file.getParent() : project.projectRoot(), file)).append('\n');
        text.append("Position: ").append(line).append(':').append(column).append('\n');
        text.append("MIME type: ")
                .append(mimeContext.mimeType() == null ? "unavailable" : mimeContext.mimeType())
                .append('\n');
        text.append("MIME type source: ").append(mimeContext.source()).append('\n');
        text.append("MIME lookup: ")
                .append(mimeContext.lookup() == null ? "unavailable" : "resolved").append('\n');

        Class<?> mimeLookupType = null;
        try {
            mimeLookupType = IdeReflection.load(MIME_LOOKUP_CLASS);
        } catch (Exception | LinkageError ex) {
            // The default lookup can still be queried without MimeLookup.
        }
        Class<?> providerType;
        try {
            providerType = mimeLookupType == null
                    ? IdeReflection.load(COMPLETION_PROVIDER_CLASS)
                    : IdeReflection.load(COMPLETION_PROVIDER_CLASS, mimeLookupType);
        } catch (Exception | LinkageError ex) {
            text.append("Completion provider API is unavailable: ")
                    .append(ex.getClass().getSimpleName()).append('\n');
            return text.toString();
        }

        ProviderDiscovery discovery = discoverProviders(
                mimeContext.lookup(), defaultLookup, providerType);
        List<Object> providers = discovery.providers();
        text.append("Completion provider lookups: ")
                .append(mimeContext.lookup() == null
                        ? "default lookup only" : "MIME and default lookups")
                .append('\n');
        text.append("IDE completion providers registered: ").append(providers.size()).append('\n');
        if (!providers.isEmpty()) {
            text.append("Completion provider classes: ").append(providerClasses(providers)).append('\n');
        }
        if (discovery.lookupFailures() > 0) {
            text.append("Completion provider lookup failures: ")
                    .append(discovery.lookupFailures()).append('\n');
        }
        if (providers.isEmpty()) {
            text.append("IDE completion providers queried: 0\n");
            text.append("No IDE completion providers are registered for this file/MIME type; no provider was queried.");
            return text.toString();
        }

        Class<?> itemType;
        CompletionApi api;
        try {
            itemType = IdeReflection.load(COMPLETION_ITEM_CLASS, providerType);
            api = new CompletionApi(
                    IdeReflection.load(COMPLETION_TASK_CLASS, providerType),
                    IdeReflection.load(COMPLETION_RESULT_SET_CLASS, providerType),
                    IdeReflection.load(COMPLETION_RESULT_SET_IMPL_CLASS, providerType),
                    IdeReflection.load(COMPLETION_IMPL_CLASS, providerType),
                    IdeReflection.load(COMPLETION_DOCUMENTATION_CLASS, providerType),
                    providerType.getField("COMPLETION_QUERY_TYPE").getInt(null),
                    providerType.getField("DOCUMENTATION_QUERY_TYPE").getInt(null),
                    providerType.getField("TOOLTIP_QUERY_TYPE").getInt(null));
        } catch (Exception | LinkageError ex) {
            text.append("IDE completion providers queried: 0\n");
            text.append("Completion API is unavailable: ")
                    .append(ex.getClass().getSimpleName()).append('\n');
            return text.toString();
        }

        List<Object> matches = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int providersQueried = 0;
        int providersWithoutTask = 0;
        int emptyProviders = 0;
        int failures = 0;
        boolean truncated = false;
        List<String> providerDiagnostics = new ArrayList<>();
        for (Object provider : providers) {
            String providerName = provider.getClass().getName();
            Object task;
            try {
                // createTask takes a query type; the caret position is set above.
                task = callOnEdt(() -> IdeReflection.invoke(providerType, provider,
                        "createTask", api.completionQueryType(), completionEditor));
            } catch (Exception | LinkageError ex) {
                failures++;
                providerDiagnostics.add(providerName + ": task creation failed ("
                        + ex.getClass().getSimpleName() + ")");
                continue;
            }
            if (task == null) {
                providersWithoutTask++;
                providerDiagnostics.add(providerName + ": no task");
                continue;
            }
            providersQueried++;
            try {
                Object implementation = queryTask(api, task, api.completionQueryType());
                Object itemsValue = IdeReflection.invoke(
                        api.resultSetImplType(), implementation, "getItems");
                if (!(itemsValue instanceof Iterable<?> items)) {
                    failures++;
                    providerDiagnostics.add(providerName + ": invalid result set");
                    continue;
                }
                int providerItems = 0;
                for (Object value : items) {
                    if (!itemType.isInstance(value)) {
                        continue;
                    }
                    providerItems++;
                    if (!seen.add(completionKey(itemType, value))) {
                        continue;
                    }
                    if (matches.size() >= itemLimit) {
                        truncated = true;
                        break;
                    }
                    matches.add(value);
                }
                providerDiagnostics.add(providerName + ": queried, candidates=" + providerItems);
                if (providerItems == 0) {
                    emptyProviders++;
                }
            } catch (Exception | LinkageError ex) {
                failures++;
                providerDiagnostics.add(providerName + ": query failed ("
                        + ex.getClass().getSimpleName() + ")");
            }
            if (truncated) {
                break;
            }
        }

        text.append("IDE completion providers queried: ").append(providersQueried).append('\n');
        if (providersWithoutTask > 0) {
            text.append("Completion providers without a task at this position: ")
                    .append(providersWithoutTask).append('\n');
        }
        if (emptyProviders > 0) {
            text.append("Completion providers returning no candidates: ")
                    .append(emptyProviders).append('\n');
        }
        if (!providerDiagnostics.isEmpty()) {
            text.append("Completion provider diagnostics:\n");
            for (String diagnostic : providerDiagnostics) {
                text.append("  ").append(diagnostic).append('\n');
            }
        }
        if (matches.isEmpty()) {
            if (providersQueried == 0) {
                if (failures > 0) {
                    text.append("Completion providers are registered, but task creation or querying failed; no candidates were returned.");
                } else {
                    text.append("Completion providers are registered, but none created a task at this position; no candidates were requested.");
                }
            } else if (failures == 0) {
                text.append("Completion providers were queried, but returned no candidates at ")
                        .append(line).append(':').append(column).append('.');
            } else {
                text.append("No IDE completion hints are available at ")
                        .append(line).append(':').append(column)
                        .append(". Some completion providers could not be queried.");
            }
            return text.toString();
        }
        text.append("Completion hints: ").append(matches.size()).append('\n');
        for (int i = 0; i < matches.size(); i++) {
            try {
                text.append(formatCompletion(itemType, matches.get(i), i + 1, api)).append('\n');
            } catch (Exception | LinkageError ex) {
                text.append("Result ").append(i + 1).append(": unavailable\n");
            }
        }
        if (truncated) {
            text.append("Hint list truncated.\n");
        }
        if (failures > 0) {
            text.append("Some completion providers could not be queried.");
        }
        return text.toString();
    }

    static ProviderDiscovery discoverProviders(
            Lookup mimeLookup, Lookup defaultLookup, Class<?> providerType) {
        List<Object> providers = new ArrayList<>();
        int failures = addProviders(providers, mimeLookup, providerType);
        failures += addProviders(providers, defaultLookup, providerType);
        return new ProviderDiscovery(providers, failures);
    }

    private static int addProviders(
            List<Object> providers, Lookup lookup, Class<?> providerType) {
        if (lookup == null) {
            return 0;
        }
        try {
            Collection<?> found = lookup.lookupAll(providerType);
            if (found == null) {
                return 0;
            }
            for (Object provider : found) {
                if (provider == null || containsIdentity(providers, provider)) {
                    continue;
                }
                providers.add(provider);
            }
            return 0;
        } catch (RuntimeException | LinkageError ex) {
            return 1;
        }
    }

    private static boolean containsIdentity(List<Object> providers, Object candidate) {
        for (Object provider : providers) {
            if (provider == candidate) {
                return true;
            }
        }
        return false;
    }

    private static String providerClasses(List<Object> providers) {
        StringBuilder text = new StringBuilder();
        for (Object provider : providers) {
            if (!text.isEmpty()) {
                text.append(", ");
            }
            text.append(provider.getClass().getName());
        }
        return text.toString();
    }
    private static Object queryTask(
            CompletionApi api, Object task, int queryType) throws Exception {
        Object implementation = callOnEdt(() -> {
            Object completion = IdeReflection.invokeStatic(api.completionType(), "get");
            Object result = IdeReflection.invoke(api.completionType(), completion,
                    "createTestResultSet", task, queryType);
            Object resultSet = IdeReflection.invoke(
                    api.resultSetImplType(), result, "getResultSet");
            IdeReflection.invoke(api.taskType(), task, "query", resultSet);
            return result;
        });
        awaitFinished(api.resultSetImplType(), implementation);
        return implementation;
    }

    private static <T> T callOnEdt(Callable<T> callable) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return callable.call();
        }
        FutureTask<T> task = new FutureTask<>(callable);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    private static void awaitFinished(Class<?> resultSetImplType, Object implementation)
            throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (!Boolean.TRUE.equals(IdeReflection.invoke(
                resultSetImplType, implementation, "isFinished"))) {
            if (System.currentTimeMillis() >= deadline) {
                throw new IllegalStateException("Completion task did not finish");
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw ex;
            }
        }
    }

    private static MimeContext mimeContext(Document document, int offset, FileObject file) {
        String mimeType = usableMimeType(embeddedMimeType(document, offset));
        String source = "token hierarchy";
        if (mimeType == null) {
            mimeType = usableMimeType(fileMimeType(file));
            source = "file";
        }
        if (mimeType == null) {
            mimeType = usableMimeType(fallbackMimeType(file));
            source = "file extension";
        }
        if (mimeType == null) {
            mimeType = usableMimeType(documentMimeType(document));
            source = "document";
        }
        if (mimeType == null) {
            source = "unavailable";
        }
        return new MimeContext(mimeType, mimeLookup(mimeType), source);
    }

    private static String usableMimeType(String mimeType) {
        if (mimeType == null || mimeType.isBlank()
                || "text/plain".equalsIgnoreCase(mimeType)
                || "application/octet-stream".equalsIgnoreCase(mimeType)) {
            return null;
        }
        return mimeType;
    }

    private static Lookup mimeLookup(String mimeType) {
        if (mimeType == null || mimeType.isBlank()) {
            return null;
        }
        try {
            Class<?> type = IdeReflection.load(MIME_LOOKUP_CLASS);
            Object value = IdeReflection.invokeStatic(type, "getLookup", mimeType);
            return value instanceof Lookup lookup ? lookup : null;
        } catch (Exception | LinkageError ex) {
            return null;
        }
    }

    private static String embeddedMimeType(Document document, int offset) {
        try {
            Class<?> hierarchyType = IdeReflection.load(TOKEN_HIERARCHY_CLASS);
            Class<?> sequenceType = IdeReflection.load(TOKEN_SEQUENCE_CLASS, hierarchyType);
            Class<?> languagePathType = IdeReflection.load(LANGUAGE_PATH_CLASS, sequenceType);
            Object hierarchy = IdeReflection.invokeStatic(hierarchyType, "get", document);
            if (hierarchy == null) {
                return null;
            }
            Object sequences = IdeReflection.invoke(hierarchyType, hierarchy,
                    "embeddedTokenSequences", offset, true);
            if (!(sequences instanceof List<?> list) || list.isEmpty()) {
                return null;
            }
            Object sequence = list.get(list.size() - 1);
            if (sequence == null) {
                return null;
            }
            Object languagePath = IdeReflection.invoke(sequenceType, sequence, "languagePath");
            if (languagePath == null) {
                return null;
            }
            Object mimePath = IdeReflection.invoke(languagePathType, languagePath, "mimePath");
            return mimePath instanceof String value ? value : null;
        } catch (Exception | LinkageError ex) {
            return null;
        }
    }

    private static String documentMimeType(Document document) {
        try {
            Class<?> type = IdeReflection.load(DOCUMENT_UTILITIES_CLASS);
            Object value = IdeReflection.invokeStatic(type, "getMimeType", document);
            if (value instanceof String mimeType && !mimeType.isBlank()) {
                return mimeType;
            }
        } catch (Exception | LinkageError ex) {
            // Fall through to the document properties.
        }
        Object mimeType = document.getProperty("mimeType");
        if (mimeType instanceof String value && !value.isBlank()) {
            return value;
        }
        Object kit = document.getProperty("EditorKit");
        if (kit instanceof EditorKit editorKit && editorKit.getContentType() != null) {
            return editorKit.getContentType();
        }
        return null;
    }

    private static String fileMimeType(FileObject file) {
        if (file == null) {
            return null;
        }
        try {
            Object value = IdeReflection.invoke(FileObject.class, file, "getMIMEType");
            if (value instanceof String mimeType && !mimeType.isBlank()) {
                return mimeType;
            }
        } catch (Exception | LinkageError ex) {
            // Try the DataObject editor kit below.
        }
        try {
            DataObject dataObject = DataObject.find(file);
            if (dataObject != null) {
                EditorKit kit = dataObject.getLookup().lookup(EditorKit.class);
                if (kit != null && kit.getContentType() != null) {
                    return kit.getContentType();
                }
            }
        } catch (Exception ex) {
            // A source file may not have a registered DataObject.
        }
        return null;
    }

    private static String fallbackMimeType(FileObject file) {
        if (file == null || file.getExt() == null) {
            return null;
        }
        return switch (file.getExt().toLowerCase(Locale.ROOT)) {
            case "java" -> "text/x-java";
            case "xml", "xsl", "xslt", "xsd", "dtd" -> "text/xml";
            case "html", "htm" -> "text/html";
            case "js" -> "text/x-javascript";
            case "css" -> "text/css";
            default -> null;
        };
    }
    private static String completionKey(Class<?> itemType, Object item) {
        String display = textValue(invokeGetter(itemType, item, "getSortText"));
        String insertion = textValue(invokeGetter(itemType, item, "getInsertPrefix"));
        if (insertion != null && !insertion.isBlank()) {
            return insertion;
        }
        return display + '\n' + String.valueOf(item);
    }

    private static String formatCompletion(
            Class<?> itemType, Object item, int index, CompletionApi api) throws Exception {
        String insertion = textValue(invokeGetter(itemType, item, "getInsertPrefix"));
        String name = firstText(
                insertion,
                textValue(invokeGetter(itemType, item, "getSortText")),
                String.valueOf(item));
        StringBuilder text = new StringBuilder();
        text.append("Result ").append(index).append('\n');
        text.append("Name: ").append(abbreviate(name, MAX_COMPLETION_TEXT_LENGTH)).append('\n');
        if (insertion != null && !insertion.isBlank() && !insertion.equals(name)) {
            text.append("Insert: ").append(abbreviate(insertion, MAX_COMPLETION_TEXT_LENGTH)).append('\n');
        }
        String tooltip = completionTooltip(itemType, item, api);
        String plainTooltip = plainText(tooltip);
        if (plainTooltip != null && !plainTooltip.isBlank()) {
            text.append("Tooltip: ").append(abbreviate(plainTooltip, MAX_TOOLTIP_LENGTH)).append('\n');
        }
        String documentation = completionDocumentation(itemType, item, api);
        String plainDocumentation = plainText(documentation);
        if (plainDocumentation != null && !plainDocumentation.isBlank()) {
            text.append("Documentation: ")
                    .append(abbreviate(plainDocumentation, MAX_DOCUMENTATION_LENGTH))
                    .append('\n');
        }
        return text.toString();
    }

    private static String completionDocumentation(
            Class<?> itemType, Object item, CompletionApi api) throws Exception {
        Object task = invokeGetter(itemType, item, "createDocumentationTask");
        if (task == null) {
            return null;
        }
        Object implementation = queryTask(api, task, api.documentationQueryType());
        Object documentation = IdeReflection.invoke(
                api.resultSetImplType(), implementation, "getDocumentation");
        if (documentation == null) {
            return null;
        }
        return documentationText(IdeReflection.invoke(
                api.documentationType(), documentation, "getText"));
    }

    private static String completionTooltip(
            Class<?> itemType, Object item, CompletionApi api) throws Exception {
        Object task = invokeGetter(itemType, item, "createToolTipTask");
        if (task == null) {
            return null;
        }
        Object implementation = queryTask(api, task, api.tooltipQueryType());
        Object tooltip = IdeReflection.invoke(
                api.resultSetImplType(), implementation, "getToolTip");
        return tooltip instanceof JToolTip tip ? tip.getTipText() : null;
    }

    private static Object invokeGetter(Class<?> type, Object target, String name) {
        try {
            return IdeReflection.invoke(type, target, name);
        } catch (Exception | LinkageError ex) {
            return null;
        }
    }

    private static String textValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    static String plainText(String value) {
        if (value == null) {
            return null;
        }
        String text = value.replaceAll("(?s)<[^>]*>", " ");
        text = text.replaceAll("(?i)&#x200b;", "")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&");
        return text.replaceAll("\\s+", " ").trim();
    }

    private static String failureType(Throwable failure) {
        Throwable current = failure;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getClass().getName();
    }

    private static String documentationText(Object documentation) {
        if (documentation == null) {
            return null;
        }
        if (documentation instanceof Document document) {
            try {
                return document.getText(0, document.getLength());
            } catch (BadLocationException ex) {
                return null;
            }
        }
        return documentation instanceof CharSequence sequence
                ? sequence.toString() : String.valueOf(documentation);
    }

    record ProviderDiscovery(List<Object> providers, int lookupFailures) {

    }

    private record MimeContext(String mimeType, Lookup lookup, String source) {

    }

    private record CompletionApi(
            Class<?> taskType, Class<?> resultSetType, Class<?> resultSetImplType,
            Class<?> completionType, Class<?> documentationType,
            int completionQueryType, int documentationQueryType, int tooltipQueryType) {

    }

    /**
     * Finds symbol and type descriptors through NetBeans Jumpto providers.
     *
     * <p>CSL registers its symbol and type providers through these APIs in
     * NetBeans 32. The generic descriptors do not expose Javadoc text.</p>
     *
     * @param project selected registered project
     * @param symbol symbol or class name
     * @param maxResults maximum number of elements
     * @param skippable predicate for entries excluded by access filters
     * @return formatted symbol information, or an explicit unavailable message
     */
    public String symbolInfo(
            RegisteredProject project, String symbol, int maxResults,
            Predicate<FileObject> skippable) {
        if (project == null || symbol == null || symbol.isBlank()) {
            return "Project and symbol are required for IDE symbol information";
        }
        int resultLimit = maxResults > 0 ? maxResults : 50;
        Predicate<FileObject> skip = skippable == null ? file -> false : skippable;
        try {
            Class<?> symbolProviderType = IdeReflection.load(SYMBOL_PROVIDER_CLASS);
            Class<?> symbolDescriptorType = IdeReflection.load(SYMBOL_DESCRIPTOR_CLASS);
            Class<?> symbolAccessorType = IdeReflection.load(SYMBOL_ACCESSOR_CLASS, symbolProviderType);
            Class<?> typeProviderType = IdeReflection.load(TYPE_PROVIDER_CLASS);
            Class<?> typeDescriptorType = IdeReflection.load(TYPE_DESCRIPTOR_CLASS);
            Class<?> typeAccessorType = IdeReflection.load(TYPE_ACCESSOR_CLASS, typeProviderType);
            Class<?> searchTypeType = IdeReflection.load(SEARCH_TYPE_CLASS);
            Object exactSearch = searchTypeType.getField("EXACT_NAME").get(null);
            Object symbolAccessor = symbolAccessorType.getField("DEFAULT").get(null);
            Object typeAccessor = typeAccessorType.getField("DEFAULT").get(null);
            if (symbolAccessor == null || typeAccessor == null) {
                return "The IDE symbol search accessors are unavailable";
            }
            Lookup lookup = Lookup.getDefault();
            if (lookup == null) {
                return "The IDE symbol search is unavailable for this project";
            }
            Collection<?> symbolProviders = lookup.lookupAll(symbolProviderType);
            Collection<?> typeProviders = lookup.lookupAll(typeProviderType);
            if ((symbolProviders == null || symbolProviders.isEmpty())
                    && (typeProviders == null || typeProviders.isEmpty())) {
                return "No IDE symbol search providers are available";
            }
            List<DocumentedSymbol> matches = new ArrayList<>();
            Set<String> seen = new LinkedHashSet<>();
            Set<String> queries = new LinkedHashSet<>();
            queries.add(symbol);
            String simpleName = simpleName(symbol);
            if (!simpleName.equals(symbol)) {
                queries.add(simpleName);
            }
            boolean truncated = false;
            int failures = 0;
            for (String query : queries) {
                QueryOutcome symbolOutcome = queryProviders(
                        symbolProviderType, symbolDescriptorType, symbolAccessorType,
                        symbolAccessor, exactSearch, project, query, symbolProviders,
                        "computeSymbolNames", true, matches, seen, skip, resultLimit);
                failures += symbolOutcome.failures();
                truncated |= symbolOutcome.truncated();
                if (!truncated) {
                    QueryOutcome typeOutcome = queryProviders(
                            typeProviderType, typeDescriptorType, typeAccessorType,
                            typeAccessor, exactSearch, project, query, typeProviders,
                            "computeTypeNames", false, matches, seen, skip, resultLimit);
                    failures += typeOutcome.failures();
                    truncated |= typeOutcome.truncated();
                }
                if (truncated) {
                    break;
                }
            }

            StringBuilder text = new StringBuilder();
            text.append("Project: ").append(project.safeName()).append('\n');
            text.append("Symbol: ").append(symbol).append('\n');
            if (matches.isEmpty()) {
                text.append("No IDE symbol information found.");
                if (failures > 0) {
                    text.append(" Some IDE symbol providers could not be queried.");
                }
                return text.toString();
            }
            text.append("Symbol results: ").append(matches.size()).append('\n');
            for (int i = 0; i < matches.size(); i++) {
                text.append(formatSymbol(matches.get(i), i + 1)).append('\n');
            }
            if (truncated) {
                text.append("Result list truncated.\n");
            }
            if (failures > 0) {
                text.append("Some IDE symbol providers could not be queried.");
            }
            return text.toString();
        } catch (RuntimeException | LinkageError ex) {
            return "The IDE symbol search is unavailable for this project";
        } catch (Exception ex) {
            return "The IDE symbol search could not be queried";
        }
    }

    private static QueryOutcome queryProviders(
            Class<?> providerType, Class<?> descriptorType, Class<?> accessorType,
            Object accessor, Object searchType, RegisteredProject project, String query,
            Collection<?> providers, String computeMethod, boolean providerInResult,
            List<DocumentedSymbol> matches, Set<String> seen,
            Predicate<FileObject> skip, int resultLimit) {
        int failures = 0;
        boolean truncated = false;
        if (providers == null) {
            return new QueryOutcome(0, false);
        }
        for (Object provider : providers) {
            if (provider == null) {
                continue;
            }
            try {
                List<Object> descriptors = new ArrayList<>();
                String[] message = new String[1];
                Object context = IdeReflection.invoke(accessorType, accessor, "createContext",
                        project.project(), query, searchType);
                Object result = providerInResult
                        ? IdeReflection.invoke(accessorType, accessor, "createResult",
                                descriptors, message, context, provider)
                        : IdeReflection.invoke(accessorType, accessor, "createResult",
                                descriptors, message, context);
                IdeReflection.invoke(providerType, provider, computeMethod, context, result);
                for (Object item : descriptors) {
                    if (!descriptorType.isInstance(item)) {
                        continue;
                    }
                    DocumentedSymbol candidate = toSymbol(
                            project, descriptorType, item, skip, providerInResult);
                    if (candidate == null || !matchesSymbol(candidate, query, simpleName(query))
                            || !seen.add(candidate.key())) {
                        continue;
                    }
                    if (matches.size() >= resultLimit) {
                        truncated = true;
                        break;
                    }
                    matches.add(candidate);
                }
            } catch (Exception | LinkageError ex) {
                failures++;
            }
            if (truncated) {
                break;
            }
        }
        return new QueryOutcome(failures, truncated);
    }

    private static void initializeJavaSource(FileObject file, Document document) {
        if (file == null || document == null || !"java".equalsIgnoreCase(file.getExt())) {
            return;
        }
        try {
            JavaSource javaSource = JavaSource.forDocument(document);
            if (javaSource == null) {
                javaSource = JavaSource.forFileObject(file);
            }
            if (javaSource == null) {
                return;
            }
            javaSource.runUserActionTask((Task<CompilationController>) controller -> {
                controller.toPhase(JavaSource.Phase.RESOLVED);
            }, true);
        } catch (Exception | LinkageError ex) {
            // Completion providers can still use the current source document.
        }
    }

    private static OpenDocument openDocument(FileObject file) throws Exception {
        DataObject dataObject = DataObject.find(file);
        JTextComponent editor = null;
        Document document = null;
        try {
            Class<?> editorCookieType = IdeReflection.load("org.openide.cookies.EditorCookie");
            Object cookie = dataObject.getLookup().lookup(editorCookieType);
            if (cookie != null) {
                Object panes = invokeGetter(editorCookieType, cookie, "getOpenedPanes");
                if (panes != null && panes.getClass().isArray() && Array.getLength(panes) > 0) {
                    Object component = Array.get(panes, 0);
                    if (component instanceof JTextComponent textComponent) {
                        editor = textComponent;
                        document = textComponent.getDocument();
                    }
                }
                if (document == null) {
                    Object value = invokeGetter(editorCookieType, cookie, "getDocument");
                    if (value instanceof Document doc) {
                        document = doc;
                    }
                }
                if (document == null) {
                    Object value = invokeGetter(editorCookieType, cookie, "openDocument");
                    if (value instanceof Document doc) {
                        document = doc;
                    }
                }
            }
        } catch (Exception | LinkageError ex) {
            // A source-created document can still be queried without an editor.
        }
        if (document == null) {
            document = dataObject.getLookup().lookup(Document.class);
        }
        if (document == null) {
            Source source = Source.create(file);
            if (source != null) {
                document = source.getDocument(true);
            }
        }
        return new OpenDocument(editor, document);
    }

    private static void setCompletionPosition(JTextComponent editor, int offset) {
        if (editor != null) {
            editor.setCaretPosition(offset);
        }
    }

    static JTextComponent createFallbackEditor(
            Document document, FileObject file, String mimeType) {
        JEditorPane fallback = new JEditorPane();
        EditorKit kit = null;
        try {
            DataObject dataObject = DataObject.find(file);
            if (dataObject != null) {
                kit = dataObject.getLookup().lookup(EditorKit.class);
            }
        } catch (Exception ex) {
            // Use the document kit or MIME content type below.
        }
        if (kit == null && document.getProperty("EditorKit") instanceof EditorKit documentKit) {
            kit = documentKit;
        }
        if (kit != null) {
            fallback.setEditorKit(kit);
        } else if (mimeType != null) {
            try {
                fallback.setContentType(mimeType);
            } catch (RuntimeException ex) {
                // Keep the default kit if the language kit is not installed.
            }
        }
        fallback.setDocument(document);
        return fallback;
    }

    private static DocumentedSymbol toSymbol(
            RegisteredProject project, Class<?> descriptorType, Object descriptor,
            Predicate<FileObject> skip, boolean symbolDescriptor) {
        String name = textValue(invokeGetter(descriptorType, descriptor, "getSimpleName"));
        if (name == null || name.isBlank()) {
            name = textValue(invokeGetter(descriptorType, descriptor,
                    symbolDescriptor ? "getSymbolName" : "getTypeName"));
        }
        if (name == null || name.isBlank()) {
            return null;
        }
        Object sourceValue = invokeGetter(descriptorType, descriptor, "getFileObject");
        FileObject source = sourceValue instanceof FileObject file ? file : null;
        if (source != null && skip.test(source)) {
            return null;
        }
        String sourcePath = sourcePath(project, source);
        String context = textValue(invokeGetter(descriptorType, descriptor,
                symbolDescriptor ? "getOwnerName" : "getContextName"));
        if (!symbolDescriptor && (context == null || context.isBlank())) {
            context = textValue(invokeGetter(descriptorType, descriptor, "getOuterName"));
        }
        String qualifiedName = context == null || context.isBlank()
                ? name : context + '.' + name;
        // Jumpto descriptors do not expose a common kind or Javadoc text.
        String key = name + '\n' + qualifiedName + '\n' + sourcePath;
        return new DocumentedSymbol(name, qualifiedName, null, sourcePath, key);
    }

    private static String sourcePath(RegisteredProject project, FileObject source) {
        if (source == null) {
            return "unavailable";
        }
        String relative = FileUtil.getRelativePath(project.projectRoot(), source);
        // Never expose an absolute path for elements from external libraries.
        return relative == null ? "external" : relative;
    }

    private static boolean matchesSymbol(DocumentedSymbol candidate, String symbol, String simpleName) {
        String lowerSymbol = symbol.toLowerCase(Locale.ROOT);
        String lowerSimple = simpleName.toLowerCase(Locale.ROOT);
        String lowerName = candidate.name().toLowerCase(Locale.ROOT);
        String lowerQualified = candidate.qualifiedName() == null
                ? "" : candidate.qualifiedName().toLowerCase(Locale.ROOT);
        return lowerName.equals(lowerSymbol) || lowerName.equals(lowerSimple)
                || lowerQualified.equals(lowerSymbol);
    }

    private static String simpleName(String symbol) {
        int dot = symbol.lastIndexOf('.');
        return dot >= 0 && dot + 1 < symbol.length() ? symbol.substring(dot + 1) : symbol;
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "unnamed";
    }

    private static String formatSymbol(DocumentedSymbol symbol, int index) {
        StringBuilder text = new StringBuilder();
        text.append("Result ").append(index).append('\n');
        text.append("Name: ").append(symbol.name()).append('\n');
        if (symbol.qualifiedName() != null && !symbol.qualifiedName().isBlank()) {
            text.append("Qualified name: ").append(symbol.qualifiedName()).append('\n');
        }
        if (symbol.kind() != null && !symbol.kind().isBlank()) {
            text.append("Kind: ").append(symbol.kind()).append('\n');
        }
        text.append("Source: ").append(symbol.source()).append('\n');
        return text.toString();
    }

    private static String abbreviate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String singleLine = value.replace('\n', ' ').replace('\r', ' ');
        return singleLine.length() <= maxLength ? singleLine
                : singleLine.substring(0, maxLength) + "...";
    }

    /**
     * Converts a 1-based line/column position to a document offset.
     *
     * @param document editor document
     * @param line 1-based line
     * @param column 1-based column
     * @return document offset, or {@code -1} when the position is invalid
     * @throws BadLocationException if the document text cannot be read
     */
    static int offsetForPosition(Document document, int line, int column) throws BadLocationException {
        if (document == null || line < 1 || column < 1) {
            return -1;
        }
        String text = document.getText(0, document.getLength());
        int currentLine = 1;
        int currentColumn = 1;
        for (int offset = 0; offset <= text.length(); offset++) {
            if (currentLine == line && currentColumn == column) {
                return offset;
            }
            if (offset == text.length()) {
                break;
            }
            if (text.charAt(offset) == '\n') {
                currentLine++;
                currentColumn = 1;
            } else {
                currentColumn++;
            }
        }
        return -1;
    }

    private record QueryOutcome(int failures, boolean truncated) {

    }

    private record OpenDocument(JTextComponent editor, Document document) {

    }

    private record DocumentedSymbol(
            String name, String qualifiedName, String kind, String source, String key) {

    }
}
