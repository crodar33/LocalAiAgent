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
package com.crodar.localaiagent.service;

import static java.awt.SystemColor.text;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.StringSelection;
import java.io.IOException;
import org.openide.util.Exceptions;

/**
 *
 * @author Danil
 */
public class ActionBridge {

    public void handleAction(String action, String code, String language) {
        switch (action) {
            case "copy" ->
                copyToClipboard(code);
            case "open" ->
                openInEditor(code, language);
            case "run" ->
                runAction(code);
        }
    }

    public void copyToClipboard(String code) {
        Clipboard cb = Toolkit.getDefaultToolkit().getSystemClipboard();
        cb.setContents(new StringSelection(code), null);
    }

    public void openInEditor(String code, String language) {
        try {
            EditorTab.opentNewTab(code, language);
        } catch (IOException ex) {
            Exceptions.printStackTrace(ex);
        }
    }

    public void runAction(String actionUrl) {
    }
}
