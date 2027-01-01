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
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 * Retrieves Javadoc text from source artifacts without inventing documentation.
 *
 * <p>Project sources are read inside the registered project root. External
 * sources are limited to source resources, dependency source archives on the
 * class path, and the JDK source archive. Jumpto metadata does not provide
 * Javadoc, so this service deliberately uses a separate source-based path.</p>
 *
 * @author Danil
 */
public final class IdeJavadocService {

    private static final int MAX_PROJECT_SOURCE_FILES = 2000;
    private static final int MAX_DOCUMENTATION_LENGTH = 4000;
    private static final Pattern PACKAGE_PATTERN = Pattern.compile(
            "(?m)^\\s*package\\s+([A-Za-z_$][\\w$]*(?:\\.[A-Za-z_$][\\w$]*)*)\\s*;");
    private static final Pattern TYPE_PATTERN = Pattern.compile(
            "^(class|interface|enum|record)\\s+([A-Za-z_$][\\w$]*)");
    private static final Set<String> MODIFIERS = Set.of(
            "public", "protected", "private", "static", "final", "abstract",
            "synchronized", "native", "strictfp", "default", "transient",
            "volatile", "sealed");
    private static final Set<String> STATEMENT_STARTS = Set.of(
            "return", "throw", "new", "if", "for", "while", "switch", "catch",
            "try", "else", "do", "break", "continue", "yield");

    /**
     * Creates a source-based Javadoc service.
     */
    public IdeJavadocService() {
    }

    /**
     * Returns documentation attached to a symbol in an available source artifact.
     *
     * @param project selected registered project
     * @param symbol simple or fully qualified symbol/class name
     * @param maxResults maximum number of documentation results
     * @param skippable predicate for project entries excluded by access filters
     * @return formatted documentation, or an explicit unavailable message
     */
    public String javadoc(
            RegisteredProject project, String symbol, int maxResults,
            Predicate<FileObject> skippable) {
        if (project == null || symbol == null || symbol.isBlank()) {
            return "Project and symbol are required for IDE Javadoc lookup";
        }
        int resultLimit = maxResults > 0 ? maxResults : 50;
        Predicate<FileObject> skip = skippable == null ? file -> false : skippable;
        List<SourceDocumentation> matches = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        boolean sourceFound = false;
        try {
            sourceFound = collectProjectDocumentation(
                    project, symbol, resultLimit, skip, matches, seen);
            if (matches.size() < resultLimit) {
                sourceFound |= collectExternalDocumentation(
                        symbol, resultLimit, matches, seen);
            }
        } catch (RuntimeException ex) {
            return "IDE Javadoc lookup could not be completed";
        }

        StringBuilder text = new StringBuilder();
        text.append("Project: ").append(project.safeName()).append('\n');
        text.append("Symbol: ").append(symbol).append('\n');
        if (matches.isEmpty()) {
            if (sourceFound) {
                text.append("Source artifacts were found, but no Javadoc documentation is attached to this symbol.");
            } else {
                text.append("No Javadoc documentation is available in project sources, dependency source artifacts, or JDK source archives.");
            }
            return text.toString();
        }
        text.append("Documentation results: ").append(matches.size()).append('\n');
        for (int i = 0; i < matches.size(); i++) {
            SourceDocumentation match = matches.get(i);
            text.append("Result ").append(i + 1).append('\n');
            text.append("Name: ").append(match.name()).append('\n');
            text.append("Kind: ").append(match.kind().label()).append('\n');
            text.append("Source: ").append(match.source()).append('\n');
            text.append("Documentation: ")
                    .append(abbreviate(match.documentation(), MAX_DOCUMENTATION_LENGTH))
                    .append('\n');
        }
        return text.toString();
    }

