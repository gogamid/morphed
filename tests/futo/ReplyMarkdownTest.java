package app.gogamid.morphed.extension.futo;

public final class ReplyMarkdownTest {
    public static void main(String[] args) {
        expect("Guten Tag,\n\nvielen Dank für Ihre Nachricht.", "Guten Tag,\n\nvielen Dank für Ihre Nachricht.");
        expect("# Definition\n- **Wort**: *Bedeutung*\n- `code`", "Definition\n• Wort: Bedeutung\n• code",
                ReplyMarkdown.Style.HEADING, ReplyMarkdown.Style.BOLD, ReplyMarkdown.Style.ITALIC, ReplyMarkdown.Style.CODE);
        expect("```js\n**literal**\n```\n\n[Quelle](https://example.com)", "**literal**\n\nQuelle",
                ReplyMarkdown.Style.CODE, ReplyMarkdown.Style.LINK);
        expect("> Zitat\n1. Eins\n2. Zwei\nDatei_name.txt", "│ Zitat\n1. Eins\n2. Zwei\nDatei_name.txt",
                ReplyMarkdown.Style.QUOTE);
        expect("<script>alert(1)</script>", "<script>alert(1)</script>");
        expect("![](https://example.com/image.png)", "![](https://example.com/image.png)");
        expect("***Betont*** und ~~alt~~", "Betont und alt", ReplyMarkdown.Style.BOLD, ReplyMarkdown.Style.ITALIC,
                ReplyMarkdown.Style.STRIKE);
        ReplyMarkdown table = ReplyMarkdown.parse("Intro\n\n| Name | Wert |\n| :--- | ---: |\n"
                + "| **A** | 7 |\n| B \\| C | 12 |\n| D |\n\nEnde");
        if (table.tables.size() != 1) throw new AssertionError("Expected one table");
        ReplyMarkdown.Table grid = table.tables.get(0);
        if (grid.rows.size() != 4 || grid.offset != "Intro\n\n".length() || !grid.align.get(1).endsWith(":")
                || !"A".contentEquals(grid.rows.get(1).get(0).text)
                || grid.rows.get(1).get(0).spans.get(0).style != ReplyMarkdown.Style.BOLD
                || !"B | C".contentEquals(grid.rows.get(2).get(0).text)
                || grid.rows.get(3).get(1).text.length() != 0
                || !table.text.toString().endsWith("\n\nEnde")) throw new AssertionError("Unexpected table contents");
        if (!ReplyMarkdown.parse("```\n| A | B |\n| --- | --- |\n```").tables.isEmpty()) {
            throw new AssertionError("Code fences must not render tables");
        }
    }

    private static void expect(String markdown, String expected, ReplyMarkdown.Style... styles) {
        ReplyMarkdown reply = ReplyMarkdown.parse(markdown);
        if (!expected.contentEquals(reply.text) || reply.spans.size() != styles.length) {
            throw new AssertionError("Unexpected rendering: " + reply.text);
        }
        for (int i = 0; i < styles.length; i++) {
            ReplyMarkdown.Span span = reply.spans.get(i);
            if (span.style != styles[i] || span.start < 0 || span.end > reply.text.length() || span.start >= span.end) {
                throw new AssertionError("Unexpected span");
            }
        }
    }
}
