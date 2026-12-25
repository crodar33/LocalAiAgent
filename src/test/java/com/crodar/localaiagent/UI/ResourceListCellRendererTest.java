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
 * KIND, either express or implied.  See the License for the specific
 * language governing permissions and limitations under the License.
 */
package com.crodar.localaiagent.UI;

import com.crodar.localaiagent.service.resources.Resource;
import java.awt.Color;
import javax.swing.JList;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourceListCellRendererTest {

    @Test
    void preservesSelectionColorsAndWrapsLongText() {
        JList<Resource> list = new JList<>();
        list.setFixedCellWidth(100);
        list.setSelectionBackground(Color.WHITE);
        list.setSelectionForeground(Color.BLACK);
        Resource resource = () -> "file: " + "x".repeat(300);
        ResourceListCellRenderer renderer = new ResourceListCellRenderer();

        renderer.getListCellRendererComponent(list, resource, 0, true, false);

        assertEquals(Color.WHITE, renderer.getBackground());
        assertEquals(Color.BLACK, renderer.getForeground());
        assertTrue(renderer.getPreferredSize().height
                > renderer.getFontMetrics(renderer.getFont()).getHeight());
    }

    @Test
    void recalculatesHeightWhenCellWidthChanges() {
        JList<Resource> list = new JList<>();
        list.setFixedCellWidth(-1);
        Resource resource = () -> "x".repeat(120);
        ResourceListCellRenderer renderer = new ResourceListCellRenderer();

        list.setSize(80, 100);
        renderer.getListCellRendererComponent(list, resource, 0, false, false);
        int narrowHeight = renderer.getPreferredSize().height;

        list.setFixedCellWidth(240);
        int wideHeight = renderer.getPreferredSize().height;

        assertTrue(wideHeight < narrowHeight);
    }
}
