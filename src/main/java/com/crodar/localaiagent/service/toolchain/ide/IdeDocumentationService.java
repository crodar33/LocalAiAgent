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
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.JTextComponent;
import org.netbeans.modules.parsing.api.Source;

import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;
import org.openide.util.Lookup;

/**
 * Language-neutral completion hints and symbol documentation supplied by
 * NetBeans editor and CSL APIs.
 *
 * <p>Completion providers are selected from the source document's MIME lookup;
 * symbol documentation comes from the project's language-neutral CSL index.
 * Optional NetBeans APIs are accessed through {@link IdeReflection}, so the
 * module can be compiled without those APIs on its compile classpath. The NBM
 * declares the corresponding runtime module dependencies.</p>
 *
 * @author Danil
 */
public final class IdeDocumentationService {

    private static final int MAX_DOCUMENTATION_LENGTH = 4000;
    private static final int MAX_COMPLETION_TEXT_LENGTH = 1000;

    private static final String MIME_LOOKUP_CLASS =
            "org.netbeans.modules.editor.mimelookup.MimeLookup";
    private static final String COMPLETION_PROVIDER_CLASS =
            "org.netbeans.spi.editor.completion.CompletionProvider";
    private static final String COMPLETION_RESULT_CLASS =
            "org.netbeans.spi.editor.completion.CompletionResult";
    private static final String COMPLETION_ITEM_CLASS =
            "org.netbeans.spi.editor.completion.CompletionItem";
    private static final String CSL_INDEX_CLASS =
            "org.netbeans.modules.csl.api.CslIndex";
    private static final String CSL_ELEMENT_CLASS =
            "org.netbeans.modules.csl.api.Element";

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
        int itemLimit = maxItems > 0 ? maxItems : 50;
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

        int offset;
        try {
            offset = offsetForPosition(document, line, column);
            if (offset < 0) {
                return "The requested source position is outside the document";
            }
        } catch (BadLocationException ex) {
            return "The IDE document could not be read at the requested position";
        }
        setCompletionPosition(document, openDocument.editor(), offset);

