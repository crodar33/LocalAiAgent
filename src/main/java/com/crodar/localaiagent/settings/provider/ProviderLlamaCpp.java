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

import static com.crodar.localaiagent.settings.provider.ProviderOpenAi.PARAMETER_MODELS;
import static com.crodar.localaiagent.settings.provider.ProviderOpenAi.PARAMETER_NAME;
import com.crodar.localaiagent.service.files.MediaCapabilities;
import java.io.IOException;
import java.util.Iterator;
import javax.swing.table.DefaultTableModel;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.openide.util.Exceptions;

/**
 * llama.cpp provider settings panel.
 *
 * @author Danil
 */
public class ProviderLlamaCpp extends ProviderOpenAi {

    public static final String PROVIDER_NAME = "LlamaCpp";
    public final int COLUMN_COUNT = 5;

    public ProviderLlamaCpp() {
        super();
    }

    public ProviderLlamaCpp(JSONObject settings) {
        super(settings);
    }

    private void updateHead() {
        jModelsList.setModel(new javax.swing.table.DefaultTableModel(
                new Object[][]{},
                new String[]{
                    "Name", "Quants", "Context size", "Input", "Output"}
        ) {
            Class[] types = new Class[]{
                java.lang.String.class, java.lang.String.class, java.lang.Float.class,
                Object.class, Object.class
            };
            boolean[] canEdit = new boolean[]{
                false, false, false, false, false
            };

            public Class getColumnClass(int columnIndex) {
                return types[columnIndex];
            }

            public boolean isCellEditable(int rowIndex, int columnIndex) {
                return canEdit[columnIndex];
            }
        });
    }

    @Override
    public String getProviderName() {
        return PROVIDER_NAME;
    }

    @Override
    protected void updateModelsList() {
        DefaultTableModel tableModel = (DefaultTableModel) jModelsList.getModel();
        tableModel.setRowCount(0);
        try {
            JSONArray models = new ModelCapabilityService().loadModels(
                    jConnectionUrl.getText(), jApiKey.getText());
            for (Object item : models) {
                if (!(item instanceof JSONObject model)) {
                    continue;
                }
                MediaCapabilities capabilities = ModelCapabilityService.capabilities(model);
                Object[] newRow = {
                    model.getOrDefault("id", ""),
                    0,
                    contextSize(model),
                    capabilities,
                    capabilities
                };
                tableModel.addRow(newRow);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            Exceptions.printStackTrace(ex);
        } catch (IOException | RuntimeException ex) {
            Exceptions.printStackTrace(ex);
        }
    }

    private static int contextSize(JSONObject model) {
        if (model.get("status") instanceof JSONObject status
                && status.get("args") instanceof JSONArray args) {
            for (int i = 0; i + 1 < args.size(); i++) {
                if ("--ctx-size".equals(args.get(i))) {
                    try {
                        return Integer.parseInt(args.get(i + 1).toString());
                    } catch (NumberFormatException ex) {
                        break;
                    }
                }
            }
        }
        Object context = model.get("context_length");
        if (context instanceof Number number) {
            return number.intValue();
        }
        if (context != null) {
            try {
                return Integer.parseInt(context.toString());
            } catch (NumberFormatException ex) {
                return 0;
            }
        }
        return 0;
    }

    @Override
    protected void fillTable(JSONObject settings) {
        updateHead();
        JSONArray models = (JSONArray) settings.get(PARAMETER_MODELS);
        DefaultTableModel tableModel = (DefaultTableModel) jModelsList.getModel();
        tableModel.setColumnCount(this.COLUMN_COUNT);
        if (models == null) {
            tableModel.setRowCount(0);
            return;
        }
        tableModel.setRowCount(models.size());
        int i = 0;
        for (Iterator<?> it = models.iterator(); it.hasNext(); i++) {
            JSONObject modelRow = (JSONObject) it.next();
            tableModel.setValueAt(modelRow.get(PARAMETER_NAME), i, 0);
            tableModel.setValueAt(modelRow.get("quants"), i, 1);
            tableModel.setValueAt(modelRow.get("c_size"), i, 2);
            setCapabilities(tableModel, i, ModelCapabilityService.fromSettings(modelRow));
        }
    }

    @Override
    public JSONArray getModels() {
        JSONArray models = new JSONArray();
        DefaultTableModel tableModel = (DefaultTableModel) jModelsList.getModel();
        for (int i = 0; i < tableModel.getRowCount(); i++) {
            JSONObject modelRow = new JSONObject();
            modelRow.put(PARAMETER_NAME, tableModel.getValueAt(i, 0));
            modelRow.put("quants", tableModel.getValueAt(i, 1));
            modelRow.put("c_size", tableModel.getValueAt(i, 2));
            putCapabilities(modelRow, capabilitiesAt(tableModel, i));
            models.add(modelRow);
        }
        return models;
    }
}
