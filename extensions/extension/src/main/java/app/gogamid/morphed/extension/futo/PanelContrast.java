package app.gogamid.morphed.extension.futo;

/** Contrast checks for keyboard palettes, including translucent custom themes. */
final class PanelContrast {
    private static final int WHITE = 0xffffffff, BLACK = 0xff000000;

    static int opaque(int color, int behind) {
        return blend(behind, color, (color >>> 24) / 255f);
    }

    static int blend(int from, int to, float amount) {
        int result = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = (from >>> shift) & 255, b = (to >>> shift) & 255;
            result |= Math.round(a + (b - a) * amount) << shift;
        }
        return result;
    }

    static int readable(int foreground, int background) {
        int color = opaque(foreground, background);
        if (ratio(color, background) >= 4.5) return color;
        return ratio(BLACK, background) >= ratio(WHITE, background) ? BLACK : WHITE;
    }

    static double ratio(int a, int b) {
        double first = luminance(a), second = luminance(b);
        return (Math.max(first, second) + .05) / (Math.min(first, second) + .05);
    }

    private static double luminance(int color) {
        return .2126 * linear((color >>> 16) & 255) + .7152 * linear((color >>> 8) & 255)
                + .0722 * linear(color & 255);
    }

    private static double linear(int component) {
        double v = component / 255.0;
        return v <= .04045 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4);
    }

    private PanelContrast() {}
}
