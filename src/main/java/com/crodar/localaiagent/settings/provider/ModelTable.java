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

import com.crodar.localaiagent.service.files.MediaCapabilities;
import java.awt.Component;
import java.awt.event.MouseEvent;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.ToolTipManager;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;

/**
 * Model table with Input and Output columns rendered as symbols and tooltips
 * containing the raw modality names.
 */
public final class ModelTable extends JTable {

    private static final String INPUT_COLUMN = "Input";
    private static final String OUTPUT_COLUMN = "Output";
    private final DefaultTableCellRenderer capabilitiesRenderer = new DefaultTableCellRenderer();

    public ModelTable() {
        ToolTipManager.sharedInstance().registerComponent(this);
    }

    @Override
    public TableCellRenderer getCellRenderer(int row, int column) {
        if (row >= 0 && row < getRowCount() && isModalityColumn(column)) {
            Object value = getValueAt(row, column);
            capabilitiesRenderer.getTableCellRendererComponent(
                    this, value, isCellSelected(row, column), false, row, column);
            capabilitiesRenderer.setText(formatCapabilities(value, isOutputColumn(column)));
            return capabilitiesRenderer;
        }
        return super.getCellRenderer(row, column);
    }

    @Override
    public Component prepareRenderer(TableCellRenderer renderer, int row, int column) {
        Component component = super.prepareRenderer(renderer, row, column);
        if (isModalityColumn(column) && component instanceof JLabel label) {
            label.setText(formatCapabilities(getValueAt(row, column), isOutputColumn(column)));
        }
        return component;
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        if (event == null) {
            return null;
        }
        int row = rowAtPoint(event.getPoint());
        int column = columnAtPoint(event.getPoint());
        if (row < 0 || column < 0 || !isModalityColumn(column)) {
            return null;
        }
        return tooltipText(getValueAt(row, column), isOutputColumn(column));
    }

    private boolean isModalityColumn(int column) {
        String name = modalityColumnName(column);
        return INPUT_COLUMN.equals(name) || OUTPUT_COLUMN.equals(name);
    }

    private boolean isOutputColumn(int column) {
        return OUTPUT_COLUMN.equals(modalityColumnName(column));
    }

    private String modalityColumnName(int column) {
        if (column < 0 || column >= getColumnModel().getColumnCount()) {
            return "";
        }
        int modelColumn = getColumnModel().getColumn(column).getModelIndex();
        return getModel().getColumnName(modelColumn);
    }

    static String formatCapabilities(Object value) {
        return formatCapabilities(value, false);
    }

    static String formatCapabilities(Object value, boolean output) {
        Set<String> modalities = modalities(value, output);
        if (modalities == null) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        if (modalities.contains("text")) {
            result.append("▤");
        }
        if (modalities.contains("image")) {
            result.append("◉◉");
        }
        if (modalities.contains("video")) {
            result.append("►");
        }
        if (modalities.contains("audio")) {
            result.append("♪");
        }
        if (modalities.contains("document") || modalities.contains("pdf")) {
            result.append("🗎");
        }
        return result.toString();
    }

    static String tooltipText(MediaCapabilities capabilities) {
        return tooltipText(capabilities, false);
    }

    static String tooltipText(Object value, boolean output) {
        Set<String> modalities = modalities(value, output);
        if (modalities == null || modalities.isEmpty()) {
            return null;
        }
        return modalities.stream().sorted().collect(Collectors.joining(", "));
    }

    private static Set<String> modalities(Object value, boolean output) {
        if (value instanceof MediaCapabilities capabilities) {
            if (!capabilities.known()) {
                return Set.of();
            }
            return output ? capabilities.outputModalities() : capabilities.inputModalities();
        }
        if (value instanceof Iterable<?> values) {
            return normalize(values);
        }
        return null;
    }

    private static Set<String> normalize(Iterable<?> values) {
        Set<String> normalized = new HashSet<>();
        for (Object value : values) {
            if (value == null) {
                continue;
            }
            String modality = value.toString().trim();
            if (!modality.isEmpty()) {
                normalized.add(modality.toLowerCase(Locale.ROOT));
            }
        }
        return Set.copyOf(normalized);
    }
}
