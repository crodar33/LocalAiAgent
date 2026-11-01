package com.crodar.localaiagent.UI;

import com.crodar.localaiagent.service.ActionBridge;
import com.crodar.localaiagent.service.Assistant;
import com.crodar.localaiagent.service.EditorTab;
import com.crodar.localaiagent.service.HtmlRender;
import com.crodar.localaiagent.settings.AIModelLinck;
import com.crodar.localaiagent.settings.ProviderOpenAi;
import com.crodar.localaiagent.settings.SettingsProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.service.AiServiceStreamingEvent;
import dev.langchain4j.service.AiServices;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import javax.swing.DefaultComboBoxModel;
import org.netbeans.api.settings.ConvertAsProperties;
import org.openide.util.Exceptions;
import org.openide.windows.TopComponent;
import java.awt.BorderLayout;
import java.util.concurrent.Flow;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.web.WebView;
import netscape.javascript.JSObject;
import org.w3c.dom.Document;

/**
 * Top component which displays something.
 */
@ConvertAsProperties(
        dtd = "-//com.crodar.localaiagent.UI//AgentControl//EN",
        autostore = false
)
@TopComponent.Description(
        preferredID = "AgentControlTopComponent",
        iconBase = "com/crodar/localaiagent/UI/icon16.png",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS
)
@TopComponent.Registration(mode = "editor", openAtStartup = false)
@TopComponent.OpenActionRegistration(
        displayName = "#CTL_AgentControlAction",
        preferredID = "AgentControlTopComponent"
)
public class AgentControlTopComponent extends TopComponent {

    private OpenAiStreamingChatModel chatObject;
    private Assistant assistant;
    private MessageWindowChatMemory chatMemory;
    private static final int MAX_CHAT_MESSAGE_MEMORY = 20;
    private int rowAssigned = 0;

    protected final StringBuilder thoughtBuffer = new StringBuilder();
    protected final StringBuilder responseBuffer = new StringBuilder();
    protected final Object bufferLock = new Object();
    private final javax.swing.Timer renderTimer;
    private WebView webView;
    private final HtmlRender htmlRender;
    private String lastUserMessage = "";
    private Flow.Subscription lastSubscription;

    static {
        Platform.setImplicitExit(false);
    }
    private final ActionBridge ideActionBridge;

