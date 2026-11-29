package app.gogamid.morphed.extension.futo;

final class ActionIcons {
    static final String[] LABELS = {
        "Spellcheck", "Edit", "Clipboard", "Up arrow", "Down arrow", "More dots",
        "Activities", "Pulse", "Nature", "Left arrow", "Right arrow", "Aspect ratio",
        "At sign", "Bluetooth", "Blur", "Book", "Check", "Check circle",
        "Chevron down", "Chevron left", "Chevron right", "Chevron up", "Circle",
        "Clipboard history", "Close", "Code", "Compass", "Copy", "Chip", "Control",
        "Cut", "Delete", "Directions", "Dollar", "External link", "Eye", "Document",
        "Flag", "Food", "Globe", "Hash", "Help", "Image", "Keyboard", "Link", "Maximize",
        "Mic", "Moon", "Move", "Numpad", "Objects", "Plus", "Pin", "Redo", "Scissors", "Smile"
    };
    // Keep the indices stable: they are stored in each user's saved action.
    private static final int[] DRAWABLES = {
        0x7f08012b, 0x7f0800b3, 0x7f0800a2, 0x7f08007e, 0x7f08007a, 0x7f08016a,
        0x7f080077, 0x7f080078, 0x7f080079, 0x7f08007b, 0x7f08007d, 0x7f08007f,
        0x7f080080, 0x7f080084, 0x7f080085, 0x7f080086, 0x7f08009b, 0x7f08009c,
        0x7f08009d, 0x7f08009e, 0x7f08009f, 0x7f0800a0, 0x7f0800a1,
        0x7f0800a3, 0x7f0800a4, 0x7f0800a5, 0x7f0800a6, 0x7f0800a7, 0x7f0800a8, 0x7f0800a9,
        0x7f0800aa, 0x7f0800ab, 0x7f0800b1, 0x7f0800b2, 0x7f0800b5, 0x7f0800b6, 0x7f0800b7,
        0x7f0800b8, 0x7f0800b9, 0x7f0800bc, 0x7f0800bd, 0x7f0800be, 0x7f08012c, 0x7f080131,
        0x7f08014f, 0x7f080165, 0x7f080166, 0x7f080169, 0x7f08016d, 0x7f0801a1,
        0x7f0801a2, 0x7f0801a4, 0x7f0801a6, 0x7f0801a7, 0x7f0801a9, 0x7f0801ae
    };
    static int index(int value) { return value >= 0 && value < DRAWABLES.length ? value : 0; }
    static int drawable(int value) { return DRAWABLES[index(value)]; }

    static int defaultFor(String id) {
        if ("short".equals(id)) return 4;
        if ("clear".equals(id)) return 1;
        return 0;
    }

    private ActionIcons() {}
}
