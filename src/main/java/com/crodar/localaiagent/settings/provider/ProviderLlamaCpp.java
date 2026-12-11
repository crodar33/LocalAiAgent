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
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.stream.IntStream;
import javax.swing.table.DefaultTableModel;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;
import org.openide.util.Exceptions;

/**
 *
 * @author Danil
 */
public class ProviderLlamaCpp extends ProviderOpenAi {

    public static final String PROVIDER_NAME = "LlamaCpp";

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
                    "Name", "Quants", "Context size",}
        ) {
            Class[] types = new Class[]{
                java.lang.String.class, java.lang.String.class, java.lang.Float.class, java.lang.String.class, java.lang.String.class
            };
            boolean[] canEdit = new boolean[]{
                false, false, false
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
            URI uri = URI.create(jConnectionUrl.getText().trim().replaceAll("/+$", ""));

            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(uri.toURL() + "/v1/models"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Accept-Encoding", "gzip")
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                return;
            }
            JSONObject root = (JSONObject) new JSONParser().parse(response.body());
            JSONArray data = (JSONArray) root.get("data");
            if (data == null) {
                return;
            }
            for (Object item : data) {
                JSONObject model = (JSONObject) item;
                JSONObject status = (JSONObject) model.get("status");
                JSONArray args = (JSONArray) status.get("args");
                int ctx = IntStream.range(0, args.size())
                        .filter(i -> "--ctx-size".equals(args.get(i)))
                        .mapToObj(i -> Integer.valueOf((String) args.get(i + 1)))
                        .findFirst()
                        .orElse(((Number) model.get("context_length")).intValue());
                Object[] newRow = {model.getOrDefault("id", ""), 0, ctx};
                tableModel.addRow(newRow);
            }

        } catch (InterruptedException | ParseException | IOException ex) {
            Exceptions.printStackTrace(ex);
        }
    }

    @Override
    protected void fillTable(JSONObject settings) {
        updateHead();
        JSONArray models = (JSONArray) settings.get(PARAMETER_MODELS);
        DefaultTableModel tableModel = (DefaultTableModel) jModelsList.getModel();
        tableModel.setColumnCount(3);
        if (models == null) {
            tableModel.setRowCount(0);
            return;
        }
        tableModel.setRowCount(models.size());
        int i = 0;
        for (Iterator it = models.iterator(); it.hasNext(); i++) {
            JSONObject modelRow = (JSONObject) it.next();
            tableModel.setValueAt(modelRow.get(PARAMETER_NAME), i, 0);
            tableModel.setValueAt(modelRow.get("quants"), i, 1);
            tableModel.setValueAt(modelRow.get("c_size"), i, 2);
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
            models.add(modelRow);
        }
        return models;
    }
}
