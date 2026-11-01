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

import java.util.Map;
import java.util.Set;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Node;
import org.commonmark.renderer.NodeRenderer;
import org.commonmark.renderer.html.HtmlNodeRendererContext;
import org.commonmark.renderer.html.HtmlWriter;

/**
 *
 * @author Danil
 */
public class HtmlModivfer implements NodeRenderer {

    private final HtmlWriter html;
    private final HtmlNodeRendererContext context;

    public HtmlModivfer(HtmlNodeRendererContext context) {
        this.context = context;
        this.html = context.getWriter();
    }

    @Override
    public Set<Class<? extends Node>> getNodeTypes() {
        return Set.of(FencedCodeBlock.class, IndentedCodeBlock.class);
        //return Set.of();
    }

    @Override
    public void render(Node node) {
        String literal;
        String language = "";

        if (node instanceof FencedCodeBlock fenced) {
            literal = fenced.getLiteral();
            String info = fenced.getInfo();
            language = info == null ? "" : info.trim().split("\\s+")[0];
        } else {
            literal = ((IndentedCodeBlock) node).getLiteral();
        }

        if (language.isEmpty()) {
            html.tag("div", Map.of("class", "code-block language-" + language));
        } else {
            html.tag("div", Map.of("class", "code-block"));
        }
        html.tag("div", Map.of("class", "ico-list"));
        html.tag("a", Map.of("class", "ico", "href", "action://copy", "title", "copy"));
        html.raw("&#10697;");
        html.tag("/a");
        html.tag("a", Map.of("class", "ico", "href", "action://open", "title", "Open in editor"));
        html.raw("&#128449;");
        html.tag("/a");
        html.tag("a", Map.of("class", "ico", "href", "action://run", "title", "Run"));
        html.raw("&#9654;");
        html.tag("/a");
        html.tag("/div");

        html.tag("pre");
        String classes = literal.contains("\n") ? "multiline" : "inline";

        if (!language.isEmpty()) {
            classes += " language-" + language;
        }

        html.tag("code", Map.of("class", classes));
        html.text(literal);

        html.tag("/code");
        html.tag("/pre");
        html.tag("/div");
    }

}
