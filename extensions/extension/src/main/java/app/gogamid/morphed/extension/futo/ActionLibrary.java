package app.gogamid.morphed.extension.futo;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class ActionLibrary {
    private static final String FILE = "morphed-ai-actions";
    final List<Preset> actions = new ArrayList<>();
    final List<Provider> providers = new ArrayList<>();
    String defaultProvider = "";

    static final class Preset {
        final String id, name, prompt, provider, effort;
        final boolean favorite, shortcut;
        final int icon;
        final String customIcon;

        Preset(String id, String name, String prompt, String provider, boolean favorite) {
            this(id, name, prompt, provider, favorite, false);
        }

        Preset(String id, String name, String prompt, String provider, boolean favorite, boolean shortcut) {
            this(id, name, prompt, provider, favorite, shortcut, "");
        }

        Preset(String id, String name, String prompt, String provider, boolean favorite, boolean shortcut, String effort) {
            this(id, name, prompt, provider, favorite, shortcut, effort, ActionIcons.defaultFor(id));
        }

        Preset(String id, String name, String prompt, String provider, boolean favorite, boolean shortcut,
               String effort, int icon) {
            this(id, name, prompt, provider, favorite, shortcut, effort, icon, "");
        }

        Preset(String id, String name, String prompt, String provider, boolean favorite, boolean shortcut,
               String effort, int icon, String customIcon) {
            this.id = id; this.name = name; this.prompt = prompt; this.provider = provider;
            this.favorite = favorite;
            this.shortcut = shortcut;
            this.effort = effort;
            this.icon = ActionIcons.index(icon);
            this.customIcon = customIcon;
        }
    }

    static final class Provider {
        final String id, name, endpoint, model, key, protocol, headerName, headerValue;

        Provider(String id, String name, String endpoint, String model, String key, String protocol) {
            this(id, name, endpoint, model, key, protocol, "", "");
        }

        Provider(String id, String name, String endpoint, String model, String key, String protocol,
                 String headerName, String headerValue) {
            this.id = id; this.name = name; this.endpoint = endpoint; this.model = model;
            this.key = key; this.protocol = protocol;
            this.headerName = headerName; this.headerValue = headerValue;
        }

        WritingConfig config(String prompt) {
            return new WritingConfig(endpoint, model, key, prompt, protocol, headerName, headerValue);
        }
    }

    Provider resolve(Preset action) {
        return provider(action.provider.isEmpty() ? defaultProvider : action.provider);
    }

    Preset shortcut(String id) {
        for (Preset action : actions) if (action.shortcut && action.id.equals(id)) return action;
        return null;
    }

    Provider provider(String id) {
        for (Provider provider : providers) if (provider.id.equals(id)) return provider;
        return null;
    }

    static ActionLibrary load(Context context) throws Exception {
        ActionLibrary library = new ActionLibrary();
        JSONObject saved = WritingConfig.readEncrypted(context, FILE);
        if (saved == null) {
            WritingConfig old = WritingConfig.read(context);
            library.actions.add(new Preset("grammar", "Grammar",
                    old == null ? WritingConfig.DEFAULT_PROMPT : old.prompt, "", true));
            library.actions.add(new Preset("clear", "Make clearer",
                    "Rewrite more clearly without changing the original language, meaning, or tone.", "", false));
            library.actions.add(new Preset("short", "Shorten",
                    "Make the selection more concise. Keep its meaning and original language.", "", false));
            if (old != null) {
                library.defaultProvider = "original";
                library.providers.add(new Provider("original", "Existing provider",
                        old.endpoint, old.model, old.key, old.protocol));
            }
            return library;
        }
        if (saved.getInt("version") != 1) throw new IllegalStateException();
        library.defaultProvider = saved.getString("default");
        JSONArray actions = saved.getJSONArray("actions");
        for (int i = 0; i < actions.length(); i++) {
            JSONObject a = actions.getJSONObject(i);
            String id = a.getString("id");
            library.actions.add(new Preset(id, a.getString("name"), a.getString("prompt"),
                    a.getString("provider"), a.getBoolean("favorite"), a.optBoolean("shortcut"), a.optString("effort"),
                    a.optInt("icon", ActionIcons.defaultFor(id)), a.optString("customIcon")));
        }
        JSONArray providers = saved.getJSONArray("providers");
        for (int i = 0; i < providers.length(); i++) {
            JSONObject p = providers.getJSONObject(i);
            library.providers.add(new Provider(p.getString("id"), p.getString("name"), p.getString("endpoint"),
                    p.getString("model"), p.getString("key"), p.getString("protocol"),
                    p.optString("headerName"), p.optString("headerValue")));
        }
        return library;
    }

    void save(Context context) throws Exception {
        JSONArray a = new JSONArray();
        for (Preset p : actions) {
            a.put(new JSONObject().put("id", p.id).put("name", p.name).put("prompt", p.prompt)
                    .put("provider", p.provider).put("favorite", p.favorite).put("shortcut", p.shortcut)
                    .put("effort", p.effort).put("icon", p.icon).put("customIcon", p.customIcon));
        }
        JSONArray p = new JSONArray();
        for (Provider provider : providers) {
            p.put(new JSONObject().put("id", provider.id).put("name", provider.name)
                    .put("endpoint", provider.endpoint).put("model", provider.model)
                    .put("key", provider.key).put("protocol", provider.protocol)
                    .put("headerName", provider.headerName).put("headerValue", provider.headerValue));
        }
        WritingConfig.saveEncrypted(context, FILE, new JSONObject().put("version", 1)
                .put("default", defaultProvider).put("actions", a).put("providers", p));
    }
}