    public AgentControlTopComponent() {
        initComponents();
        setName(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "CTL_AgentControlTopComponent"));
        setToolTipText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "HINT_AgentControlTopComponent"));
        /* set default model */
        var aiModels = SettingsProvider.getFlatModelsList();
        var modelsList = (DefaultComboBoxModel<AIModelLinck>) jSelectedModel.getModel();
        modelsList.removeAllElements();
        var lastDefaultModel = SettingsProvider.getDefaultModelName();
        for (var modelObj : aiModels) {
            modelsList.addElement(modelObj);
            if (lastDefaultModel.equals(modelObj.toString())) {
                jSelectedModel.setSelectedItem(modelObj);
                chatObject = OpenAiStreamingChatModel.builder()
                        .apiKey((String) modelObj.getProvider().get(ProviderOpenAi.PARAMETER_API_KEY))
                        .baseUrl((String) modelObj.getProvider().get(ProviderOpenAi.PARAMETER_URL))
                        .modelName(modelObj.getModelName())
                        .logRequests(true)
                        .logResponses(true)
                        .build();
                chatMemory = MessageWindowChatMemory.withMaxMessages(MAX_CHAT_MESSAGE_MEMORY);
                assistant = AiServices.builder(Assistant.class)
                        .streamingChatModel(chatObject)
                        .chatMemory(chatMemory)
                        .systemMessage(SettingsProvider.getSystemMessage())
                        .build();
            }
        }
        if (assistant == null) {
            jRunButton.setEnabled(false);
        }

        jPanelWeb.setLayout(new BorderLayout());
        final JFXPanel jfxPanel = new JFXPanel();
        jPanelWeb.removeAll();
        jPanelWeb.add(jfxPanel, BorderLayout.CENTER);
        ideActionBridge = new ActionBridge();
        Platform.runLater(() -> {
            try {
                webView = new WebView();
                jfxPanel.setScene(new Scene(webView));

                InputStream is = AgentControlTopComponent.class.getResourceAsStream("ui.html");

                String templateBody = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                webView.getEngine().loadContent(templateBody);
                webView.getEngine().getLoadWorker().stateProperty().addListener((obs, oldState, newState) -> {
                    if (newState == Worker.State.SUCCEEDED) {
                        JSObject window = (JSObject) webView.getEngine().executeScript("window");
                        window.setMember("javaBridge", ideActionBridge);
                    }
                });
            } catch (IOException ex) {
                webView.getEngine().loadContent("<html><body>Unable to load template</body></html>");
                Exceptions.printStackTrace(ex);
            }
        });

        htmlRender = new HtmlRender();

        renderTimer = new javax.swing.Timer(80, e -> flushBuffers());
        renderTimer.setCoalesce(true);
    }

    /**
     * This method is called from within the constructor to initialize the form. WARNING: Do NOT modify this code. The
     * content of this method is always regenerated by the Form Editor.
     */
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        jSplitPane1 = new javax.swing.JSplitPane();
        jPanelWeb = new javax.swing.JPanel();
        jLabel1 = new javax.swing.JLabel();
        jPanel1 = new javax.swing.JPanel();
        jSelectedModel = new javax.swing.JComboBox<>();
        jRunButton = new javax.swing.JButton();
        jScrollPane2 = new javax.swing.JScrollPane();
        jUserRequest = new javax.swing.JTextArea();
        jButton1 = new javax.swing.JButton();

        jSplitPane1.setDividerLocation(240);
        jSplitPane1.setOrientation(javax.swing.JSplitPane.VERTICAL_SPLIT);

        org.openide.awt.Mnemonics.setLocalizedText(jLabel1, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jLabel1.text")); // NOI18N

        javax.swing.GroupLayout jPanelWebLayout = new javax.swing.GroupLayout(jPanelWeb);
        jPanelWeb.setLayout(jPanelWebLayout);
        jPanelWebLayout.setHorizontalGroup(
            jPanelWebLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanelWebLayout.createSequentialGroup()
                .addGap(174, 174, 174)
                .addComponent(jLabel1)
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
        );
        jPanelWebLayout.setVerticalGroup(
            jPanelWebLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanelWebLayout.createSequentialGroup()
                .addContainerGap(120, Short.MAX_VALUE)
                .addComponent(jLabel1)
                .addGap(102, 102, 102))
        );

        jSplitPane1.setLeftComponent(jPanelWeb);

        org.openide.awt.Mnemonics.setLocalizedText(jRunButton, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jRunButton.text")); // NOI18N
        jRunButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jRunButtonActionPerformed(evt);
            }
        });

        jUserRequest.setColumns(20);
        jUserRequest.setRows(5);
        jScrollPane2.setViewportView(jUserRequest);

        org.openide.awt.Mnemonics.setLocalizedText(jButton1, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jButton1.text")); // NOI18N
        jButton1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jButton1ActionPerformed(evt);
            }
        });

        javax.swing.GroupLayout jPanel1Layout = new javax.swing.GroupLayout(jPanel1);
        jPanel1.setLayout(jPanel1Layout);
        jPanel1Layout.setHorizontalGroup(
            jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel1Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel1Layout.createSequentialGroup()
                        .addComponent(jScrollPane2)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                            .addComponent(jButton1, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                            .addComponent(jRunButton, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)))
                    .addGroup(jPanel1Layout.createSequentialGroup()
                        .addComponent(jSelectedModel, javax.swing.GroupLayout.PREFERRED_SIZE, 155, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addGap(0, 324, Short.MAX_VALUE)))
                .addContainerGap())
        );
        jPanel1Layout.setVerticalGroup(
            jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel1Layout.createSequentialGroup()
                .addGroup(jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(jScrollPane2, javax.swing.GroupLayout.PREFERRED_SIZE, 0, Short.MAX_VALUE)
                    .addGroup(jPanel1Layout.createSequentialGroup()
                        .addComponent(jRunButton)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                        .addComponent(jButton1)
                        .addGap(0, 0, Short.MAX_VALUE)))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(jSelectedModel, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addContainerGap())
        );

        jSplitPane1.setRightComponent(jPanel1);

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(this);
        this.setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jSplitPane1)
                .addContainerGap())
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jSplitPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 379, Short.MAX_VALUE)
                .addContainerGap())
        );
    }// </editor-fold>//GEN-END:initComponents

    public void startRendering() {
        synchronized (bufferLock) {
            thoughtBuffer.setLength(0);
            responseBuffer.setLength(0);
        }
        renderTimer.start();
    }

    public String getLastResponse() {
        return responseBuffer.toString();
    }

    public void stopRendering() {
        renderTimer.stop();
        flushBuffers();
        if (lastSubscription != null) {
            lastSubscription.cancel();
        }
        lastSubscription = null;
    }

    private static String toJsString(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '\\' ->
                    sb.append("\\\\");
                case '"' ->
                    sb.append("\\\"");
                case '\n' ->
                    sb.append("\\n");
                case '\r' ->
                    sb.append("\\r");
                case '\t' ->
                    sb.append("\\t");
                case '\u2028' ->
                    sb.append("\\u2028");
                case '\u2029' ->
                    sb.append("\\u2029");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append("\"").toString();
    }

    public void updateHtml(String message, int rowNumber) {
        try {
            String script;
            if (message == null) {
                return;
            }
            if (rowNumber > 0) {
                String rowId = "responseRow_" + rowNumber;
                script = "(function() {"
                        + "  var row = document.getElementById('" + rowId + "');"
                        + "  row.innerHTML = " + toJsString(message) + ";"
                        + "})();";
            } else {
                script = "(function() {"
                        + "  var row = document.getElementById('body');"
                        + "  var div = document.createElement('div');"
                        + "  div.innerHTML = " + toJsString(message) + ";"
                        + "  row.appendChild(div);"
                        + "})();";
            }
            webView.getEngine().executeScript(script);
        } catch (Exception ex) {
            Exceptions.printStackTrace(ex);
        }
    }

    public void flushBuffers() {
        String thougthMessage, responseMessage;
        synchronized (bufferLock) {
            thougthMessage = thoughtBuffer.toString();
            responseMessage = responseBuffer.toString();
        }
        if (!thougthMessage.isEmpty() || !responseMessage.isEmpty()) {
            updateUiMessage(thougthMessage, responseMessage);
        }

    }

    public void updateUiMessage(String thougthMessage, String responseMessage) {
        Platform.runLater(() -> {
            Document doc = webView.getEngine().getDocument();
            if (doc == null) {
                return;
            }
            org.w3c.dom.Element row = doc.getElementById("responseRow_" + rowAssigned);

            InputStream is = AgentControlTopComponent.class.getResourceAsStream("ui_row.html");
            String html;
            try {
                html = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                html = html.replace("{{thoughtHTML}}", htmlRender.toHtml(thougthMessage))
                        .replace("{{userMessage}}", lastUserMessage)
                        .replace("{{messageHTML}}", htmlRender.toHtml(responseMessage))
                        .replace("{{tokenUsed}}", "0")
                        .replace("{{executeTime}}", "0");
                updateHtml(html, rowAssigned);
            } catch (IOException ex) {
                Exceptions.printStackTrace(ex);
            }
        });
    }

    public void setErrorMessage(String message) {
        Platform.runLater(() -> {
            Document doc = webView.getEngine().getDocument();
            org.w3c.dom.Element row = doc.getElementById("responseRow_" + rowAssigned);
            try {
                String html = "<div class='error'>" + htmlRender.toHtml(message) + "</div>";
                updateHtml(html, rowAssigned);
            } catch (Exception ex) {
                Exceptions.printStackTrace(ex);
            }
        });
    }

    public int reserveRow() {
        rowAssigned++;
        Platform.runLater(() -> {
            InputStream is = AgentControlTopComponent.class.getResourceAsStream("ui_row_wrapper .html");
            String html;
            try {
                html = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                html = html.replace("{{RowNamber}}", String.valueOf(rowAssigned))
                        .replace("{{RowData}}", "");
                updateHtml(html, 0);
            } catch (IOException ex) {
                Exceptions.printStackTrace(ex);
            }
        });
        return rowAssigned;
    }

    public void sendUILock() {
        jRunButton.setEnabled(false);
        jRunButton.setText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jRunButton.text_running"));
    }

    public void senUIUnLock() {
        jRunButton.setEnabled(true);
        jRunButton.setText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jRunButton.text"));
        stopRendering();
    }

    private void jRunButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jRunButtonActionPerformed
        if (jUserRequest.getText().isEmpty()) {
            setErrorMessage("Empty prompt");
            return;
        }
        sendUILock();
        this.reserveRow();
        lastUserMessage = jUserRequest.getText();
        startRendering();

        assistant.chatFlow(lastUserMessage).subscribe(new Flow.Subscriber<>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                lastSubscription = subscription;
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(AiServiceStreamingEvent item) {
                switch (item) {
                    case AiServiceStreamingEvent.PartialResponseEvent partila -> {
                        synchronized (bufferLock) {
                            responseBuffer.append(partila.partialResponse().text());
                        }
                    }
                    case AiServiceStreamingEvent.PartialThinkingEvent partila -> {
                        synchronized (bufferLock) {
                            responseBuffer.append(partila.partialThinking().text());
                        }
                    }
                    default -> {
                    }
                }
            }

            @Override

            public void onError(Throwable throwable) {
                System.err.println(throwable.getMessage());
                setErrorMessage("Some error");
                setErrorMessage(throwable.getMessage());
                senUIUnLock();
            }

            @Override
            public void onComplete() {
                senUIUnLock();
            }
        });
        updateUiMessage("", "");
    }//GEN-LAST:event_jRunButtonActionPerformed

    private void jButton1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jButton1ActionPerformed
        Platform.runLater(() -> {
            try {
                String html = (String) webView.getEngine().executeScript("document.documentElement.outerHTML");
                EditorTab.opentNewTab(html);
            } catch (IOException ex) {
                Exceptions.printStackTrace(ex);
            }
        });
    }//GEN-LAST:event_jButton1ActionPerformed

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton jButton1;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JPanel jPanel1;
    private javax.swing.JPanel jPanelWeb;
    public javax.swing.JButton jRunButton;
    private javax.swing.JScrollPane jScrollPane2;
    private javax.swing.JComboBox<AIModelLinck> jSelectedModel;
    private javax.swing.JSplitPane jSplitPane1;
    public javax.swing.JTextArea jUserRequest;
    // End of variables declaration//GEN-END:variables

    @Override
    public void componentOpened() {
        // TODO add custom code on component opening
    }

    @Override
    public void componentClosed() {
        stopRendering();
    }

    void writeProperties(java.util.Properties p) {
        // better to version settings since initial version as advocated at
        // http://wiki.apidesign.org/wiki/PropertyFiles
        p.setProperty("version", "1.0");
        // TODO store your settings
    }

    void readProperties(java.util.Properties p) {
        String version = p.getProperty("version");
        // TODO read your settings according to their version
    }
}
