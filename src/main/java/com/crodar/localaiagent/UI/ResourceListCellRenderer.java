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
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Insets;
import javax.swing.BorderFactory;
import javax.swing.JList;
import javax.swing.JTextArea;
import javax.swing.ListCellRenderer;

/**
 * Paints resource entries with wrapped text while leaving selection to the
 * owning {@link JList}. The renderer is not an editor and does not provide
 * text selection inside an individual entry.
 */
final class ResourceListCellRenderer extends JTextArea implements ListCellRenderer<Resource> {

    static final int DEFAULT_CELL_WIDTH = 240;

    private int cellWidth = DEFAULT_CELL_WIDTH;
    private JList<? extends Resource> owner;

    ResourceListCellRenderer() {
        setLineWrap(true);
        setWrapStyleWord(false);
        setEditable(false);
        setFocusable(false);
        setOpaque(true);
        setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
    }

    @Override
    public Component getListCellRendererComponent(JList<? extends Resource> list, Resource value,
            int index, boolean isSelected, boolean cellHasFocus) {
        String text = value == null ? "" : value.display();
        if (text == null) {
            text = "";
        }
        setText(text);
        if (list.getFont() != null) {
            setFont(list.getFont());
        }
        setBackground(isSelected ? list.getSelectionBackground() : list.getBackground());
        setForeground(isSelected ? list.getSelectionForeground() : list.getForeground());
        setToolTipText(text);

        owner = list;
        updateCellWidth();
        setSize(calculatePreferredSize(cellWidth));
        return this;
    }

    @Override
    public Dimension getPreferredSize() {
        updateCellWidth();
        return calculatePreferredSize(cellWidth);
    }

    private void updateCellWidth() {
        int width = owner == null ? 0 : owner.getFixedCellWidth();
        if (width <= 0 && owner != null) {
            width = owner.getWidth();
        }
        cellWidth = width > 0 ? width : DEFAULT_CELL_WIDTH;
    }

    private Dimension calculatePreferredSize(int width) {
        Insets insets = getInsets();
        int availableWidth = Math.max(1, width - insets.left - insets.right);
        FontMetrics metrics = getFontMetrics(getFont());
        int lineCount = countLines(getText(), availableWidth, metrics);
        int height = lineCount * metrics.getHeight() + insets.top + insets.bottom;
        return new Dimension(width, Math.max(metrics.getHeight() + insets.top + insets.bottom, height));
    }

    private static int countLines(String text, int width, FontMetrics metrics) {
        if (text == null || text.isEmpty()) {
            return 1;
        }
        int lines = 1;
        int lineWidth = 0;
        for (int offset = 0; offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            if (codePoint == '\n') {
                lines++;
                lineWidth = 0;
                offset++;
                continue;
            }
            if (codePoint == '\r') {
                offset++;
                continue;
            }
            String character = new String(Character.toChars(codePoint));
            int characterWidth = metrics.stringWidth(character);
            if (lineWidth > 0 && lineWidth + characterWidth > width) {
                lines++;
                lineWidth = characterWidth;
            } else {
                lineWidth += characterWidth;
            }
            offset += Character.charCount(codePoint);
        }
        return lines;
    }
}
