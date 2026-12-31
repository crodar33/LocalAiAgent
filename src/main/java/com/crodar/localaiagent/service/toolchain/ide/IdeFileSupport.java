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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import org.netbeans.modules.parsing.api.ParserManager;
import org.netbeans.modules.parsing.api.Source;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 * IDE file discovery helpers shared by search and documentation tools.
 *
 * <p>Only files for which NetBeans has a registered parser are returned. The
 * helpers use {@link FileObject} traversal and the parsing API; they do not
 * use OS commands or direct filesystem I/O.</p>
 */
public final class IdeFileSupport {

    private IdeFileSupport() {
    }

    /**
     * Collects parser-supported files below a root, up to {@code limit}.
     *
     * @param root file or folder to inspect
     * @param limit maximum number of supported files
     * @param skippable predicate for hidden/VCS/build entries; may be {@code null}
     * @return supported files in deterministic traversal order
     */
    public static List<FileObject> parserSupportedFiles(
            FileObject root, int limit, Predicate<FileObject> skippable) {
        List<FileObject> files = new ArrayList<>();
        if (root == null || limit <= 0) {
            return files;
        }
        Predicate<FileObject> skip = skippable == null ? file -> false : skippable;
        Deque<FileObject> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty() && files.size() < limit) {
            FileObject current = queue.removeFirst();
            if (!current.isFolder()) {
                if (isParserSupported(current)) {
                    files.add(current);
                }
                continue;
            }
            FileObject[] children = current.getChildren();
            Arrays.sort(children, Comparator
                    .comparing((FileObject child) -> !child.isFolder())
                    .thenComparing(FileObject::getNameExt));
            for (FileObject child : children) {
                if (skip.test(child)) {
                    continue;
                }
                if (child.isFolder()) {
                    queue.addLast(child);
                } else if (isParserSupported(child)) {
                    files.add(child);
                    if (files.size() >= limit) {
                        break;
                    }
                }
            }
        }
        return files;
    }

    /**
     * Checks whether NetBeans has a parser for a file.
     *
     * @param file file to check
     * @return {@code true} when the IDE parsing API has a parser
     */
    public static boolean isParserSupported(FileObject file) {
        if (file == null || file.isFolder() || !file.isValid() || !file.canRead()) {
            return false;
        }
        try {
            Source source = Source.create(file);
            if (source == null) {
                return false;
            }
            try {
                return IdeReflection.invokeStatic(ParserManager.class, "getParser", source) != null;
            } catch (NoSuchMethodException ex) {
                // Fall back to the parsing API used by the existing validators.
            }
            AtomicBoolean supported = new AtomicBoolean();
            ParserManager.parse(Collections.singleton(source), iterator -> {
                if (iterator.getParserResult() != null) {
                    supported.set(true);
                }
            });
            return supported.get();
        } catch (Exception ex) {
            return false;
        }
    }

    /**
     * Produces a model-safe display path without exposing an absolute path.
     *
     * @param root search root or project root
     * @param file file to display
     * @return relative path when possible, otherwise the file name
     */
    public static String displayPath(FileObject root, FileObject file) {
        if (root != null && root.isFolder() && file != null) {
            String relative = FileUtil.getRelativePath(root, file);
            if (relative != null && !relative.isBlank()) {
                return relative;
            }
        }
        return file == null ? "unknown" : file.getNameExt();
    }
}
