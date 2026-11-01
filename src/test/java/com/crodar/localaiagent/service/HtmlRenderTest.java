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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 *
 * @author Danil
 */
public class HtmlRenderTest {

    @Test
    @Tag("manual")
    public void htmlRenderTest() {
        HtmlRender render = new HtmlRender();
        System.out.println(render.toHtml("# Markdown Showcase Example\n"
                + "\n"
                + "## Introduction\n"
                + "\n"
                + "This is a sample document demonstrating **Markdown** formatting features. Markdown is a lightweight "
                + "markup language created by *John Gruber* in 2004. It is widely used for documentation, README files, "
                + "and blogging.\n"
                + "\n"
                + "> \"Markdown is intended to be as easy-to-read and easy-to-write as is feasible.\"\n"
                + "> — John Gruber, creator of Markdown\n"
                + "\n"
                + "---\n"
                + "\n"
                + "## Useful Links\n"
                + "\n"
                + "- [Official Markdown Guide](https://www.markdownguide.org/)\n"
                + "- [CommonMark Specification](https://commonmark.org/)\n"
                + "- [GitHub Flavored Markdown](https://github.github.com/gfm/)\n"
                + "\n"
                + "---\n"
                + "\n"
                + "## Code Example\n"
                + "\n"
                + "Here is a simple Python function that greets the user:\n"
                + "\n"
                + "```python\n"
                + "def greet(name: str) -> str:\n"
                + "    \"\"\"Return a friendly greeting.\"\"\"\n"
                + "    return f\"Hello, {name}! Welcome to Markdown.\"\n"
                + "\n"
                + "\n"
                + "if __name__ == \"__main__\":\n"
                + "    print(greet(\"World\"))\n"
                + "```\n"
                + "\n"
                + "And a quick shell command:\n"
                + "\n"
                + "```bash\n"
                + "pip install markdown\n"
                + "```\n"
                + "\n"
                + "---\n"
                + "\n"
                + "## Comparison Table\n"
                + "\n"
                + "| Feature       | Syntax                  | Rendered Output       |\n"
                + "|---------------|-------------------------|-----------------------|\n"
                + "| Bold          | `**text**`              | **text**              |\n"
                + "| Italic        | `*text*`                | *text*                |\n"
                + "| Inline code   | `` `code` ``            | `code`                |\n"
                + "| Link          | `[title](url)`          | [title](url)          |\n"
                + "| Blockquote    | `> quote`               | (see above)           |\n"
                + "\n"
                + "---\n"
                + "\n"
                + "## Lists\n"
                + "\n"
                + "### Ordered List\n"
                + "\n"
                + "1. Open your text editor.\n"
                + "2. Create a file named `README.md`.\n"
                + "3. Write your content using Markdown.\n"
                + "4. Commit and push to your repository.\n"
                + "\n"
                + "### Unordered List\n"
                + "\n"
                + "- Headings\n"
                + "- Paragraphs\n"
                + "- Lists (nested supported)\n"
                + "- Code blocks\n"
                + "- Tables\n"
                + "\n"
                + "---\n"
                + "\n"
                + "## Conclusion\n"
                + "\n"
                + "Markdown offers a clean, readable syntax that converts easily to HTML. Whether you are writing "
                + "documentation, a blog post, or a quick note, it remains one of the most practical tools for structured text."));
    }
}
