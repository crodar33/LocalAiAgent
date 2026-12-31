package com.crodar.localaiagent.UI;

import com.crodar.localaiagent.provider.Provider;
import com.crodar.localaiagent.provider.ProviderRegistry;
import com.crodar.localaiagent.service.ActionBridge;
import com.crodar.localaiagent.service.RequestStateMachine;
import com.crodar.localaiagent.service.EditorTab;
import com.crodar.localaiagent.service.resources.ResourceRegistry;
import com.crodar.localaiagent.service.resources.GrantedResource;
import com.crodar.localaiagent.service.resources.Resource;
import com.crodar.localaiagent.service.projects.ProjectRegistry;
import com.crodar.localaiagent.service.projects.ProjectResource;
import com.crodar.localaiagent.service.projects.RegisteredProject;
import com.crodar.localaiagent.settings.AIModelLink;
import com.crodar.localaiagent.settings.SettingsProvider;
import com.crodar.localaiagent.service.sound.SoundNotificationPlayer;
import java.awt.event.ItemEvent;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.swing.AbstractAction;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListModel;
import javax.swing.SwingUtilities;
import javax.swing.undo.UndoManager;
import javafx.application.Platform;
import org.netbeans.api.project.Project;
import org.netbeans.api.settings.ConvertAsProperties;
import org.openide.filesystems.FileObject;
import org.openide.util.Exceptions;
import org.openide.windows.TopComponent;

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

    private static final int USER_REQUEST_UNDO_LIMIT = 30;
    private final UndoManager userRequestUndoManager = new UndoManager();
    protected final javax.swing.Timer requestStateTimer = new javax.swing.Timer(80, e -> processRequestState());
    private final RequestStateMachine requestStateMachine = new RequestStateMachine();
    private final Queue<RequestEvent> requestEvents = new ConcurrentLinkedQueue<>();
    private String pendingErrorMessage = "";
    protected final AgentControlDnd dnd;
    protected final AgentControlResultRender resultRender;
    protected final ResourceRegistry resourceRegistry = new ResourceRegistry();
    protected final ProjectRegistry projectRegistry = new ProjectRegistry();
    protected final ActionBridge ideActionBridge = new ActionBridge();
    protected final DefaultListModel<Resource> addedFiles = new DefaultListModel<>();
    private final javax.swing.JPopupMenu resourceContextMenu = new javax.swing.JPopupMenu();
    // Retained for the future Delete and read-only menu actions.
    private Resource contextMenuResource;
    protected String lastUserMessage = "";
    private static volatile AgentControlTopComponent lastOpenedAgent;
    protected Provider aiProvider;
    protected Provider aiProviderTmp;
    private record RequestEvent(RequestStateMachine.Event type, String message) {
    }

    static {
        Platform.setImplicitExit(false);
    }

    public AgentControlTopComponent() {
        initComponents();
        initUserRequestUndoManager();
        initResourceListBehavior();
        jUserRequest.addMouseWheelListener(this::jUserRequestMouseWheel);
        // The resource registry computes display paths through the project
        // registry (safe-name scheme); wire it once for the whole window.
        resourceRegistry.setProjectRegistry(projectRegistry);
        setName(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "CTL_AgentControlTopComponent"));
        setToolTipText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "HINT_AgentControlTopComponent"));

        /* fill models for select */
        var modelsList = (DefaultComboBoxModel<AIModelLink>) jSelectedModel.getModel();
        modelsList.removeAllElements();
        var lastDefaultModel = SettingsProvider.getDefaultModelName();
        for (var modelObj : SettingsProvider.getFlatModelsList()) {
            modelsList.addElement(modelObj);
            if (lastDefaultModel.equals(modelObj.toString())) {
                jSelectedModel.setSelectedItem(modelObj);
            }
        }

        initAiModel();
        requestStateTimer.setCoalesce(true);
        dnd = new AgentControlDnd(new AgentControlDnd.DropHandler() {
            @Override
            public boolean addProject(Project project) {
                return addProjectFromDrop(project);
            }

            @Override
            public boolean addResource(FileObject file) {
                return addContextFile(file);
            }
        });
        resultRender = new AgentControlResultRender(jPanelWeb, ideActionBridge, dnd::install);
        jFilesPanel.setVisible(false);
        jLinkedProjectTitle.setVisible(false);
        jStopButton.setEnabled(false);
        requestStateTimer.start();
    }

    private void initUserRequestUndoManager() {
        userRequestUndoManager.setLimit(USER_REQUEST_UNDO_LIMIT);
        jUserRequest.getDocument().addUndoableEditListener(userRequestUndoManager);

        javax.swing.InputMap inputMap = jUserRequest.getInputMap(
                javax.swing.JComponent.WHEN_FOCUSED);
        inputMap.put(javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_Z,
                java.awt.event.InputEvent.CTRL_DOWN_MASK), "undoUserRequest");
        inputMap.put(javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_Y,
                java.awt.event.InputEvent.CTRL_DOWN_MASK), "redoUserRequest");

        jUserRequest.getActionMap().put("undoUserRequest", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                if (userRequestUndoManager.canUndo()) {
                    userRequestUndoManager.undo();
                }
            }
        });
        jUserRequest.getActionMap().put("redoUserRequest", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                if (userRequestUndoManager.canRedo()) {
                    userRequestUndoManager.redo();
                }
            }
        });
    }

    /**
     * This method is called from within the constructor to initialize the form.
     * WARNING: Do NOT modify this code. The content of this method is always
     * regenerated by the Form Editor.
     */
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {
        java.awt.GridBagConstraints gridBagConstraints;

        jSplitPane1 = new javax.swing.JSplitPane();
        jPanelWeb = new javax.swing.JPanel();
        jLabel1 = new javax.swing.JLabel();
        JPanelUserUi = new javax.swing.JPanel();
        jSplitRequestFIles = new javax.swing.JSplitPane();
        jPromptPanel = new javax.swing.JPanel();
        label3 = new java.awt.Label();
        jScrollPane2 = new javax.swing.JScrollPane();
        jUserRequest = new javax.swing.JTextArea();
        jFilesPanel = new javax.swing.JPanel();
        label4 = new java.awt.Label();
        jScrollPane1 = new javax.swing.JScrollPane();
        jAddedResoursesList = new javax.swing.JList<>();
        jActionPanel = new javax.swing.JPanel();
        jRunButton = new javax.swing.JButton();
        jButton1 = new javax.swing.JButton();
        jAutoScroll = new javax.swing.JCheckBox();
        jStopButton = new javax.swing.JButton();
        jSettingsPanel = new javax.swing.JPanel();
        jUseToolchain = new javax.swing.JCheckBox();
        jThinkLevel = new javax.swing.JComboBox<>();
        label2 = new java.awt.Label();
        jSelectedModel = new javax.swing.JComboBox<>();
        label1 = new java.awt.Label();
        jLinkedProjectTitle = new javax.swing.JLabel();
        jModelStatus = new javax.swing.JPanel();

        jSplitPane1.setOrientation(javax.swing.JSplitPane.VERTICAL_SPLIT);
        jSplitPane1.setResizeWeight(1.0);

        org.openide.awt.Mnemonics.setLocalizedText(jLabel1, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jLabel1.text")); // NOI18N

        javax.swing.GroupLayout jPanelWebLayout = new javax.swing.GroupLayout(jPanelWeb);
        jPanelWeb.setLayout(jPanelWebLayout);
        jPanelWebLayout.setHorizontalGroup(
            jPanelWebLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanelWebLayout.createSequentialGroup()
                .addGap(162, 162, 162)
                .addComponent(jLabel1)
                .addContainerGap(411, Short.MAX_VALUE))
        );
        jPanelWebLayout.setVerticalGroup(
            jPanelWebLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanelWebLayout.createSequentialGroup()
                .addGap(54, 54, 54)
                .addComponent(jLabel1)
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
        );

        jSplitPane1.setLeftComponent(jPanelWeb);
        jPanelWeb.getAccessibleContext().setAccessibleName(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jPanelWeb.AccessibleContext.accessibleName")); // NOI18N
        jPanelWeb.getAccessibleContext().setAccessibleDescription(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jPanelWeb.AccessibleContext.accessibleDescription")); // NOI18N

        JPanelUserUi.setLayout(new java.awt.GridBagLayout());

        jSplitRequestFIles.setDividerLocation(300);
        jSplitRequestFIles.setResizeWeight(1.0);

        jPromptPanel.setLayout(new java.awt.BorderLayout());

        label3.setText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.label3.text")); // NOI18N
        jPromptPanel.add(label3, java.awt.BorderLayout.PAGE_START);

        jUserRequest.setColumns(20);
        jUserRequest.setLineWrap(true);
        jUserRequest.setRows(5);
        jScrollPane2.setViewportView(jUserRequest);

        jPromptPanel.add(jScrollPane2, java.awt.BorderLayout.CENTER);

        jSplitRequestFIles.setLeftComponent(jPromptPanel);

        jFilesPanel.setMinimumSize(new java.awt.Dimension(200, 37));
        jFilesPanel.setLayout(new java.awt.BorderLayout());

        label4.setText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.label4.text")); // NOI18N
        jFilesPanel.add(label4, java.awt.BorderLayout.PAGE_START);

        jAddedResoursesList.setModel(addedFiles);
        jScrollPane1.setViewportView(jAddedResoursesList);

        jFilesPanel.add(jScrollPane1, java.awt.BorderLayout.CENTER);

        jSplitRequestFIles.setRightComponent(jFilesPanel);

        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.fill = java.awt.GridBagConstraints.BOTH;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.weighty = 1.0;
        JPanelUserUi.add(jSplitRequestFIles, gridBagConstraints);

        jActionPanel.setLayout(new java.awt.GridBagLayout());

        org.openide.awt.Mnemonics.setLocalizedText(jRunButton, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jRunButton.text")); // NOI18N
        jRunButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jRunButtonActionPerformed(evt);
            }
        });
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 1;
        gridBagConstraints.ipadx = 35;
        gridBagConstraints.ipady = 48;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gridBagConstraints.insets = new java.awt.Insets(10, 0, 0, 0);
        jActionPanel.add(jRunButton, gridBagConstraints);

        org.openide.awt.Mnemonics.setLocalizedText(jButton1, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jButton1.text")); // NOI18N
        jButton1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jButton1ActionPerformed(evt);
            }
        });
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 3;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gridBagConstraints.insets = new java.awt.Insets(6, 0, 6, 0);
        jActionPanel.add(jButton1, gridBagConstraints);

        org.openide.awt.Mnemonics.setLocalizedText(jAutoScroll, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jAutoScroll.text")); // NOI18N
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        jActionPanel.add(jAutoScroll, gridBagConstraints);

        org.openide.awt.Mnemonics.setLocalizedText(jStopButton, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jStopButton.text")); // NOI18N
        jStopButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jStopButtonActionPerformed(evt);
            }
        });
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 2;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.ipadx = 10;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gridBagConstraints.insets = new java.awt.Insets(6, 0, 0, 0);
        jActionPanel.add(jStopButton, gridBagConstraints);

        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 1;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.fill = java.awt.GridBagConstraints.VERTICAL;
        JPanelUserUi.add(jActionPanel, gridBagConstraints);

        jSettingsPanel.setLayout(new java.awt.GridBagLayout());

        org.openide.awt.Mnemonics.setLocalizedText(jUseToolchain, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jUseToolchain.text")); // NOI18N
        jUseToolchain.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                jUseToolchainActionPerformed(evt);
            }
        });
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 5;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(1, 6, 0, 227);
        jSettingsPanel.add(jUseToolchain, gridBagConstraints);

        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 4;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gridBagConstraints.insets = new java.awt.Insets(0, 10, 0, 0);
        jSettingsPanel.add(jThinkLevel, gridBagConstraints);

        label2.setText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.label2.text")); // NOI18N
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 3;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gridBagConstraints.insets = new java.awt.Insets(0, 10, 0, 0);
        jSettingsPanel.add(label2, gridBagConstraints);

        jSelectedModel.addItemListener(new java.awt.event.ItemListener() {
            public void itemStateChanged(java.awt.event.ItemEvent evt) {
                jSelectedModelItemStateChanged(evt);
            }
        });
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 1;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.ipadx = 83;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gridBagConstraints.insets = new java.awt.Insets(0, 10, 0, 0);
        jSettingsPanel.add(jSelectedModel, gridBagConstraints);

        label1.setText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.label1.text")); // NOI18N
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        jSettingsPanel.add(label1, gridBagConstraints);

        org.openide.awt.Mnemonics.setLocalizedText(jLinkedProjectTitle, org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jLinkedProjectTitle.text")); // NOI18N
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 1;
        gridBagConstraints.gridy = 1;
        gridBagConstraints.gridwidth = 5;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gridBagConstraints.insets = new java.awt.Insets(6, 10, 0, 0);
        jSettingsPanel.add(jLinkedProjectTitle, gridBagConstraints);

        jModelStatus.setMaximumSize(new java.awt.Dimension(26, 26));
        jModelStatus.setMinimumSize(new java.awt.Dimension(26, 26));
        jModelStatus.setPreferredSize(new java.awt.Dimension(26, 26));
        jModelStatus.setRequestFocusEnabled(false);
        jModelStatus.setLayout(new java.awt.GridLayout(1, 0));
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 2;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.NORTHWEST;
        gridBagConstraints.insets = new java.awt.Insets(0, 6, 0, 0);
        jSettingsPanel.add(jModelStatus, gridBagConstraints);

        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 1;
        gridBagConstraints.gridwidth = 2;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        JPanelUserUi.add(jSettingsPanel, gridBagConstraints);

        jSplitPane1.setRightComponent(JPanelUserUi);

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(this);
        this.setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jSplitPane1))
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jSplitPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 498, Short.MAX_VALUE))
        );
    }// </editor-fold>//GEN-END:initComponents

    private void initResourceListBehavior() {
        jAddedResoursesList.setCellRenderer(new ResourceListCellRenderer());
        jAddedResoursesList.setFixedCellHeight(-1);
        jScrollPane1.setHorizontalScrollBarPolicy(
                javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        jScrollPane1.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent evt) {
                updateResourceListCellWidth();
            }
        });
        jSplitRequestFIles.addPropertyChangeListener(javax.swing.JSplitPane.DIVIDER_LOCATION_PROPERTY,
                evt -> updateResourceListCellWidth());
        updateResourceListCellWidth();
        resourceContextMenu.add(new javax.swing.JMenuItem(
                org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class,
                        "AgentControlTopComponent.resourceDelete")));
        resourceContextMenu.add(new javax.swing.JMenuItem(
                org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class,
                        "AgentControlTopComponent.resourceReadOnly")));
        jAddedResoursesList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mousePressed(java.awt.event.MouseEvent evt) {
                showResourceContextMenu(evt);
            }

            @Override
            public void mouseReleased(java.awt.event.MouseEvent evt) {
                showResourceContextMenu(evt);
            }
        });
    }

    private void updateResourceListCellWidth() {
        int width = jScrollPane1.getViewport().getWidth();
        if (width <= 0) {
            width = ResourceListCellRenderer.DEFAULT_CELL_WIDTH;
        }
        if (jAddedResoursesList.getFixedCellWidth() != width) {
            jAddedResoursesList.setFixedCellWidth(width);
        }
        jAddedResoursesList.revalidate();
        jAddedResoursesList.repaint();
        jScrollPane1.revalidate();
        jScrollPane1.repaint();
    }

    private void showResourceContextMenu(java.awt.event.MouseEvent evt) {
        if (!evt.isPopupTrigger() && evt.getButton() != java.awt.event.MouseEvent.BUTTON3) {
            return;
        }
        if (resourceContextMenu.isVisible()) {
            return;
        }
        int index = jAddedResoursesList.locationToIndex(evt.getPoint());
        if (index < 0) {
            return;
        }
        java.awt.Rectangle bounds = jAddedResoursesList.getCellBounds(index, index);
        if (bounds == null || !bounds.contains(evt.getPoint())) {
            return;
        }
        jAddedResoursesList.setSelectedIndex(index);
        contextMenuResource = jAddedResoursesList.getModel().getElementAt(index);
        resourceContextMenu.show(jAddedResoursesList, evt.getX(), evt.getY());
    }

    private void jUserRequestMouseWheel(java.awt.event.MouseWheelEvent evt) {
        if (evt.isConsumed()) {
            return;
        }
        if (!evt.isControlDown()) {
            jUserRequest.getParent().dispatchEvent(evt);
            return;
        }
        int rotation = evt.getWheelRotation();
        if (rotation == 0) {
            return;
        }
        java.awt.Font font = jUserRequest.getFont();
        float newSize = font.getSize2D() + (rotation < 0 ? 1.0f : -1.0f);
        if (newSize > 0) {
            jUserRequest.setFont(font.deriveFont(newSize));
        }
        evt.consume();
    }

    public void startRendering() {
        if (aiProvider == null) {
            return;
        }
        aiProvider.resetBuffers();
        if (!requestStateTimer.isRunning()) {
            requestStateTimer.start();
        }
    }

    public void stopRendering() {
        flushBuffers();
        if (aiProvider != null) {
            aiProvider.stopCommunication();
        }
    }

    public void flushBuffers() {
        if (aiProvider == null) {
            return;
        }
        Provider.AiResults results = aiProvider.getResults();
        if (!results.response().isEmpty() || !results.thought().isEmpty()) {
            updateUiMessage(results.thought(), results.response());
        }
    }

    public void updateUiMessage(String thoughtMessage, String responseMessage) {
        long responseTime = aiProvider.getResponseTime();
        long elapsedSeconds = responseTime > 0
                ? Math.max(0, (System.currentTimeMillis() - responseTime) / 1000L)
                : 0L;
        resultRender.updateUiMessage(thoughtMessage, responseMessage,
                aiProvider.getResponseTokens(), aiProvider.getContextTokenLimit(),
                elapsedSeconds, jAutoScroll.isSelected());
    }

    public void sendUILock() {
        requireEdt();
        jRunButton.setEnabled(false);
        jRunButton.setText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jRunButton.text_running"));
        jSelectedModel.setEnabled(false);
        jStopButton.setEnabled(true);
    }

    public void sendUIUnLock() {
        requireEdt();
        if (!requestStateMachine.canReturnToIdle()) {
            return;
        }
        try {
            if (requestStateMachine.getState() == RequestStateMachine.State.ERROR_FINISHING
                    && pendingErrorMessage != null && !pendingErrorMessage.isBlank()) {
                resultRender.setErrorMessage(pendingErrorMessage);
            }
            if (requestStateMachine.getState() != RequestStateMachine.State.CANCELLING) {
                playCompletionSound();
            }
            stopRendering();
        } catch (RuntimeException ex) {
            Exceptions.printStackTrace(ex);
        } finally {
            requestEvents.clear();
            pendingErrorMessage = "";
            requestStateMachine.transition(RequestStateMachine.Event.RETURN_TO_IDLE);
            unlockUi();
        }
    }

    private void unlockUi() {
        jRunButton.setEnabled(true);
        jRunButton.setText(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class, "AgentControlTopComponent.jRunButton.text"));
        jSelectedModel.setEnabled(true);
        jStopButton.setEnabled(false);
    }

    private void processRequestState() {
        requireEdt();

        if (requestStateMachine.canReturnToIdle()) {
            sendUIUnLock();
        } else {
            RequestEvent event = requestEvents.poll();
            if (event != null) {
                RequestStateMachine.State previous = requestStateMachine.getState();
                RequestStateMachine.State next = requestStateMachine.transition(event.type());
                if (next != previous) {
                    switch (next) {
                        case STARTING -> startAgent(event.message());
                        case ERROR_FINISHING -> pendingErrorMessage = event.message();
                        default -> {
                            // Other transitions do not require additional setup.
                        }
                    }
                }
            }
            if (requestStateMachine.getState() == RequestStateMachine.State.RUNNING) {
                flushBuffers();
            }
        }
    }

    private void startAgent(String prompt) {
        try {
            if (aiProviderTmp != null) {
                // The temporary provider uses the shared registries, so grants survive the swap.
                aiProvider = aiProviderTmp;
                aiProviderTmp = null;
            }
            if (aiProvider == null) {
                throw new IllegalStateException("No agent provider is available");
            }
            pendingErrorMessage = "";
            lastUserMessage = prompt;
            resultRender.reserveRow(lastUserMessage);
            startRendering();

            Provider.ThinkLevelDisplay thinkLevel = (Provider.ThinkLevelDisplay) jThinkLevel.getSelectedItem();
            aiProvider.getToolProvider().reloadFileFilters();
            aiProvider.setReasoningEffort(thinkLevel == null ? null : thinkLevel.value());
            aiProvider.request(lastUserMessage, new Provider.UIUpdate() {
                @Override
                public void onComplete() {
                    enqueueRequestEvent(new RequestEvent(RequestStateMachine.Event.COMPLETED, ""));
                }

                @Override
                public void onError(String message) {
                    enqueueRequestEvent(new RequestEvent(RequestStateMachine.Event.FAILED, message));
                }
            });
            requestStateMachine.transition(RequestStateMachine.Event.STARTED);
            updateUiMessage("", "");
        } catch (RuntimeException ex) {
            pendingErrorMessage = errorMessage(ex);
            requestStateMachine.transition(RequestStateMachine.Event.FAILED);
            Exceptions.printStackTrace(ex);
        }
    }

    private void enqueueRequestEvent(RequestEvent event) {
        requestEvents.add(event);
    }

    private static void requireEdt() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("UI request lifecycle methods must be called on the Swing EDT");
        }
    }

    private static String errorMessage(Throwable throwable) {
        return throwable.getMessage() == null ? throwable.toString() : throwable.getMessage();
    }

    private void playCompletionSound() {
        if (!SettingsProvider.isSoundNotificationEnabled()) {
            return;
        }
        String customSoundPath = SettingsProvider.getCustomSoundPath();
        String soundVariant = SettingsProvider.getSoundVariant();
        try {
            if (customSoundPath != null && !customSoundPath.isBlank()) {
                SoundNotificationPlayer.playCustomWithFallback(customSoundPath, soundVariant);
            } else {
                SoundNotificationPlayer.playPreset(soundVariant);
            }
        } catch (RuntimeException ex) {
            Exceptions.printStackTrace(ex);
            SoundNotificationPlayer.playPreset(SettingsProvider.DEFAULT_SOUND_VARIANT);
        }
    }

    /**
     * Builds a provider for the given model, injects the shared resource and
     * project registries (grants and the project list survive provider
     * rebuilds), carries over the current toolchain checkbox state and
     * initializes it.
     */
    private Provider buildProvider(AIModelLink modelObj) {
        Provider provider = ProviderRegistry.build((String) modelObj.getProvider().get("type"));
        provider.setResourceRegistry(resourceRegistry);
        provider.setProjectRegistry(projectRegistry);
        provider.init(modelObj);
        // Tools are disabled by default in LocalToolProvider; carry over the
        // checkbox state so a rebuilt provider does not silently lose the
        // toolchain (the agent then claims it has no file access at all).
        provider.getToolProvider().setToolsEnabled(jUseToolchain.isSelected());
        return provider;
    }

    /**
     * Rebuilds the added-resources list from the registries: the registries are
     * the single source of truth. When more than one project is available, all
     * projects (including the main one) are listed first, then the granted
     * resources; with exactly one project only the granted resources are listed
     * (the project stays in the title label).
     */
    private void refreshAddedResourcesList() {
        int lastSize = addedFiles.size();
        addedFiles.clear();
        List<RegisteredProject> projects = projectRegistry.projects();
        if (projects.size() > 1) {
            for (RegisteredProject project : projects) {
                addedFiles.addElement(new ProjectResource(project));
            }
        }
        for (GrantedResource resource : resourceRegistry.grantedResources()) {
            addedFiles.addElement(resource);
        }
        jFilesPanel.setVisible(!addedFiles.isEmpty());
        if (lastSize == 0 && addedFiles.size() > 0) {
            jSplitRequestFIles.revalidate();
            jSplitRequestFIles.repaint();
            jSplitRequestFIles.setDividerLocation(jSplitRequestFIles.getWidth() - 200);
        }
        refreshProjectTitle();
    }

    /**
     * Shows the main (first added) project in the title label; hides it when no
     * projects are available.
     */
    private void refreshProjectTitle() {
        Optional<RegisteredProject> main = projectRegistry.mainProject();
        if (main.isPresent()) {
            jLinkedProjectTitle.setText(main.get().displayName());
            jLinkedProjectTitle.setVisible(true);
        } else {
            jLinkedProjectTitle.setVisible(false);
        }
    }

    private void jRunButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jRunButtonActionPerformed
        if (requestStateMachine.getState() != RequestStateMachine.State.IDLE || !jRunButton.isEnabled()) {
            return;
        }
        String prompt = jUserRequest.getText();
        if (prompt.isEmpty()) {
            resultRender.setErrorMessage(org.openide.util.NbBundle.getMessage(AgentControlTopComponent.class,
                    "AgentControlTopComponent.emptyPrompt"));
            return;
        }
        if (aiProvider == null && aiProviderTmp == null) {
            jRunButton.setEnabled(false);
            return;
        }
        sendUILock();
        if (!requestStateTimer.isRunning()) {
            requestStateTimer.start();
        }
        enqueueRequestEvent(new RequestEvent(RequestStateMachine.Event.START, prompt));
    }//GEN-LAST:event_jRunButtonActionPerformed

    private void jButton1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jButton1ActionPerformed
        Platform.runLater(() -> {
            try {
                String html = resultRender.exportHtml();
                if (html != null) {
                    EditorTab.openNewTab(html);
                }
            } catch (Exception ex) {
                Exceptions.printStackTrace(ex);
            }
        });
    }//GEN-LAST:event_jButton1ActionPerformed

    private void jSelectedModelItemStateChanged(java.awt.event.ItemEvent evt) {//GEN-FIRST:event_jSelectedModelItemStateChanged
        if (evt.getStateChange() == ItemEvent.DESELECTED || aiProvider == null) {
            return;
        }
        AIModelLink modelObj = (AIModelLink) jSelectedModel.getSelectedItem();
        if (modelObj == null) {
            return;
        }
        Provider newProvider = buildProvider(modelObj);
        if (newProvider == null || newProvider.getAssistant() == null) {
            jRunButton.setEnabled(false);
            return;
        }
        aiProviderTmp = newProvider;

        updateStatusBar(aiProviderTmp.getStatusBar());
        jThinkLevel.setModel(new javax.swing.DefaultComboBoxModel<>(aiProviderTmp.getThinkLevelList()));
    }//GEN-LAST:event_jSelectedModelItemStateChanged


    private void jUseToolchainActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jUseToolchainActionPerformed
        boolean enabled = jUseToolchain.isSelected();
        if (aiProvider != null) {
            aiProvider.getToolProvider().setToolsEnabled(enabled);
        }
        // A pending provider swap (model change) must not lose the state.
        if (aiProviderTmp != null) {
            aiProviderTmp.getToolProvider().setToolsEnabled(enabled);
        }
    }//GEN-LAST:event_jUseToolchainActionPerformed

    private void jStopButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_jStopButtonActionPerformed
        if (!jStopButton.isEnabled()) {
            return;
        }
        jStopButton.setEnabled(false);
        if (!requestStateTimer.isRunning()) {
            requestStateTimer.start();
        }
        enqueueRequestEvent(new RequestEvent(RequestStateMachine.Event.USER_CANCELLED, ""));
    }//GEN-LAST:event_jStopButtonActionPerformed

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JPanel JPanelUserUi;
    private javax.swing.JPanel jActionPanel;
    private javax.swing.JList<Resource> jAddedResoursesList;
    private javax.swing.JCheckBox jAutoScroll;
    private javax.swing.JButton jButton1;
    private javax.swing.JPanel jFilesPanel;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JLabel jLinkedProjectTitle;
    private javax.swing.JPanel jModelStatus;
    private javax.swing.JPanel jPanelWeb;
    private javax.swing.JPanel jPromptPanel;
    public javax.swing.JButton jRunButton;
    private javax.swing.JScrollPane jScrollPane1;
    private javax.swing.JScrollPane jScrollPane2;
    private javax.swing.JComboBox<AIModelLink> jSelectedModel;
    private javax.swing.JPanel jSettingsPanel;
    private javax.swing.JSplitPane jSplitPane1;
    private javax.swing.JSplitPane jSplitRequestFIles;
    private javax.swing.JButton jStopButton;
    private javax.swing.JComboBox<Provider.ThinkLevelDisplay> jThinkLevel;
    private javax.swing.JCheckBox jUseToolchain;
    public javax.swing.JTextArea jUserRequest;
    private java.awt.Label label1;
    private java.awt.Label label2;
    private java.awt.Label label3;
    private java.awt.Label label4;
    // End of variables declaration//GEN-END:variables

    @Override
    public void componentOpened() {
        lastOpenedAgent = this;
        dnd.install(this);
    }

    /**
     * @return the most recently opened agent window, or null when none was
     * opened; used by the "Add project to open local agent" action
     */
    public static AgentControlTopComponent getLastOpenedAgent() {
        return lastOpenedAgent;
    }

    @Override
    public void componentClosed() {
        requestStateTimer.stop();
        requestEvents.clear();
        stopRendering();
        resultRender.dispose();
        if (lastOpenedAgent == this) {
            lastOpenedAgent = null;
        }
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

    private void initAiModel() {
        AIModelLink modelObj = (AIModelLink) jSelectedModel.getSelectedItem();
        if (modelObj == null) {
            jRunButton.setEnabled(false);
            return;
        }
        aiProvider = buildProvider(modelObj);

        if (aiProvider == null || aiProvider.getAssistant() == null) {
            jRunButton.setEnabled(false);
            return;
        }

        updateStatusBar(aiProvider.getStatusBar());
        jThinkLevel.setModel(new javax.swing.DefaultComboBoxModel<>(aiProvider.getThinkLevelList()));
    }

    private void updateStatusBar(StatusIndicatorBase newStatusBar) {
        if (newStatusBar == null) {
            jModelStatus.setVisible(false);
        } else {
            jModelStatus.setLayout(new java.awt.GridLayout());
            jModelStatus.removeAll();
            jModelStatus.add(newStatusBar);
            jModelStatus.setVisible(true);
        }
    }

    private boolean addProjectFromDrop(Project project) {
        if (project == null || projectRegistry.add(project) == null) {
            return false;
        }
        refreshAddedResourcesList();
        return true;
    }

    private boolean addContextFile(FileObject file) {
        // The registry is the single source of truth for grants and dedupe.
        if (resourceRegistry.grant(file) == null) {
            return false;
        }
        refreshAddedResourcesList();
        return true;
    }

    /**
     * Adds a project to the agent's available set. Adding the same project
     * twice is a no-op (dedupe by root path; the order and the main project
     * stay unchanged). The title label shows the main (first added) project;
     * when more than one project is available, all of them are listed in the
     * added-resources list.
     *
     * @param project project to add
     */
    public void addProject(Project project) {
        addProjectFromDrop(project);
    }

}
