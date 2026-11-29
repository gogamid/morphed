package app.gogamid.morphed.extension.futo;

import android.content.Context;
import android.content.res.Resources;

import java.lang.reflect.Constructor;
import java.util.LinkedHashMap;
import java.util.Map;

/** Bridge to the action registry in the pinned FUTO APK. */
public final class PromptShortcuts {
    static final int LIMIT = 64;
    private static final int FIRST_LABEL = 0x7f1209ce;
    private static Context context;
    private static volatile Map<Integer, ActionLibrary.Preset> registered = new LinkedHashMap<>();

    private PromptShortcuts() {}

    public static void attach(Context baseContext) {
        context = baseContext;
    }

    static void append(Map<String, Object> actions, Object template) {
        if (context == null) return;
        Map<Integer, ActionLibrary.Preset> labels = new LinkedHashMap<>();
        try {
            ActionLibrary library = ActionLibrary.load(context);
            Constructor<?> constructor = null;
            for (Constructor<?> candidate : template.getClass().getConstructors()) {
                Class<?>[] p = candidate.getParameterTypes();
                if (p.length == 8 && p[0] == int.class && p[1] == int.class &&
                        p[3] == kotlin.jvm.functions.Function2.class && p[7] == int.class) {
                    constructor = candidate;
                    break;
                }
            }
            if (constructor == null) return;
            Map<String, Object> shortcuts = new LinkedHashMap<>();
            Map<Integer, android.graphics.Bitmap> bitmaps = new LinkedHashMap<>();
            for (ActionLibrary.Preset preset : library.actions) {
                if (!preset.shortcut || labels.size() >= LIMIT) continue;
                String key = "morphed_prompt_" + preset.id;
                if (shortcuts.containsKey(key)) continue;
                int label = FIRST_LABEL + labels.size();
                android.graphics.Bitmap bitmap = ImportedIcons.decode(preset.customIcon);
                int icon = bitmap == null ? ActionIcons.drawable(preset.icon) : ImportedIcons.slot(labels.size());
                if (bitmap != null) bitmaps.put(icon, bitmap);
                Object action = constructor.newInstance(icon, label, null,
                        new Grammar.Press(preset.id), null, null, null, 0x6cc);
                shortcuts.put(key, action);
                labels.put(label, preset);
            }
            ImportedIcons.install(bitmaps);
            actions.putAll(shortcuts);
            registered = labels;
        } catch (Exception ignored) {
            // Never prevent FUTO from loading its stock actions while storage is unavailable.
        }
    }

    static void refresh(ActionLibrary library) {
        Map<Integer, ActionLibrary.Preset> labels = new LinkedHashMap<>();
        for (Map.Entry<Integer, ActionLibrary.Preset> entry : registered.entrySet()) {
            ActionLibrary.Preset original = entry.getValue();
            ActionLibrary.Preset current = library.shortcut(original.id);
            labels.put(entry.getKey(), current == null ? original : current);
        }
        registered = labels;
    }

    public static String label(Resources resources, int id) {
        ActionLibrary.Preset preset = registered.get(id);
        return preset == null ? resources.getString(id) : preset.name;
    }

    public static String label(Context context, int id) {
        ActionLibrary.Preset preset = registered.get(id);
        return preset == null ? context.getString(id) : preset.name;
    }
}
