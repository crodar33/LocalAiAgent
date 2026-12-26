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
package com.crodar.localaiagent.UI;

import com.crodar.localaiagent.service.ActionBridge;
import com.crodar.localaiagent.service.HtmlRender;
import java.awt.BorderLayout;
import java.awt.Component;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.web.WebView;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import netscape.javascript.JSObject;
import org.openide.util.Exceptions;

/**
 * Owns the JavaFX result view, HTML templates and response-row state.
 */
public final class AgentControlResultRender {

    private static final String MAIN_TEMPLATE = "ui.html";
    private static final String ROW_TEMPLATE = "ui_row.html";
    private static final String ROW_WRAPPER_TEMPLATE = "ui_row_wrapper.html";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([A-Za-z]+)\\}\\}");
    private static final long KILOTOKENS = 1024L;
    private static final long MEGATOKENS = KILOTOKENS * KILOTOKENS;

    private final ActionBridge actionBridge;
    private final HtmlRender htmlRender = new HtmlRender();
    private final JFXPanel jfxPanel = new JFXPanel();
    private final Consumer<Component> sceneReadyCallback;
    private final AtomicInteger rowCounter = new AtomicInteger();
    private final Map<Integer, String> userMessages = new ConcurrentHashMap<>();
    private final Queue<PendingUpdate> pendingUpdates = new ConcurrentLinkedQueue<>();

    private volatile WebView webView;
    private volatile boolean disposed;

    private record PendingUpdate(String html, int rowNumber, boolean error) {
    }

    public AgentControlResultRender(JPanel host, ActionBridge actionBridge) {
        this(host, actionBridge, component -> {
        });
    }

    AgentControlResultRender(JPanel host, ActionBridge actionBridge,
            Consumer<Component> sceneReadyCallback) {
        Objects.requireNonNull(host, "host");
        this.actionBridge = Objects.requireNonNull(actionBridge, "actionBridge");
        this.sceneReadyCallback = Objects.requireNonNull(sceneReadyCallback, "sceneReadyCallback");
        host.setLayout(new BorderLayout());
        host.removeAll();
        jfxPanel.setDoubleBuffered(true);
        host.add(jfxPanel, BorderLayout.CENTER);
        host.revalidate();
        host.repaint();
        Platform.runLater(this::initializeWebView);
    }

    /**
     * @return the Swing panel that contains the JavaFX result view
     */
    public Component getPanel() {
        return jfxPanel;
    }

    /**
     * Allocates a row ID immediately and inserts its wrapper on the JavaFX
     * thread. The returned ID can be used for row-specific updates.
     *
     * @param userMessage user prompt shown in the row
     * @return allocated row ID, or zero when the renderer is disposed
     */
    public int reserveRow(String userMessage) {
        if (disposed) {
            return 0;
        }
        final int rowId = rowCounter.incrementAndGet();
        userMessages.put(rowId, nullToEmpty(userMessage));
        Platform.runLater(() -> {
            if (disposed) {
                return;
            }
            try {
                String html = renderTemplate(readTemplate(ROW_WRAPPER_TEMPLATE), Map.of(
                        "rowNumber", Integer.toString(rowId),
                        "rowData", ""));
                updateHtmlOnFxThread(html, 0);
            } catch (IOException ex) {
                Exceptions.printStackTrace(ex);
            }
        });
        return rowId;
    }

    /**
     * Updates a row or appends a standalone HTML fragment.
     *
     * @param message HTML fragment
     * @param rowNumber row ID, or zero to append to the document body
     */
    public void updateHtml(String message, int rowNumber) {
        if (message == null || disposed) {
            return;
        }
        Platform.runLater(() -> updateHtmlOnFxThread(message, rowNumber));
    }

    /**
     * Renders a response row for the latest allocated row. The elapsed time
     * is expressed in seconds.
     *
     * @param thoughtMessage Markdown thought text
     * @param responseMessage Markdown response text
     * @param responseTokens token count
     * @param contextTokenLimit context token limit, or {@code null} when unavailable
     * @param elapsedSeconds elapsed time in seconds
     * @param autoScroll whether to scroll to the new content
     */
    public void updateUiMessage(String thoughtMessage, String responseMessage,
            long responseTokens, Long contextTokenLimit, long elapsedSeconds, boolean autoScroll) {
        final int rowId = rowCounter.get();
        if (rowId <= 0 || disposed) {
            return;
        }
        Platform.runLater(() -> {
            if (disposed) {
                return;
            }
            try {
                String html = renderTemplate(readTemplate(ROW_TEMPLATE), Map.of(
                        "thoughtHTML", htmlRender.toHtml(nullToEmpty(thoughtMessage)),
                        "userMessage", htmlRender.toHtmlEscaped(
                                userMessages.getOrDefault(rowId, "")),
                        "messageHTML", htmlRender.toHtml(nullToEmpty(responseMessage)),
                        "tokenUsed", formatResponseTokens(responseTokens),
                        "contextLimit", formatContextLimit(contextTokenLimit),
                        "executeTime", formatResponseTime(elapsedSeconds)));
                updateHtmlOnFxThread(html, rowId);

                WebView view = webView;
                if (autoScroll && view != null && view.getEngine().getDocument() != null) {
                    JSObject window = getWindow(view);
                    if (window != null) {
                        window.call("scrollToBottom");
                    }
                }
            } catch (Exception ex) {
                Exceptions.printStackTrace(ex);
            }
        });
    }

    /**
     * Shows an error for the latest allocated row without replacing the rest
     * of the response row.
     *
     * @param message error text
     */
    public void setErrorMessage(String message) {
        if (message == null || disposed) {
            return;
        }
        final int rowId = rowCounter.get();
        Platform.runLater(() -> {
            if (disposed) {
                return;
            }
            try {
                showErrorOnFxThread(htmlRender.toHtmlEscaped(message), rowId);
            } catch (Exception ex) {
                Exceptions.printStackTrace(ex);
            }
        });
    }

    /**
     * Returns the current document HTML. Call this method on the JavaFX
     * application thread.
     *
     * @return document HTML, or null when the view is not ready
     */
    public String exportHtml() {
        WebView view = webView;
        if (view == null || disposed) {
            return null;
        }
        return (String) view.getEngine().executeScript("document.documentElement.outerHTML");
    }

    /**
     * Releases the JavaFX scene when the containing top component is closed.
     */
    public void dispose() {
        disposed = true;
        pendingUpdates.clear();
        Platform.runLater(() -> jfxPanel.setScene(null));
    }

    /**
     * Formats a token count using binary units. Values below 1024 are shown
     * as-is, values below 1024^2 use {@code k}, and larger values use {@code M}.
     * Thousands are separated by a space.
     *
     * @param responseTokens token count
     * @return compact token count
     */
    public static String formatResponseTokens(long responseTokens) {
        if (responseTokens <= 0) {
            return "0";
        }
        if (responseTokens >= MEGATOKENS) {
            return groupDigits(responseTokens / MEGATOKENS) + "M";
        }
        if (responseTokens >= KILOTOKENS) {
            return groupDigits(responseTokens / KILOTOKENS) + "k";
        }
        return groupDigits(responseTokens);
    }

    /**
     * Formats an optional context limit as a suffix for the token usage.
     *
     * @param contextTokenLimit context token limit, or {@code null}
     * @return slash-prefixed formatted limit, or an empty string
     */
    static String formatContextLimit(Long contextTokenLimit) {
        if (contextTokenLimit == null || contextTokenLimit <= 0) {
            return "";
        }
        return "/" + formatResponseTokens(contextTokenLimit);
    }

    /**
     * Formats a duration in seconds without zero-valued hour or minute parts.
     *
     * @param responseTimeSeconds duration in seconds
     * @return duration such as {@code 1h 2m 3s}
     */
    public static String formatResponseTime(long responseTimeSeconds) {
        long seconds = Math.max(0, responseTimeSeconds);
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long remainingSeconds = seconds % 60;
        StringBuilder result = new StringBuilder();
        if (hours > 0) {
            result.append(hours).append("h");
        }
        if (minutes > 0) {
            if (result.length() > 0) {
                result.append(' ');
            }
            result.append(minutes).append("m");
        }
        if (result.length() > 0) {
            result.append(' ');
        }
        result.append(remainingSeconds).append("s");
        return result.toString();
    }

    private void initializeWebView() {
        if (disposed) {
            return;
        }
        try {
            WebView view = new WebView();
            webView = view;
            jfxPanel.setScene(new Scene(view));
            view.getEngine().getLoadWorker().stateProperty().addListener((observable, oldState, newState) -> {
                if (newState == Worker.State.SUCCEEDED) {
                    JSObject window = getWindow(view);
                    if (window != null) {
                        window.setMember("javaBridge", actionBridge);
                        flushPendingUpdates();
                    }
                }
            });
            String html = renderTemplate(readTemplate(MAIN_TEMPLATE), Map.of(
                    "baseFontSize", com.crodar.localaiagent.settings.SettingsProvider.getBaseFontSize()));
            view.getEngine().loadContent(html);
        } catch (Exception ex) {
            Exceptions.printStackTrace(ex);
            if (webView != null) {
                webView.getEngine().loadContent("<html><body></body></html>");
            }
        } finally {
            SwingUtilities.invokeLater(() -> {
                if (!disposed) {
                    sceneReadyCallback.accept(jfxPanel);
                }
            });
        }
    }

    private void updateHtmlOnFxThread(String message, int rowNumber) {
        if (disposed) {
            return;
        }
        WebView view = webView;
        if (view == null || view.getEngine().getDocument() == null) {
            pendingUpdates.add(new PendingUpdate(message, rowNumber, false));
            return;
        }
        try {
            JSObject window = getWindow(view);
            if (window == null) {
                return;
            }
            if (rowNumber > 0) {
                window.call("updateRow", "responseRow_" + rowNumber, message);
            } else {
                window.call("appendRow", message);
            }
        } catch (Exception ex) {
            Exceptions.printStackTrace(ex);
        }
    }

    private void showErrorOnFxThread(String message, int rowId) {
        if (disposed) {
            return;
        }
        WebView view = webView;
        if (view == null || view.getEngine().getDocument() == null) {
            pendingUpdates.add(new PendingUpdate(message, rowId, true));
            return;
        }
        try {
            JSObject window = getWindow(view);
            if (window == null) {
                return;
            }
            if (rowId > 0) {
                window.call("showError", "responseRow_" + rowId, message);
            } else {
                window.call("appendError", message);
            }
        } catch (Exception ex) {
            Exceptions.printStackTrace(ex);
        }
    }

    private void flushPendingUpdates() {
        WebView view = webView;
        if (view == null || view.getEngine().getDocument() == null) {
            return;
        }
        PendingUpdate pending;
        while ((pending = pendingUpdates.poll()) != null) {
            if (pending.error()) {
                showErrorOnFxThread(pending.html(), pending.rowNumber());
            } else {
                updateHtmlOnFxThread(pending.html(), pending.rowNumber());
            }
        }
    }

    private static JSObject getWindow(WebView view) {
        return (JSObject) view.getEngine().executeScript("window");
    }

    private static String readTemplate(String name) throws IOException {
        try (InputStream input = AgentControlResultRender.class.getResourceAsStream(name)) {
            if (input == null) {
                throw new IOException("Missing template resource: " + name);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String renderTemplate(String template, Map<String, String> values) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String value = values.get(matcher.group(1));
            if (value == null) {
                value = matcher.group(0);
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String groupDigits(long value) {
        String digits = Long.toString(value);
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) {
                result.append(' ');
            }
            result.append(digits.charAt(i));
        }
        return result.toString();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
