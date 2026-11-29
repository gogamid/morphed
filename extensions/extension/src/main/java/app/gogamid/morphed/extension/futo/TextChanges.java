package app.gogamid.morphed.extension.futo;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded word/punctuation diff. Preserve whitespace and never split a surrogate pair. */
final class TextChanges {
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{M}\\p{N}_]+|\\s+|(?s:.)");
    private static final int LIMIT = 512;
    static final int SAME = 0, REMOVED = 1, ADDED = 2;

    static final class Part {
        final int kind;
        final String text;
        Part(int kind, String text) { this.kind = kind; this.text = text; }
    }

    static List<Part> diff(String before, String after) {
        List<String> a = tokens(before), b = tokens(after);
        List<Part> parts = new ArrayList<>();
        int start = 0, endA = a.size(), endB = b.size();
        while (start < endA && start < endB && a.get(start).equals(b.get(start))) start++;
        while (endA > start && endB > start && a.get(endA - 1).equals(b.get(endB - 1))) { endA--; endB--; }
        add(parts, SAME, join(a, 0, start));
        int n = endA - start, m = endB - start;
        if (n > LIMIT || m > LIMIT) {
            add(parts, REMOVED, join(a, start, endA));
            add(parts, ADDED, join(b, start, endB));
        } else {
            short[][] lcs = new short[n + 1][m + 1];
            for (int i = n - 1; i >= 0; i--) {
                for (int j = m - 1; j >= 0; j--) {
                    lcs[i][j] = (short) (a.get(start + i).equals(b.get(start + j)) ? 1 + lcs[i + 1][j + 1]
                            : Math.max(lcs[i + 1][j], lcs[i][j + 1]));
                }
            }
            int i = 0, j = 0;
            while (i < n || j < m) {
                if (i < n && j < m && a.get(start + i).equals(b.get(start + j))) {
                    add(parts, SAME, a.get(start + i++)); j++;
                } else if (i < n && (j == m || lcs[i + 1][j] >= lcs[i][j + 1])) {
                    add(parts, REMOVED, a.get(start + i++));
                } else {
                    add(parts, ADDED, b.get(start + j++));
                }
            }
        }
        add(parts, SAME, join(a, endA, a.size()));
        return parts;
    }

    private static List<String> tokens(String text) {
        List<String> tokens = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(text);
        while (matcher.find()) tokens.add(matcher.group());
        return tokens;
    }

    private static String join(List<String> tokens, int start, int end) {
        StringBuilder result = new StringBuilder();
        for (int i = start; i < end; i++) result.append(tokens.get(i));
        return result.toString();
    }

    private static void add(List<Part> parts, int kind, String text) {
        if (!text.isEmpty()) parts.add(new Part(kind, text));
    }

    private TextChanges() {}
}
