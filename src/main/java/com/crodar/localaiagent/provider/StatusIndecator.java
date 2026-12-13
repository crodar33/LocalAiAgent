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
package com.crodar.localaiagent.provider;

import com.crodar.localaiagent.UI.StatusIndicatorBase;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 *
 * @author Danil
 */
public class StatusIndecator extends StatusIndicatorBase {

    public enum Status {
        ONLINE, OFFLINE, LOADING
    }
    private Status status;
    private int diameter = 12;

    public StatusIndecator() {
        this(Status.OFFLINE);
    }

    public StatusIndecator(Status status) {
        this.status = status;
    }

    public void setStatus(Status status) {
        this.status = status;
        repaint();
    }

    public Status getStatus() {
        return status;
    }

    private Color getColorForStatus() {
        return switch (status) {
            case ONLINE ->
                new Color(0x2ECC71);
            case LOADING ->
                new Color(0xF1C40F);
            case OFFLINE ->
                new Color(0xE74C3C);
            default ->
                Color.GRAY;
        };
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);

        int y = (getHeight() - diameter) / 2;

        g2.setColor(getColorForStatus());
        g2.fillOval(0, y, diameter, diameter);

        g2.setColor(getColorForStatus().darker());
        g2.drawOval(0, y, diameter - 1, diameter - 1);

        g2.dispose();
    }

    @Override
    public Dimension getPreferredSize() {
        int w = diameter;
        return new Dimension(w, w);
    }
}
