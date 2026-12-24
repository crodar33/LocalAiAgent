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
package com.crodar.localaiagent.action;

import com.crodar.localaiagent.UI.AgentControlTopComponent;
import java.awt.event.ActionEvent;
import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.ImageIcon;
import javax.swing.JMenuItem;
import org.netbeans.api.project.Project;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionRegistration;
import org.openide.util.ContextAwareAction;
import org.openide.util.ImageUtilities;
import org.openide.util.Lookup;
import org.openide.util.NbBundle.Messages;
import org.openide.util.actions.Presenter;

/**
 * Adds the selected project to the most recently opened agent window; opens
 * a new agent window when none is open. Adding the same project twice is a
 * no-op.
 *
 * @author Danil
 */
@ActionID(
        category = "LocalAiAgent",
        id = "com.crodar.localaiagent.action.AddProjectToAgent"
)
@ActionRegistration(
        iconInMenu = true,
        displayName = "#CTL_AddProjectToAgent",
        lazy = false
)
@ActionReference(path = "Projects/Actions", position = 100)
@Messages("CTL_AddProjectToAgent=Add project to open local agent")
public final class AddProjectToAgent extends AbstractAction implements ContextAwareAction {

    private static final String ICON_PATH = "com/crodar/localaiagent/action/icon16.png";
    private static final ImageIcon ICON = ImageUtilities.loadImageIcon(ICON_PATH, false);

    @Override
    public Action createContextAwareInstance(Lookup actionContext) {
        return new ContextAction(actionContext);
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        assert false;
    }

    private static final class ContextAction extends AbstractAction implements Presenter.Popup {

        private final Project project;

        ContextAction(Lookup context) {
            super(org.openide.util.NbBundle.getMessage(AddProjectToAgent.class, "CTL_AddProjectToAgent"), ICON);
            this.project = context.lookup(Project.class);
            setEnabled(project != null);
            putValue("iconBase", ICON_PATH);
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            if (project == null) {
                return;
            }
            AgentControlTopComponent tc = AgentControlTopComponent.getLastOpenedAgent();
            if (tc == null || !tc.isOpened()) {
                tc = new AgentControlTopComponent();
                tc.open();
                tc.requestActive();
            } else {
                tc.requestActive();
            }
            tc.addProject(project);
        }

        @Override
        public JMenuItem getPopupPresenter() {
            return new JMenuItem(this);
        }
    }
}
