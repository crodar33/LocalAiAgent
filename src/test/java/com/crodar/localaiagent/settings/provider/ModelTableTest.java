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
package com.crodar.localaiagent.settings.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.crodar.localaiagent.service.files.MediaCapabilities;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.Set;
import javax.swing.JLabel;
import javax.swing.table.DefaultTableModel;
import org.json.simple.JSONArray;
import org.junit.jupiter.api.Test;

class ModelTableTest {

    @Test
    void rendersInputAndOutputSymbolsInsteadOfRecordStrings() {
        MediaCapabilities capabilities = new MediaCapabilities(
                Set.of("text", "image", "video", "audio", "document"),
                Set.of("text", "image"), true);

        assertEquals("▤◉◉►♪🗎", ModelTable.formatCapabilities(capabilities));
        assertEquals("▤◉◉", ModelTable.formatCapabilities(capabilities, true));
        assertEquals("", ModelTable.formatCapabilities(MediaCapabilities.unknown()));
    }

    @Test
    void rendersRawModalityArraysAsSymbols() {
        JSONArray input = new JSONArray();
        input.add("video");
        input.add("text");
        input.add("image");
        JSONArray output = new JSONArray();
        output.add("audio");
        output.add("document");

        assertEquals("▤◉◉►", ModelTable.formatCapabilities(input));
        assertEquals("♪🗎", ModelTable.formatCapabilities(output, true));
        assertEquals("image, text, video", ModelTable.tooltipText(input, false));
    }

    @Test
    void tooltipsContainAllRawModalitiesForBothDirections() {
        MediaCapabilities capabilities = new MediaCapabilities(
                Set.of("video", "text", "document", "image"),
                Set.of("audio", "text"), true);

        assertEquals("document, image, text, video", ModelTable.tooltipText(capabilities));
        assertEquals("audio, text", ModelTable.tooltipText(capabilities, true));
        assertNull(ModelTable.tooltipText(MediaCapabilities.unknown()));
        assertNull(ModelTable.tooltipText(new MediaCapabilities(Set.of(), Set.of(), true)));
    }

    @Test
    void tableProvidesTooltipForTheOutputCell() {
        ModelTable table = new ModelTable();
        DefaultTableModel model = new DefaultTableModel(new Object[]{"Name", "Input", "Output"}, 0);
        MediaCapabilities capabilities = new MediaCapabilities(
                Set.of("text"), Set.of("text", "image"), true);
        table.setModel(model);
        model.addRow(new Object[]{"current", capabilities, capabilities});
        table.setSize(300, 100);
        Rectangle cell = table.getCellRect(0, 2, true);
        MouseEvent event = new MouseEvent(table, MouseEvent.MOUSE_MOVED, 0, 0,
                cell.x + cell.width / 2, cell.y + cell.height / 2, 0, false);

        assertEquals("image, text", table.getToolTipText(event));
    }

    @Test
    void preparedRendererUsesSymbolsInsteadOfRecordString() {
        ModelTable table = new ModelTable();
        DefaultTableModel model = new DefaultTableModel(new Object[]{"Name", "Input", "Output"}, 0);
        MediaCapabilities capabilities = new MediaCapabilities(Set.of("text"), Set.of(), true);
        table.setModel(model);
        model.addRow(new Object[]{"current", capabilities, capabilities});

        JLabel label = (JLabel) table.prepareRenderer(table.getCellRenderer(0, 1), 0, 1);

        assertEquals("▤", label.getText());
    }
}
