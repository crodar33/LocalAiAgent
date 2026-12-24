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

import java.util.List;
import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

/**
 * Converts Markdown to HTML for the result view.
 *
 * @author Danil
 */
public class HtmlRender {

    private final Parser parser;
    private final HtmlRenderer render;
    private final HtmlRenderer escapedRender;

    public HtmlRender() {
        List<Extension> extensions = List.of(
                TablesExtension.create(),
                StrikethroughExtension.create(),
                TaskListItemsExtension.create()
        );
        parser = Parser.builder()
                .extensions(extensions)
                .build();

        render = HtmlRenderer.builder()
                .nodeRendererFactory(context -> new HtmlModifer(context))
                .extensions(extensions)
                .build();
        escapedRender = HtmlRenderer.builder()
                .nodeRendererFactory(context -> new HtmlModifer(context))
                .extensions(extensions)
                .escapeHtml(true)
                .build();
    }

    public String toHtml(String markdown) {
        return render.render(parser.parse(markdown == null ? "" : markdown));
    }

    /**
     * Renders Markdown while escaping raw HTML from the source.
     *
     * @param markdown Markdown source
     * @return HTML with raw HTML source escaped
     */
    public String toHtmlEscaped(String markdown) {
        return escapedRender.render(parser.parse(markdown == null ? "" : markdown));
    }
}