    private static boolean collectProjectDocumentation(
            RegisteredProject project, String symbol, int resultLimit,
            Predicate<FileObject> skip, List<SourceDocumentation> matches,
            Set<String> seen) {
        FileObject root = project.projectRoot();
        if (root == null || skip.test(root)) {
            return false;
        }
        Deque<FileObject> queue = new ArrayDeque<>();
        queue.add(root);
        boolean sourceFound = false;
        int scannedFiles = 0;
        while (!queue.isEmpty() && scannedFiles < MAX_PROJECT_SOURCE_FILES
                && matches.size() < resultLimit) {
            FileObject current = queue.removeFirst();
            if (skip.test(current)) {
                continue;
            }
            if (current.isFolder()) {
                FileObject[] children = current.getChildren();
                Arrays.sort(children, (left, right) ->
                        left.getNameExt().compareTo(right.getNameExt()));
                for (FileObject child : children) {
                    if (!skip.test(child)) {
                        queue.addLast(child);
                    }
                }
                continue;
            }
            if (!current.getNameExt().endsWith(".java")) {
                continue;
            }
            scannedFiles++;
            String source = readFile(current);
            if (source == null) {
                continue;
            }
            sourceFound = true;
            String displayPath = FileUtil.getRelativePath(root, current);
            if (displayPath == null || displayPath.isBlank()) {
                displayPath = current.getNameExt();
            }
            for (SourceDocumentation match : extractDocumentation(source, symbol, displayPath)) {
                addMatch(match, resultLimit, matches, seen);
                if (matches.size() >= resultLimit) {
                    break;
                }
            }
        }
        return sourceFound;
    }

    private static boolean collectExternalDocumentation(
            String symbol, int resultLimit, List<SourceDocumentation> matches,
            Set<String> seen) {
        List<String> candidates = sourceEntryCandidates(symbol);
        boolean sourceFound = false;
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        ClassLoader moduleLoader = IdeJavadocService.class.getClassLoader();
        ClassLoader systemLoader = ClassLoader.getSystemClassLoader();
        ClassLoader[] loaders = {contextLoader, moduleLoader, systemLoader};
        for (ClassLoader loader : loaders) {
            if (loader == null) {
                continue;
            }
            for (String candidate : candidates) {
                URL resource;
                try {
                    resource = loader.getResource(candidate);
                } catch (RuntimeException ex) {
                    continue;
                }
                if (resource == null) {
                    continue;
                }
                String source = readUrl(resource);
                if (source == null) {
                    continue;
                }
                sourceFound = true;
                for (SourceDocumentation match : extractDocumentation(source, symbol, candidate)) {
                    addMatch(match, resultLimit, matches, seen);
                }
            }
        }
        if (matches.size() >= resultLimit) {
            return sourceFound;
        }

        String javaHome = System.getProperty("java.home");
        if (javaHome != null && !javaHome.isBlank()) {
            try {
                Path home = Path.of(javaHome);
                sourceFound |= searchArchive(home.resolve("lib/src.zip"), candidates,
                        symbol, "JDK source archive", resultLimit, matches, seen);
                if (matches.size() < resultLimit) {
                    sourceFound |= searchArchive(home.resolve("src.zip"), candidates,
                            symbol, "JDK source archive", resultLimit, matches, seen);
                }
            } catch (RuntimeException ex) {
                // An invalid java.home does not prevent other source lookups.
            }
        }
        if (matches.size() >= resultLimit) {
            return sourceFound;
        }

        String classPath = System.getProperty("java.class.path", "");
        for (String entry : classPath.split(Pattern.quote(File.pathSeparator))) {
            if (entry.isBlank()) {
                continue;
            }
            String fileName = entry.toLowerCase(Locale.ROOT);
            if (!fileName.contains("source")
                    || !(fileName.endsWith(".jar") || fileName.endsWith(".zip"))) {
                continue;
            }
            try {
                Path archive = Path.of(entry);
                sourceFound |= searchArchive(archive, candidates, symbol,
                        "dependency source archive", resultLimit, matches, seen);
            } catch (RuntimeException ex) {
                // Ignore malformed class-path entries and continue.
            }
            if (matches.size() >= resultLimit) {
                break;
            }
        }
        return sourceFound;
    }

