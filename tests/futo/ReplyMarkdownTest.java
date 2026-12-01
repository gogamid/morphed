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
