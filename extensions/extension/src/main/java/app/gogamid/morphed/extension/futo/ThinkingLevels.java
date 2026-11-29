package app.gogamid.morphed.extension.futo;

final class ThinkingLevels {
    static final String[] VALUES = {"", "low", "medium", "high", "xhigh", "max"};
    static final String[] LABELS = {"Provider default", "Low", "Medium", "High", "Extra high", "Max"};

    static int index(String value) {
        for (int i = 0; i < VALUES.length; i++) if (VALUES[i].equals(value)) return i;
        return 0;
    }

    static boolean offers(String protocol, String value) {
        if ("gemini".equals(protocol)) return !"xhigh".equals(value) && !"max".equals(value);
        return !"responses".equals(protocol) || !"max".equals(value);
    }

    private ThinkingLevels() {}
}
