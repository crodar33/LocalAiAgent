/*
 * Copyright 2026 Danil.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package com.crodar.localaiagent.service.toolchain.ide;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import org.openide.filesystems.FileObject;

/**
 * Full-text search over parser-supported files.
 *
 * <p>File discovery and access filtering use {@link IdeFileSupport}. The
 * optional NetBeans encoding-query module is used when it is available;
 * otherwise files are decoded as UTF-8. No internal Search engine or matcher
 * classes are required.</p>
 */
public final class IdeSearchService {

    private static final int MAX_MATCH_TEXT_LENGTH = 500;

    /**
     * Searches literal text case-insensitively.
     *
     * @param root file or folder to search
     * @param query literal text to find
     * @param maxFiles maximum number of parser-supported files
     * @param maxResults maximum number of returned matches
     * @param skippable predicate for entries excluded by access filters
     * @return search results and a model-safe description
     */
    public SearchOutcome search(
            FileObject root, String query, int maxFiles, int maxResults,
            Predicate<FileObject> skippable) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("Search query is empty");
        }
        if (root == null) {
            return new SearchOutcome(0, List.of(), false);
        }
        int fileLimit = maxFiles > 0 ? maxFiles : 500;
        int resultLimit = maxResults > 0 ? maxResults : 100;
        Predicate<FileObject> skip = skippable == null ? file -> false : skippable;
        if (skip.test(root)) {
            return new SearchOutcome(0, List.of(), false);
        }

        List<FileObject> files = IdeFileSupport.parserSupportedFiles(root, fileLimit, skip);
        List<Match> matches = new ArrayList<>();
        AtomicBoolean truncated = new AtomicBoolean();
        String normalizedQuery = query.toLowerCase(Locale.ROOT);
        try {
            for (FileObject file : files) {
                searchFile(root, file, normalizedQuery, resultLimit, matches, truncated);
                if (truncated.get()) {
                    break;
                }
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Full-text search failed", ex);
        }
        return new SearchOutcome(files.size(), matches, truncated.get());
    }

    private static void searchFile(
            FileObject root, FileObject file, String normalizedQuery,
            int resultLimit, List<Match> matches, AtomicBoolean truncated)
            throws IOException {
        Charset charset = encodingFor(file);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), charset))) {
            String line;
            int lineNumber = 1;
            while ((line = reader.readLine()) != null) {
                String normalizedLine = line.toLowerCase(Locale.ROOT);
                int from = 0;
                while (from <= normalizedLine.length() - normalizedQuery.length()) {
                    int column = normalizedLine.indexOf(normalizedQuery, from);
                    if (column < 0) {
                        break;
                    }
                    if (matches.size() >= resultLimit) {
                        truncated.set(true);
                        return;
                    }
                    matches.add(new Match(
                            IdeFileSupport.displayPath(root, file), lineNumber,
                            column + 1, abbreviate(line, MAX_MATCH_TEXT_LENGTH)));
                    from = column + normalizedQuery.length();
                }
                lineNumber++;
            }
        }
    }

    private static Charset encodingFor(FileObject file) {
        try {
            Class<?> encodingQuery = IdeReflection.load(
                    "org.netbeans.api.queries.FileEncodingQuery");
            Object encoding = IdeReflection.invokeStatic(
                    encodingQuery, "getEncoding", file);
            if (encoding instanceof Charset charset) {
                return charset;
            }
        } catch (Exception | LinkageError ignored) {
            // The optional queries module is not available; use UTF-8 below.
        }
        return StandardCharsets.UTF_8;
    }

    /**
     * Shortens model-facing text without changing the searched content.
     *
     * @param value text to shorten
     * @param maxLength maximum length
     * @return shortened text
     */
    static String abbreviate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String singleLine = value.replace('\n', ' ').replace('\r', ' ');
        if (singleLine.length() <= maxLength) {
            return singleLine;
        }
        return singleLine.substring(0, maxLength) + "...";
    }

    /**
     * One search match.
     *
     * @param path safe display path
     * @param line 1-based line number supplied by the IDE
     * @param column column supplied by the IDE
     * @param text matching line text
     */
    public record Match(String path, int line, int column, String text) {

    }

    /**
     * Aggregate search result.
     *
     * @param searchedFiles number of parser-supported files searched
     * @param matches returned matches
     * @param truncated whether the result limit was reached with more matches
     */
    public record SearchOutcome(int searchedFiles, List<Match> matches, boolean truncated) {

        public SearchOutcome {
            matches = matches == null ? List.of() : List.copyOf(matches);
        }

        /**
         * @return human-readable result text
         */
        public String describe() {
            StringBuilder text = new StringBuilder();
            text.append("Searched ").append(searchedFiles).append(" parser-supported file(s).\n");
            if (matches.isEmpty()) {
                text.append("No matches found.");
            } else {
                text.append("Matches: ").append(matches.size()).append('\n');
                for (Match match : matches) {
                    text.append(match.path()).append(':')
                            .append(match.line()).append(':')
                            .append(match.column()).append(": ")
                            .append(match.text()).append('\n');
                }
            }
            if (truncated) {
                text.append("Result list truncated.");
            }
            return text.toString();
        }
    }
}
