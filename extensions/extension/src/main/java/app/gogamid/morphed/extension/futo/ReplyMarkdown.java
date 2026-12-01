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
    static final class Table {
        final int offset;
        final List<List<ReplyMarkdown>> rows = new ArrayList<>();
        final List<String> align;
        Table(int offset, List<String> align) { this.offset = offset; this.align = align; }

        void add(List<String> cells) {
            List<ReplyMarkdown> row = new ArrayList<>();
            for (int i = 0; i < align.size(); i++) {
                ReplyMarkdown cell = new ReplyMarkdown();
                if (i < cells.size()) cell.inline(cells.get(i), 0);
                row.add(cell);
            }
            rows.add(row);
        }
    }

    private static final Pattern HEADING = Pattern.compile("^ {0,3}#{1,6}[ \\t]+(.+)$");
    private static final Pattern BULLET = Pattern.compile("^([ \\t]*)(?:[-+*])[ \\t]+(.*)$");
    private static final Pattern QUOTE = Pattern.compile("^ {0,3}>[ \\t]?(.*)$");
    private static final Pattern RULE = Pattern.compile("^ {0,3}(?:-{3,}|_{3,}|\\*{3,})[ \\t]*$");
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private static final Pattern TABLE_SEPARATOR = Pattern.compile(":?-+:?");
    private static final Pattern INLINE = Pattern.compile("\\\\([\\\\`*_{}\\[\\]()#+.!>~|\\-])"
            + "|(`+)([^`]+)\\2(?!`)|!?\\[([^\\[\\]\\n]+)\\]\\(([^()\\s]+)\\)"
            + "|(\\*\\*\\*|___|\\*\\*|__|~~|\\*|_)(?=\\S)(.+?)(?<=\\S)\\6");

    final StringBuilder text = new StringBuilder();
    final List<Span> spans = new ArrayList<>();
    final List<Table> tables = new ArrayList<>();

    static ReplyMarkdown parse(String input) {
        ReplyMarkdown result = new ReplyMarkdown();
        String[] lines = input.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        String fence = null;
        boolean hasLine = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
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
            if (i + 1 < lines.length && line.indexOf('|') >= 0 && line.length() <= 4096) {
                List<String> header = cells(line), align = cells(lines[i + 1]);
                if (header != null && align != null && header.size() == align.size() && header.size() <= 24
                        && align.stream().allMatch(s -> TABLE_SEPARATOR.matcher(s).matches())
                        && result.tables.size() < 12) {
                    Table table = new Table(start, align);
                    table.add(header);
                    int rows = Math.min(60, 300 / header.size());
                    i++;
                    while (i + 1 < lines.length && table.rows.size() < rows) {
                        List<String> next = cells(lines[i + 1]);
                        if (next == null || next.size() > 24) break;
                        table.add(next);
                        i++;
                    }
                    result.tables.add(table);
                    continue;
                }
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

    private static List<String> cells(String line) {
        if (line.indexOf('|') < 0 || line.length() > 4096) return null;
        String s = line.trim();
        if (s.startsWith("|")) s = s.substring(1);
        List<String> pieces = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean split = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                cell.append(c).append(s.charAt(++i));
            } else if (c == '|') {
                split = true;
                pieces.add(cell.toString().trim());
                cell.setLength(0);
            } else cell.append(c);
        }
        if (cell.length() > 0 || !split) pieces.add(cell.toString().trim());
        return pieces.isEmpty() ? null : pieces;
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
