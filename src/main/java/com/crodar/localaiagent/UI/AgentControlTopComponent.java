package com.crodar.localaiagent.UI;

import com.crodar.localaiagent.service.Assistant;
import com.crodar.localaiagent.settings.AIModelLinck;
import com.crodar.localaiagent.settings.ProviderOpenAi;
import com.crodar.localaiagent.settings.SettingsProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.PartialThinking;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.TokenStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import javax.swing.DefaultComboBoxModel;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import javax.swing.text.html.HTMLDocument;
import org.netbeans.api.settings.ConvertAsProperties;
import org.openide.util.Exceptions;
import org.openide.windows.TopComponent;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.data.MutableDataSet;
import java.util.Map;
import javax.swing.JScrollBar;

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
    private final HTMLDocument doc;
    private Assistant assistant;
    private MessageWindowChatMemory chatMemory;
    private static final int MAX_CHAT_MESSAGE_MEMORY = 20;
    private int rowAssigned = 0;
    private final Parser mmParser;
    private final HtmlRenderer htmlRenderer;

    private final StringBuilder thoughtBuffer = new StringBuilder();
    private final StringBuilder responseBuffer = new StringBuilder();
    private final Object bufferLock = new Object();
    private final javax.swing.Timer renderTimer;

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

        //jAgentResponse.setContentType("text/html");
        InputStream is = AgentControlTopComponent.class.getResourceAsStream("ui.html");
        try {
            String templateBody = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            jAgentResponse.setText(templateBody);
        } catch (IOException ex) {
            jAgentResponse.setText("<html><body>Unable to load template</body></html>");
            Exceptions.printStackTrace(ex);
        }
        doc = (HTMLDocument) jAgentResponse.getDocument();

        MutableDataSet options = new MutableDataSet();
        // Экранируем любые сырые HTML-теги, которые могут быть в Markdown от LLM
        options.set(HtmlRenderer.ESCAPE_HTML, true);
        // Можно также отключить распознавание HTML-блоков парсером
        options.set(Parser.HTML_BLOCK_PARSER, false);

        mmParser = Parser.builder(options).build();
        htmlRenderer = HtmlRenderer.builder(options).build();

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
        jScrollPane3 = new javax.swing.JScrollPane();
        jAgentResponse = new javax.swing.JEditorPane();
        jPanel1 = new javax.swing.JPanel();
        jSelectedModel = new javax.swing.JComboBox<>();
        jRunButton = new javax.swing.JButton();
        jScrollPane2 = new javax.swing.JScrollPane();
        jUserRequest = new javax.swing.JTextArea();

        jSplitPane1.setDividerLocation(200);
        jSplitPane1.setOrientation(javax.swing.JSplitPane.VERTICAL_SPLIT);

        jAgentResponse.setEditable(false);
        jAgentResponse.setBackground(new java.awt.Color(255, 255, 255));
        jAgentResponse.setContentType("text/html"); // NOI18N
        jAgentResponse.setText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jAgentResponse.text")); // NOI18N
        jAgentResponse.setDoubleBuffered(true);
        jScrollPane3.setViewportView(jAgentResponse);

        jSplitPane1.setLeftComponent(jScrollPane3);

        org.openide.awt.Mnemonics.setLocalizedText(jRunButton, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jRunButton.text")); // NOI18N
        jRunButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jRunButtonActionPerformed(evt);
            }
        });

        jUserRequest.setColumns(20);
        jUserRequest.setRows(5);
        jScrollPane2.setViewportView(jUserRequest);

        javax.swing.GroupLayout jPanel1Layout = new javax.swing.GroupLayout(jPanel1);
        jPanel1.setLayout(jPanel1Layout);
        jPanel1Layout.setHorizontalGroup(
            jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel1Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel1Layout.createSequentialGroup()
                        .addComponent(jScrollPane2, javax.swing.GroupLayout.DEFAULT_SIZE, 310, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(jRunButton))
                    .addGroup(jPanel1Layout.createSequentialGroup()
                        .addComponent(jSelectedModel, javax.swing.GroupLayout.PREFERRED_SIZE, 155, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addGap(0, 0, Short.MAX_VALUE)))
                .addContainerGap())
        );
        jPanel1Layout.setVerticalGroup(
            jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel1Layout.createSequentialGroup()
                .addGroup(jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(jScrollPane2, javax.swing.GroupLayout.DEFAULT_SIZE, 249, Short.MAX_VALUE)
                    .addGroup(jPanel1Layout.createSequentialGroup()
                        .addComponent(jRunButton)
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
                .addComponent(jSplitPane1)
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
        flushBuffers();          // финальный рендер
    }

    public void appendThoughtToken(String token) {
        synchronized (bufferLock) {
            thoughtBuffer.append(token);
            //System.out.println("Append thought: " + token);
        }
    }

    public void appendResponseToken(String token) {
        synchronized (bufferLock) {
            responseBuffer.append(token);
            //System.out.println(System.currentTimeMillis() + " Append response: " + token);
        }
    }

    public void flushBuffers() {
        String thougthMessage, tesponseMessage;
        synchronized (bufferLock) {
            thougthMessage = thoughtBuffer.toString();
            tesponseMessage = responseBuffer.toString();
        }
        SwingUtilities.invokeLater(() -> {
            Element row = doc.getElement("responseRow_" + rowAssigned);
            try {
                JScrollBar bar = jScrollPane3.getVerticalScrollBar();
                boolean wasAtBottom = bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - 10;
                if (!thougthMessage.isEmpty()) {
                    String html = htmlRenderer.render(mmParser.parse(thougthMessage));
                    doc.setInnerHTML(row.getElement(0), html);
                }
                if (!tesponseMessage.isEmpty()) {
                    String html = htmlRenderer.render(mmParser.parse(tesponseMessage));
                    doc.setInnerHTML(row.getElement(1), html);
                }
                if (wasAtBottom) {
                    jAgentResponse.setCaretPosition(jAgentResponse.getDocument().getLength());
                }
            } catch (BadLocationException | IOException ex) {
                Exceptions.printStackTrace(ex);
            }
        });
    }

    public void setErrorMessage(String message) {
        SwingUtilities.invokeLater(() -> {
            Element row = doc.getElement("responseRow_" + rowAssigned);
            try {
                String html = htmlRenderer.render(mmParser.parse(message));
                doc.insertBeforeEnd(row, "<div class='error'>" + html + "</div>");
            } catch (BadLocationException | IOException ex) {
                Exceptions.printStackTrace(ex);
            }
        });
    }

    public int reserveRow() {
        rowAssigned++;
        SwingUtilities.invokeLater(() -> {
            Element body = doc.getElement("body");
            try {
                doc.insertBeforeEnd(body, "<div class='aRow' id='responseRow_" + rowAssigned
                        + "'><div class='thought'><span></span></div>"
                        + "<div class='message'><span></span></div>"
                        + "</div>");
            } catch (BadLocationException | IOException ex) {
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
            return;
        }
        sendUILock();
        this.reserveRow();
        final String userRequest = jUserRequest.getText();
        startRendering();
        new Thread(() -> {
            try {
                TokenStream tokenStream = assistant.chat(userRequest);
                tokenStream.onPartialThinking((PartialThinking response) -> this.appendThoughtToken(response.text()));
                //tokenStream.onPartialThinkingWithContext((PartialThinking response, PartialThinkingContext contex) -> this.appendThoughtMessage(response.text()));
                tokenStream.onPartialResponse((String partialResponse) -> this.appendResponseToken(partialResponse));
                //tokenStream.onPartialResponseWithContext((PartialResponse partialResponse, PartialResponseContext contex) -> this.appendResponseMessage(partialResponse.text()));
                tokenStream.onCompleteResponse((ChatResponse response) -> {
                    this.senUIUnLock();
                });
                tokenStream.onError((Throwable error) -> {
                    System.err.println(error.getMessage());
                    setErrorMessage("Some error");
                    setErrorMessage(error.getMessage());
                    this.senUIUnLock();
                });

                tokenStream.start();
            } catch (RuntimeException ex) {
                setErrorMessage("Some error");
                setErrorMessage(ex.getMessage());
                Exceptions.printStackTrace(ex);
                senUIUnLock();
            }

        }, "agent-streamer").start();
    }//GEN-LAST:event_jRunButtonActionPerformed

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JEditorPane jAgentResponse;
    private javax.swing.JPanel jPanel1;
    public javax.swing.JButton jRunButton;
    private javax.swing.JScrollPane jScrollPane2;
    private javax.swing.JScrollPane jScrollPane3;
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
