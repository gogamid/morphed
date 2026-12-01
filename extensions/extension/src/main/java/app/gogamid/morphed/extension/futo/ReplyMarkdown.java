package app.gogamid.morphed.extension.futo;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small, offline Markdown preview. No HTML execution, remote images or clickable links. */
final class ReplyMarkdown {
    enum Style { HEADING, BOLD, ITALIC, CODE, QUOTE, LINK, STRIKE }
    static final class Span {
        final Style style;
        final int start, end;
        Span(Style style, int start, int end) { this.style = style; this.start = start; this.end = end; }
    }

    private static final Pattern HEADING = Pattern.compile("^ {0,3}#{1,6}[ \\t]+(.+)$");
    private static final Pattern BULLET = Pattern.compile("^([ \\t]*)(?:[-+*])[ \\t]+(.*)$");
    private static final Pattern QUOTE = Pattern.compile("^ {0,3}>[ \\t]?(.*)$");
    private static final Pattern RULE = Pattern.compile("^ {0,3}(?:-{3,}|_{3,}|\\*{3,})[ \\t]*$");
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private static final Pattern INLINE = Pattern.compile("\\\\([\\\\`*_{}\\[\\]()#+.!>~|\\-])"
            + "|(`+)([^`]+)\\2(?!`)|!?\\[([^\\[\\]\\n]+)\\]\\(([^()\\s]+)\\)"
            + "|(\\*\\*\\*|___|\\*\\*|__|~~|\\*|_)(?=\\S)(.+?)(?<=\\S)\\6");

    final StringBuilder text = new StringBuilder();
    final List<Span> spans = new ArrayList<>();

    static ReplyMarkdown parse(String input) {
        ReplyMarkdown result = new ReplyMarkdown();
        String[] lines = input.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        String fence = null;
        boolean hasLine = false;
        for (String line : lines) {
            Matcher delimiter = FENCE.matcher(line);
            if (delimiter.matches()) {
                String marker = delimiter.group(1);
                if (fence == null) { fence = marker; continue; }
                if (marker.charAt(0) == fence.charAt(0) && marker.length() >= fence.length()
                        && delimiter.group(2).trim().isEmpty()) { fence = null; continue; }
            }
            if (hasLine) result.text.append('\n');
            hasLine = true;
            int start = result.text.length();
            if (fence != null) {
                result.text.append(line);
                result.add(Style.CODE, start);
                continue;
            }
            Matcher heading = HEADING.matcher(line), bullet = BULLET.matcher(line), quote = QUOTE.matcher(line);
            if (heading.matches()) {
                result.inline(heading.group(1).replaceFirst("[ \\t]+#+[ \\t]*$", ""), 0);
                result.add(Style.HEADING, start);
            } else if (RULE.matcher(line).matches()) result.text.append("────────");
            else if (bullet.matches()) {
                result.text.append(bullet.group(1)).append("• ");
                result.inline(bullet.group(2), 0);
            } else if (quote.matches()) {
                result.text.append("│ ");
                result.inline(quote.group(1), 0);
                result.add(Style.QUOTE, start);
            } else result.inline(line, 0);
        }
        return result;
    }

    private void inline(String line, int depth) {
        if (depth >= 3 || line.length() > 4096) { text.append(line); return; }
        Matcher m = INLINE.matcher(line);
        int next = 0;
        while (m.find()) {
            text.append(line, next, m.start());
            int start = text.length();
            if (m.group(1) != null) text.append(m.group(1));
            else if (m.group(2) != null) {
                text.append(m.group(3));
                add(Style.CODE, start);
            } else if (m.group(4) != null) {
                inline(m.group(4), depth + 1);
                add(Style.LINK, start);
            } else {
                String marker = m.group(6);
                if (marker.charAt(0) == '_' && ((m.start() > 0 && Character.isLetterOrDigit(line.charAt(m.start() - 1)))
                        || (m.end() < line.length() && Character.isLetterOrDigit(line.charAt(m.end()))))) {
                    text.append(m.group());
                    next = m.end();
                    continue;
                }
                inline(m.group(7), depth + 1);
                if (marker.equals("~~")) add(Style.STRIKE, start);
                else {
                    if (marker.length() >= 2) add(Style.BOLD, start);
                    if (marker.length() != 2) add(Style.ITALIC, start);
                }
            }
            next = m.end();
        }
        text.append(line, next, line.length());
    }

    private void add(Style style, int start) {
        if (start < text.length()) spans.add(new Span(style, start, text.length()));
    }
}
