package app.gogamid.morphed.extension.futo;

final class ActionIcons {
    static final String[] LABELS = {"Spellcheck", "Edit", "Clipboard", "Up arrow", "Down arrow", "More dots"};
    private static final int[] DRAWABLES = {0x7f08012b, 0x7f0800b3, 0x7f0800a2, 0x7f08007e, 0x7f08007a, 0x7f08016a};
    static int index(int value) { return value >= 0 && value < DRAWABLES.length ? value : 0; }
    static int drawable(int value) { return DRAWABLES[index(value)]; }

    static int defaultFor(String id) {
        if ("short".equals(id)) return 4;
        if ("clear".equals(id)) return 1;
        return 0;
    }

    private ActionIcons() {}
}