    private static boolean searchArchive(
            Path archive, List<String> candidates, String symbol, String displaySource,
            int resultLimit, List<SourceDocumentation> matches, Set<String> seen) {
        if (!Files.isRegularFile(archive)) {
            return false;
        }
        boolean sourceFound = false;
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements() && matches.size() < resultLimit) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !matchesCandidate(entry.getName(), candidates)) {
                    continue;
                }
                String source;
                try (InputStream input = zip.getInputStream(entry)) {
                    source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                }
                sourceFound = true;
                for (SourceDocumentation match : extractDocumentation(source, symbol, displaySource)) {
                    addMatch(match, resultLimit, matches, seen);
                }
            }
        } catch (IOException | RuntimeException ex) {
            // An unreadable archive is equivalent to an unavailable artifact.
        }
        return sourceFound;
    }

    private static boolean matchesCandidate(String entryName, List<String> candidates) {
        for (String candidate : candidates) {
            if (entryName.equals(candidate) || entryName.endsWith('/' + candidate)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> sourceEntryCandidates(String symbol) {
        Set<String> candidates = new LinkedHashSet<>();
        String current = symbol.trim();
        if (current.isEmpty()) {
            return List.of();
        }
        candidates.add(current.replace('.', '/') + ".java");
        while (current.contains(".")) {
            current = current.substring(0, current.lastIndexOf('.'));
            candidates.add(current.replace('.', '/') + ".java");
        }
        return List.copyOf(candidates);
    }

    private static String readFile(FileObject file) {
        try (InputStream input = file.getInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    private static String readUrl(URL resource) {
        try (InputStream input = resource.openStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    private static void addMatch(
            SourceDocumentation match, int resultLimit,
            List<SourceDocumentation> matches, Set<String> seen) {
        if (matches.size() >= resultLimit) {
            return;
        }
        String key = match.source() + '\n' + match.name() + '\n' + match.documentation();
        if (seen.add(key)) {
            matches.add(match);
        }
    }

    /**
     * Extracts actual Javadoc blocks attached to declarations in one source file.
     * This method is package-visible for focused parser tests.
     *
     * @param source Java source text
     * @param symbol requested simple or qualified symbol
     * @param displaySource safe source display name
     * @return extracted documentation results
     */
    static List<SourceDocumentation> extractDocumentation(
            String source, String symbol, String displaySource) {
        List<SourceDocumentation> results = new ArrayList<>();
        if (source == null || symbol == null || symbol.isBlank()) {
            return results;
        }
        String packageName = packageName(source);
        String fileName = displaySource == null ? "" : displaySource;
        int slash = fileName.lastIndexOf('/');
        if (slash >= 0) {
            fileName = fileName.substring(slash + 1);
        }
        if (fileName.endsWith(".java")) {
            fileName = fileName.substring(0, fileName.length() - ".java".length());
        }
        String targetSimpleName = simpleName(symbol);
        int cursor = 0;
        while (cursor < source.length()) {
            int start = source.indexOf("/**", cursor);
            if (start < 0) {
                break;
            }
            int end = source.indexOf("*/", start + 3);
            if (end < 0) {
                break;
            }
            String documentation = cleanDocumentation(source.substring(start + 3, end));
            Declaration declaration = declarationAfter(source, end + 2);
            if (!documentation.isBlank() && declaration != null
                    && declaration.name().equals(targetSimpleName)
                    && matchesContext(symbol, packageName, fileName, declaration)) {
                results.add(new SourceDocumentation(
                        declaration.name(), declaration.kind(), displaySource, documentation));
            }
            cursor = end + 2;
        }
        return results;
    }

    private static String packageName(String source) {
        Matcher matcher = PACKAGE_PATTERN.matcher(source);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static boolean matchesContext(
            String symbol, String packageName, String fileName, Declaration declaration) {
        int dot = symbol.lastIndexOf('.');
        if (dot < 0) {
            return true;
        }
        String prefix = symbol.substring(0, dot);
        if (prefix.equals(packageName)
                || (!packageName.isEmpty() && prefix.endsWith('.' + packageName))) {
            return declaration.kind() == DeclarationKind.TYPE;
        }
        String prefixSimpleName = prefix.substring(prefix.lastIndexOf('.') + 1);
        if (prefixSimpleName.equals(fileName)) {
            return true;
        }
        return !packageName.isEmpty()
                && prefix.startsWith(packageName + '.' + fileName + '.');
    }

    private static Declaration declarationAfter(String source, int offset) {
        int position = skipDeclarationPrefix(source, offset);
        if (position >= source.length()) {
            return null;
        }
        int end = Math.min(source.length(), position + 4096);
        String declaration = source.substring(position, end);
        String firstWord = firstWord(declaration);
        if (STATEMENT_STARTS.contains(firstWord)) {
            return null;
        }
        Matcher type = TYPE_PATTERN.matcher(declaration);
        if (type.find()) {
            return new Declaration(type.group(2), DeclarationKind.TYPE);
        }

        int openingParenthesis = -1;
        for (int i = 0; i < declaration.length(); i++) {
            char character = declaration.charAt(i);
            if (character == '(') {
                openingParenthesis = i;
                break;
            }
            if (character == ';' || character == '{' || character == '='
                    || character == '}' || character == ',') {
                break;
            }
        }
        if (openingParenthesis >= 0) {
            String name = identifierBefore(declaration, openingParenthesis);
            if (name != null && !STATEMENT_STARTS.contains(name)) {
                return new Declaration(name, DeclarationKind.METHOD);
            }
        }

        int delimiter = -1;
        for (int i = 0; i < declaration.length(); i++) {
            char character = declaration.charAt(i);
            if (character == '=' || character == ';') {
                delimiter = i;
                break;
            }
            if (character == '{' || character == '}' || character == '(') {
                break;
            }
        }
        if (delimiter >= 0) {
            String name = identifierBefore(declaration, delimiter);
            if (name != null && !STATEMENT_STARTS.contains(name)) {
                return new Declaration(name, DeclarationKind.FIELD);
            }
        }
        return null;
    }

    private static int skipDeclarationPrefix(String source, int offset) {
        int position = offset;
        while (position < source.length()) {
            while (position < source.length()
                    && Character.isWhitespace(source.charAt(position))) {
                position++;
            }
            if (position >= source.length()) {
                return position;
            }
            if (source.startsWith("/*", position)) {
                int commentEnd = source.indexOf("*/", position + 2);
                if (commentEnd < 0) {
                    return source.length();
                }
                position = commentEnd + 2;
                continue;
            }
            if (source.startsWith("//", position)) {
                int lineEnd = source.indexOf('\n', position + 2);
                position = lineEnd < 0 ? source.length() : lineEnd + 1;
                continue;
            }
            if (source.charAt(position) == '@') {
                position = skipAnnotation(source, position);
                continue;
            }
            if (source.startsWith("non-sealed", position)) {
                position += "non-sealed".length();
                continue;
            }
            int wordEnd = position;
            while (wordEnd < source.length()
                    && Character.isJavaIdentifierPart(source.charAt(wordEnd))) {
                wordEnd++;
            }
            if (wordEnd > position && MODIFIERS.contains(source.substring(position, wordEnd))) {
                position = wordEnd;
                continue;
            }
            return position;
        }
        return position;
    }

    private static int skipAnnotation(String source, int position) {
        int cursor = position + 1;
        while (cursor < source.length()) {
            char character = source.charAt(cursor);
            if (Character.isJavaIdentifierPart(character) || character == '.') {
                cursor++;
            } else {
                break;
            }
        }
        while (cursor < source.length() && Character.isWhitespace(source.charAt(cursor))) {
            cursor++;
        }
        if (cursor >= source.length() || source.charAt(cursor) != '(') {
            return cursor;
        }
        int depth = 0;
        while (cursor < source.length()) {
            char character = source.charAt(cursor);
            if (character == '(') {
                depth++;
            } else if (character == ')') {
                depth--;
                if (depth == 0) {
                    return cursor + 1;
                }
            }
            cursor++;
        }
        return source.length();
    }

    private static String identifierBefore(String value, int delimiter) {
        int end = delimiter;
        while (end > 0 && Character.isWhitespace(value.charAt(end - 1))) {
            end--;
        }
        int start = end;
        while (start > 0 && Character.isJavaIdentifierPart(value.charAt(start - 1))) {
            start--;
        }
        return start == end ? null : value.substring(start, end);
    }

    private static String firstWord(String value) {
        int end = 0;
        while (end < value.length() && Character.isJavaIdentifierPart(value.charAt(end))) {
            end++;
        }
        return end == 0 ? "" : value.substring(0, end);
    }

    private static String cleanDocumentation(String raw) {
        String[] lines = raw.split("\\r?\\n");
        StringBuilder cleaned = new StringBuilder();
        for (String line : lines) {
            String value = line.trim();
            if (value.startsWith("*")) {
                value = value.substring(1);
                if (value.startsWith(" ")) {
                    value = value.substring(1);
                }
            }
            if (!cleaned.isEmpty()) {
                cleaned.append('\n');
            }
            cleaned.append(value);
        }
        return cleaned.toString().trim();
    }

    private static String simpleName(String symbol) {
        int dot = symbol.lastIndexOf('.');
        return dot >= 0 && dot + 1 < symbol.length() ? symbol.substring(dot + 1) : symbol;
    }

    private static String abbreviate(String value, int maxLength) {
        String singleLine = value.replace('\n', ' ').replace('\r', ' ');
        return singleLine.length() <= maxLength ? singleLine
                : singleLine.substring(0, maxLength) + "...";
    }

    enum DeclarationKind {
        TYPE("class/interface"),
        METHOD("method/constructor"),
        FIELD("field");

        private final String label;

        DeclarationKind(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }
    }

    private record Declaration(String name, DeclarationKind kind) {

    }

    record SourceDocumentation(
            String name, DeclarationKind kind, String source, String documentation) {

    }
}