        try {
            return queryCompletion(project, file, document, offset, line, column, itemLimit);
        } catch (RuntimeException | LinkageError ex) {
            return "IDE completion providers are unavailable for this file";
        } catch (Exception ex) {
            return "IDE completion providers could not be queried";
        }
    }

    private static String queryCompletion(
            RegisteredProject project, FileObject file, Document document,
            int offset, int line, int column, int itemLimit) throws Exception {
        Lookup lookup = mimeLookup(document);
        if (lookup == null) {
            lookup = Lookup.getDefault();
        }
        if (lookup == null) {
            return "IDE completion providers are unavailable for this file";
        }

        Class<?> providerType = IdeReflection.load(COMPLETION_PROVIDER_CLASS);
        Class<?> resultType = IdeReflection.load(COMPLETION_RESULT_CLASS);
        Class<?> itemType = IdeReflection.load(COMPLETION_ITEM_CLASS);
        Collection<?> providers = lookup.lookupAll(providerType);

        List<Object> matches = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int providersQueried = 0;
        int failures = 0;
        boolean truncated = false;
        for (Object provider : providers) {
            if (provider == null) {
                continue;
            }
            providersQueried++;
            try {
                Object result = resultType.getConstructor(Document.class, int.class)
                        .newInstance(document, offset);
                IdeReflection.invoke(providerType, provider, "provideCompletionTasks", document, result);
                Object itemsValue = IdeReflection.invoke(resultType, result, "items");
                if (!(itemsValue instanceof Iterable<?> items)) {
                    continue;
                }
                for (Object value : items) {
                    if (!itemType.isInstance(value)) {
                        continue;
                    }
                    if (!seen.add(completionKey(itemType, value))) {
                        continue;
                    }
                    if (matches.size() >= itemLimit) {
                        truncated = true;
                        break;
                    }
                    matches.add(value);
                }
            } catch (Exception | LinkageError ex) {
                failures++;
            }
            if (truncated) {
                break;
            }
        }

        StringBuilder text = new StringBuilder();
        if (project != null) {
            text.append("Project: ").append(project.safeName()).append('\n');
        }
        text.append("File: ").append(IdeFileSupport.displayPath(
                project == null ? file.getParent() : project.projectRoot(), file)).append('\n');
        text.append("Position: ").append(line).append(':').append(column).append('\n');
        text.append("IDE completion providers queried: ").append(providersQueried).append('\n');
        if (matches.isEmpty()) {
            text.append("No IDE completion hints are available at ").append(line).append(':')
                    .append(column).append(".");
            if (failures > 0) {
                text.append(" Some completion providers could not be queried.");
            }
            return text.toString();
        }
        text.append("Completion hints: ").append(matches.size()).append('\n');
        for (int i = 0; i < matches.size(); i++) {
            try {
                text.append(formatCompletion(itemType, matches.get(i), i + 1)).append('\n');
            } catch (RuntimeException ex) {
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

    private static Lookup mimeLookup(Document document) {
        try {
            Class<?> type = IdeReflection.load(MIME_LOOKUP_CLASS);
            Object value = IdeReflection.invokeStatic(type, "getLookup", document);
            return value instanceof Lookup lookup ? lookup : null;
        } catch (Exception | LinkageError ex) {
            return null;
        }
    }

    private static String completionKey(Class<?> itemType, Object item) {
        String display = textValue(invokeGetter(itemType, item, "getDisplayName"));
        String insertion = textValue(invokeGetter(itemType, item, "getText"));
        return display + '\n' + insertion;
    }

    private static String formatCompletion(Class<?> itemType, Object item, int index) {
        String name = firstText(
                textValue(invokeGetter(itemType, item, "getDisplayName")),
                textValue(invokeGetter(itemType, item, "getText")),
                textValue(invokeGetter(itemType, item, "getPopupText")));
        StringBuilder text = new StringBuilder();
        text.append("Result ").append(index).append('\n');
        text.append("Name: ").append(name).append('\n');
        String insertion = textValue(invokeGetter(itemType, item, "getText"));
        if (insertion != null && !insertion.isBlank()) {
            text.append("Insert: ").append(abbreviate(insertion, MAX_COMPLETION_TEXT_LENGTH)).append('\n');
        }
        String tooltip = textValue(invokeGetter(itemType, item, "getTooltipText"));
        if (tooltip != null && !tooltip.isBlank()) {
            text.append("Tooltip: ").append(abbreviate(tooltip, MAX_DOCUMENTATION_LENGTH)).append('\n');
        }
        String documentation = documentationText(invokeGetter(itemType, item, "getDocumentation"));
        if (documentation == null || documentation.isBlank()) {
            text.append("Documentation: unavailable\n");
        } else {
            text.append("Documentation: ")
                    .append(abbreviate(documentation, MAX_DOCUMENTATION_LENGTH)).append('\n');
        }
        return text.toString();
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

    /**
     * Finds symbol documentation through the language-neutral NetBeans CSL index.
     *
     * @param project selected registered project
     * @param symbol symbol or class name
     * @param maxResults maximum number of elements
     * @param skippable predicate for entries excluded by access filters
     * @return formatted documentation, or an explicit unavailable message
     */
    public String symbolDocumentation(
            RegisteredProject project, String symbol, int maxResults,
            Predicate<FileObject> skippable) {
        if (project == null || symbol == null || symbol.isBlank()) {
            return "Project and symbol are required for IDE documentation";
        }
        int resultLimit = maxResults > 0 ? maxResults : 50;
        Predicate<FileObject> skip = skippable == null ? file -> false : skippable;
        try {
            Class<?> indexType = IdeReflection.load(CSL_INDEX_CLASS);
            Class<?> elementType = IdeReflection.load(CSL_ELEMENT_CLASS);
            Object index = IdeReflection.invokeStatic(indexType, "get", project.project());
            if (index == null) {
                return "The IDE symbol index is unavailable for this project";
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
                try {
                    Object value = IdeReflection.invoke(indexType, index, "getElementsByName", query);
                    if (!(value instanceof Iterable<?> elements)) {
                        continue;
                    }
                    for (Object item : elements) {
                        if (!elementType.isInstance(item)) {
                            continue;
                        }
                        DocumentedSymbol candidate = toSymbol(project, elementType, item, skip);
                        if (candidate == null || !matchesSymbol(candidate, symbol, simpleName)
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

            StringBuilder text = new StringBuilder();
            text.append("Project: ").append(project.safeName()).append('\n');
            text.append("Symbol: ").append(symbol).append('\n');
            if (matches.isEmpty()) {
                text.append("No IDE symbol documentation found.");
                if (failures > 0) {
                    text.append(" The CSL index could not be queried completely.");
                }
                return text.toString();
            }
            text.append("Documentation results: ").append(matches.size()).append('\n');
            for (int i = 0; i < matches.size(); i++) {
                text.append(formatSymbol(matches.get(i), i + 1)).append('\n');
            }
            if (truncated) {
                text.append("Result list truncated.\n");
            }
            if (failures > 0) {
                text.append("The CSL index could not be queried completely.");
            }
            return text.toString();
        } catch (RuntimeException | LinkageError ex) {
            return "The IDE symbol index is unavailable for this project";
        } catch (Exception ex) {
            return "The IDE symbol index could not be queried";
        }
    }

    private static OpenDocument openDocument(FileObject file) throws Exception {
        DataObject dataObject = DataObject.find(file);
        JTextComponent editor = null;
        try {
            Class<?> editorCookieType = IdeReflection.load("org.openide.cookies.EditorCookie");
            Object cookie = dataObject.getLookup().lookup(editorCookieType);
            if (cookie != null) {
                Object component = invokeGetter(editorCookieType, cookie, "getEditor");
                if (component instanceof JTextComponent textComponent) {
                    editor = textComponent;
                }
            }
        } catch (Exception | LinkageError ex) {
            // A source-created document can still be queried without an editor.
        }
        Document document = editor != null ? editor.getDocument()
                : dataObject.getLookup().lookup(Document.class);
        if (document == null) {
            Source source = Source.create(file);
            if (source != null) {
                document = source.getDocument(true);
            }
        }
        return new OpenDocument(editor, document);
    }

    private static void setCompletionPosition(Document document, JTextComponent editor, int offset) {
        if (editor != null) {
            editor.setCaretPosition(offset);
        }
        // Source-created documents have no JTextComponent caret. These properties
        // let completion tasks which use an explicit offset find the position.
        document.putProperty("completionOffset", offset);
        document.putProperty("caretPosition", offset);
        document.putProperty("org.netbeans.modules.editor.completion.offset", offset);
    }

    private static DocumentedSymbol toSymbol(
            RegisteredProject project, Class<?> elementType, Object element, Predicate<FileObject> skip) {
        String name = textValue(invokeGetter(elementType, element, "getSimpleName"));
        if (name == null || name.isBlank()) {
            name = textValue(invokeGetter(elementType, element, "getName"));
        }
        if (name == null || name.isBlank()) {
            return null;
        }
        Object sourceValue = invokeGetter(elementType, element, "getSourceFile");
        FileObject source = sourceValue instanceof FileObject file ? file : null;
        if (source != null && skip.test(source)) {
            return null;
        }
        String sourcePath = sourcePath(project, source);
        String qualifiedName = textValue(invokeGetter(elementType, element, "getQualifiedName"));
        String kind = textValue(invokeGetter(elementType, element, "getKind"));
        String documentation = textValue(invokeGetter(elementType, element, "getJavadoc"));
        String key = name + '\n' + qualifiedName + '\n' + kind + '\n' + sourcePath;
        return new DocumentedSymbol(name, qualifiedName, kind, documentation, sourcePath, key);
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
        if (symbol.documentation() == null || symbol.documentation().isBlank()) {
            text.append("Documentation: unavailable\n");
        } else {
            text.append("Documentation: ")
                    .append(abbreviate(symbol.documentation(), MAX_DOCUMENTATION_LENGTH)).append('\n');
        }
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

    private record OpenDocument(JTextComponent editor, Document document) {

    }

    private record DocumentedSymbol(
            String name, String qualifiedName, String kind, String documentation,
            String source, String key) {

    }
}
