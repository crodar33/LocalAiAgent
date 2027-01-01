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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.swing.text.EditorKit;
import javax.swing.JEditorPane;
import javax.swing.text.PlainDocument;
import javax.swing.text.StyledEditorKit;
import org.junit.jupiter.api.Test;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

class IdeDocumentationServiceTest {

    @Test
    void convertsOneBasedLineAndColumnToDocumentOffset() throws Exception {
        PlainDocument document = new PlainDocument();
        document.insertString(0, "first\nsecond\n", null);

        assertEquals(0, IdeDocumentationService.offsetForPosition(document, 1, 1));
        assertEquals(6, IdeDocumentationService.offsetForPosition(document, 2, 1));
        assertEquals(8, IdeDocumentationService.offsetForPosition(document, 2, 3));
        assertEquals(13, IdeDocumentationService.offsetForPosition(document, 3, 1));
    }

    @Test
    void rejectsPositionsOutsideDocument() throws Exception {
        PlainDocument document = new PlainDocument();
        document.insertString(0, "first\nsecond\n", null);

        assertEquals(-1, IdeDocumentationService.offsetForPosition(document, 0, 1));
        assertEquals(-1, IdeDocumentationService.offsetForPosition(document, 1, 0));
        assertEquals(-1, IdeDocumentationService.offsetForPosition(document, 4, 1));
        assertEquals(-1, IdeDocumentationService.offsetForPosition(document, 3, 2));
    }

    @Test
    void combinesMimeAndDefaultProviderLookupsWithoutDuplicates() {
        String mimeProvider = new String("mime");
        String defaultProvider = new String("default");
        Lookup mimeLookup = Lookups.fixed(mimeProvider);
        Lookup defaultLookup = Lookups.fixed(defaultProvider, mimeProvider);

        IdeDocumentationService.ProviderDiscovery discovery =
                IdeDocumentationService.discoverProviders(mimeLookup, defaultLookup, String.class);

        assertEquals(2, discovery.providers().size());
        assertEquals(0, discovery.lookupFailures());
        assertTrue(discovery.providers().contains(mimeProvider));
        assertTrue(discovery.providers().contains(defaultProvider));
    }

    @Test
    void usesDefaultLookupWhenMimeLookupIsEmpty() {
        Lookup defaultLookup = Lookups.fixed("default");

        IdeDocumentationService.ProviderDiscovery discovery =
                IdeDocumentationService.discoverProviders(
                        Lookups.fixed(), defaultLookup, String.class);

        assertEquals(1, discovery.providers().size());
        assertEquals("default", discovery.providers().get(0));
    }

    @Test
    void fallbackEditorUsesDocumentEditorKit() throws Exception {
        PlainDocument document = new PlainDocument();
        document.insertString(0, "System.out.", null);
        EditorKit kit = new StyledEditorKit() {
            @Override
            public String getContentType() {
                return "text/x-java";
            }
        };
        document.putProperty("EditorKit", kit);

        JEditorPane editor = (JEditorPane) IdeDocumentationService.createFallbackEditor(document, null, null);

        assertSame(kit, editor.getEditorKit());
        assertEquals("System.out.", editor.getDocument().getText(0, editor.getDocument().getLength()));
    }

    @Test
    void convertsCompletionDocumentationToPlainText() {
        String html = "<font><b>java.lang.Object</b></font>"
                + "<pre>public final Class&lt;?&gt; getClass()</pre>"
                + "<p>Returns the runtime class.</p>";

        assertEquals("java.lang.Object public final Class<?> getClass() Returns the runtime class.",
                IdeDocumentationService.plainText(html));
        assertEquals("java.lang.Object",
                IdeDocumentationService.plainText("java.&#x200B;lang.&#x200B;Object"));
    }
}
