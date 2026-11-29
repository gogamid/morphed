package app.gogamid.morphed.extension.futo;

public final class PanelContrastTest {
    public static void main(String[] args) {
        check(0xffffffff, 0xffffffff);
        check(0xff000000, 0xff000000);
        check(0x10ffffff, 0xffeeeeee);
        check(0x10111111, 0xff111111);
        for (int i = 0; i < 256; i++) {
            int bg = 0xff000000 | (i << 16) | (i << 8) | i;
            check(bg, bg);
        }
        if (PanelContrast.opaque(0x00ff0000, 0xff121212) != 0xff121212) {
            throw new AssertionError("Fully transparent colors must preserve their backing surface");
        }
    }

    private static void check(int fg, int bg) {
        if (PanelContrast.ratio(PanelContrast.readable(fg, bg), bg) < 4.5) {
            throw new AssertionError("Insufficient contrast");
        }
    }
}
