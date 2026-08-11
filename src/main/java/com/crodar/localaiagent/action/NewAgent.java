package com.crodar.localaiagent.action;

import com.crodar.localaiagent.UI.AgentControlTopComponent;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionRegistration;
import org.openide.util.NbBundle.Messages;
import org.openide.windows.TopComponent;

@ActionID(
        category = "Tools",
        id = "com.crodar.localaiagent.action.NewAgent"
)
@ActionRegistration(
        iconBase = "com/crodar/localaiagent/action/icon16.png",
        displayName = "#CTL_NewAgent"
)
@ActionReference(path = "Menu/Tools", position = 0)
@Messages("CTL_NewAgent=Open new agent")
public final class NewAgent implements ActionListener {

    @Override
    public void actionPerformed(ActionEvent e) {
        TopComponent tc = new AgentControlTopComponent(); // ваш TopComponent
        tc.open();
        tc.requestActive();
    }
}
