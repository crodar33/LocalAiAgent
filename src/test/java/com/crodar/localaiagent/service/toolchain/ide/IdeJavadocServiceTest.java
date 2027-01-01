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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class IdeJavadocServiceTest {

    @Test
    void extractsClassMethodAndFieldDocumentation() {
        String source = """
                package com.example;

                /** A sample class. */
                public class Example {
                    /** Returns a value. */
                    public String value() {
                        return "value";
                    }

                    /** Number of entries. */
                    private int count;
                }
                """;

        List<IdeJavadocService.SourceDocumentation> classDocs = IdeJavadocService.extractDocumentation(
                source, "com.example.Example", "com/example/Example.java");
        assertEquals(1, classDocs.size());
        assertEquals("Example", classDocs.get(0).name());
        assertEquals("A sample class.", classDocs.get(0).documentation());

        List<IdeJavadocService.SourceDocumentation> methodDocs = IdeJavadocService.extractDocumentation(
                source, "com.example.Example.value", "com/example/Example.java");
        assertEquals(1, methodDocs.size());
        assertEquals("Returns a value.", methodDocs.get(0).documentation());

        List<IdeJavadocService.SourceDocumentation> fieldDocs = IdeJavadocService.extractDocumentation(
                source, "com.example.Example.count", "com/example/Example.java");
        assertEquals(1, fieldDocs.size());
        assertEquals("Number of entries.", fieldDocs.get(0).documentation());
    }

    @Test
    void supportsNestedTypeDocumentationFromOuterSourceFile() {
        String source = """
                package java.util;

                public interface Map {
                    /** A nested map entry. */
                    public interface Entry {
                    }
                }
                """;

        List<IdeJavadocService.SourceDocumentation> results = IdeJavadocService.extractDocumentation(
                source, "java.util.Map.Entry", "java/util/Map.java");
        assertEquals(1, results.size());
        assertEquals("Entry", results.get(0).name());
        assertEquals("A nested map entry.", results.get(0).documentation());
    }

    @Test
    void doesNotInventDocumentationForOtherSymbolsOrComments() {
        String source = """
                package com.example;

                // Not Javadoc.
                public class Example {
                    /** Documentation for another symbol. */
                    public void other() {
                    }
                }
                """;

        assertTrue(IdeJavadocService.extractDocumentation(
                source, "com.example.Example", "com/example/Example.java").isEmpty());
        assertTrue(IdeJavadocService.extractDocumentation(
                source, "com.example.Example.value", "com/example/Example.java").isEmpty());
    }
}
