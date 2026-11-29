package app.gogamid.morphed.extension.futo;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;

public final class GrammarSettings extends Activity {
    private static final int TEXT = InputType.TYPE_CLASS_TEXT;
    private static final int URL = TEXT | InputType.TYPE_TEXT_VARIATION_URI;
    private static final int SECRET = TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    private static final int MULTILINE = TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private static final String[] PROTOCOL_LABELS = {"OpenAI-compatible Chat Completions",
            "OpenAI Responses", "Anthropic Messages", "Google Gemini"};
    private static final String[] PROTOCOLS = {"chat", "responses", "anthropic", "gemini"};
    private static final String[] ENDPOINTS = {WritingConfig.DEFAULT_URL,
            "https://api.openai.com/v1/responses", "https://api.anthropic.com/v1/messages",
            "https://generativelanguage.googleapis.com/v1beta/models"};
    private static final String[] EFFORTS = {"", "low", "medium", "high", "xhigh", "max"};
    private static final String[] EFFORT_LABELS = {"Provider default", "Low", "Medium", "High", "Extra high", "Max"};
    private LinearLayout form;
    private ActionLibrary library;
    private ReviewTheme theme;
    private Runnable goBack;
    private static final int PICK_ICON = 814;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private java.util.function.Consumer<String> pendingIcon;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        theme = new ReviewTheme(this, getIntent().getIntArrayExtra(ReviewTheme.PALETTE));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        try {
            library = ActionLibrary.load(this);
            home();
        } catch (Exception e) {
            screen("AI Actions");
            label("Could not load encrypted settings. Existing settings were not overwritten.");
        }
    }

    private void screen(String title) {
        screen(title, null);
    }

    private void screen(String title, Runnable back) {
        goBack = back;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(theme.surface);
        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setFocusableInTouchMode(true);
        form.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        int margin = theme.dp(18);
        form.setPadding(margin, margin, margin, margin);
        scroll.addView(form);
        setContentView(scroll);
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        if (back != null) {
            TextView up = theme.compact("‹", false, false, back);
            up.setContentDescription("Navigate back");
            toolbar.addView(up);
        }
        TextView heading = theme.text(title, 24, theme.ink);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        toolbar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        form.addView(toolbar);
        form.requestFocus();
    }

    @Override public void onBackPressed() {
        if (goBack != null) goBack.run(); else super.onBackPressed();
    }

    private void home() {
        screen("AI Actions settings");
        label("Unofficial Morphed modification. Tapping an action sends selected text or the clipboard " +
                "to the provider shown. Nothing is sent just by opening AI Actions.");
        button("Actions (" + library.actions.size() + ")", this::actions);
        button("Providers (" + library.providers.size() + ")", this::providers);
        button("Restart FUTO", this::confirmRestart);
        if (library.providers.isEmpty()) label("Start by adding a provider. Grammar is already in your action list.");
    }

    private void confirmRestart() {
        new AlertDialog.Builder(this).setTitle("Restart FUTO?")
                .setMessage("This closes AI Actions settings and reloads the keyboard. Saved prompts, icons, and provider settings are kept.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Restart FUTO", (dialog, which) -> restartFuto())
                .show();
    }

    private void restartFuto() {
        finish();
        // The keyboard and this screen share a process. Android rebinds the selected
        // IME when needed; a fresh process rebuilds the action registry and icon cache.
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void actions() {
        screen("Actions", this::home);
        button("Add action", () -> editAction(null));
        EditText search = field("Search action names", "", TEXT, 120);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        form.addView(rows);
        Runnable filter = () -> {
            rows.removeAllViews();
            String query = value(search).toLowerCase(Locale.ROOT);
            ArrayList<ActionLibrary.Preset> ordered = new ArrayList<>(library.actions);
            ordered.sort((a, b) -> Boolean.compare(b.favorite, a.favorite));
            for (ActionLibrary.Preset action : ordered) {
                if (action.name.toLowerCase(Locale.ROOT).contains(query)) {
                    TextView row = theme.control((action.favorite ? "★  " : "") + action.name +
                            (action.shortcut ? "  ·  Shortcut" : ""), false, () -> editAction(action));
                    row.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
                    setIcon(row, action.icon, action.customIcon, theme.cardInk);
                    LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
                    layout.topMargin = theme.dp(6);
                    rows.addView(row, layout);
                }
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { filter.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        filter.run();
    }

    private void editAction(ActionLibrary.Preset old) {
        screen(old == null ? "New action" : "Edit action", this::actions);
        EditText name = field("Name", old == null ? "" : old.name, TEXT, 80);
        EditText prompt = field("Prompt", old == null ? "" : old.prompt, MULTILINE, 4000);
        prompt.setMinLines(3);
        ArrayList<String> names = new ArrayList<>(), ids = new ArrayList<>();
        names.add("Use default provider");
        ids.add("");
        for (ActionLibrary.Provider provider : library.providers) {
            names.add(provider.name);
            ids.add(provider.id);
        }
        Spinner provider = spinner("Provider", names.toArray(new String[0]));
        if (old != null) provider.setSelection(Math.max(0, ids.indexOf(old.provider)));
        int[] icon = {old == null ? 0 : old.icon};
        String[] customIcon = {old == null ? "" : old.customIcon};
        label("Keyboard icon");
        TextView iconButton = theme.control("", false, null);
        iconButton.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        Runnable refreshIcon = () -> {
            iconButton.setText((customIcon[0].isEmpty() ? ActionIcons.LABELS[icon[0]] : "Imported PNG") + "  ·  Change");
            setIcon(iconButton, icon[0], customIcon[0], theme.cardInk);
        };
        refreshIcon.run();
        iconButton.setOnClickListener(v -> chooseIcon(customIcon[0].isEmpty() ? icon[0] : -1, choice -> {
            icon[0] = choice;
            customIcon[0] = "";
            refreshIcon.run();
        }, png -> {
            customIcon[0] = png;
            refreshIcon.run();
        }));
        form.addView(iconButton, new LinearLayout.LayoutParams(-1, -2));
        Spinner effort = spinner("Thinking level", EFFORT_LABELS);
        if (old != null) {
            for (int i = 0; i < EFFORTS.length; i++) if (EFFORTS[i].equals(old.effort)) effort.setSelection(i);
        }
        label("Use Provider default unless your model supports the selected level. Higher levels can take longer.");
        CheckBox favorite = check("Favorite (show first)", old != null && old.favorite);
        CheckBox shortcut = check("Show in FUTO actions", old != null && old.shortcut);
        label("After saving shortcut or icon changes, use Restart FUTO in AI Actions settings. " +
                "Then move the shortcut to Favorites in FUTO’s Edit actions.");
        Runnable save = () -> {
            if (value(name).isEmpty() || value(prompt).isEmpty()) {
                toast("Enter a name and a prompt.");
                return;
            }
            if (shortcut.isChecked() && (old == null || !old.shortcut) &&
                    library.actions.stream().filter(a -> a.shortcut).count() >= PromptShortcuts.LIMIT) {
                toast("Too many keyboard shortcuts. Turn off one before adding another.");
                return;
            }
            boolean restart = shortcut.isChecked() != (old != null && old.shortcut)
                    || (shortcut.isChecked() && old != null &&
                    (old.icon != icon[0] || !old.customIcon.equals(customIcon[0])));
            ActionLibrary.Preset next = new ActionLibrary.Preset(old == null ? id() : old.id, value(name),
                    value(prompt), ids.get(provider.getSelectedItemPosition()), favorite.isChecked(), shortcut.isChecked(),
                    EFFORTS[effort.getSelectedItemPosition()], icon[0], customIcon[0]);
            int index = old == null ? -1 : library.actions.indexOf(old);
            if (index < 0) library.actions.add(next); else library.actions.set(index, next);
            persist(() -> {
                actions();
                if (restart) confirmRestart();
            }, () -> {
                if (index < 0) library.actions.remove(next); else library.actions.set(index, old);
            });
        };
        button("Save action", save);
        if (old != null) {
            button("Duplicate", () -> {
                String copyName = old.name.substring(0, Math.min(old.name.length(), 73)) + " (copy)";
                ActionLibrary.Preset duplicate = new ActionLibrary.Preset(id(), copyName, old.prompt, old.provider,
                        false, false, old.effort, old.icon, old.customIcon);
                library.actions.add(duplicate);
                persist(() -> editAction(duplicate), () -> library.actions.remove(duplicate));
            });
            button("Delete action", () -> confirmDelete(old.name, () -> {
                int index = library.actions.indexOf(old);
                library.actions.remove(index);
                persist(() -> {
                    actions();
                    if (old.shortcut) confirmRestart();
                }, () -> library.actions.add(index, old));
            }));
        }
        button("Cancel", this::actions);
    }

    private void providers() {
        screen("Providers", this::home);
        label("Set up a provider once and reuse it across actions. The first provider becomes the default.");
        button("Add provider", () -> {
            String[] presets = {"OpenAI", "OpenRouter", "Ollama", "Anthropic", "Google Gemini",
                    "OpenCode Console (pay-as-you-go)", "Custom"};
            new AlertDialog.Builder(this).setTitle("Choose a provider")
                    .setItems(presets, (d, which) -> {
                        String provider = presets[which];
                        switch (which) {
                            case 0: editProvider(null, provider, ENDPOINTS[0], "gpt-4.1-mini", 0); break;
                            case 1: editProvider(null, provider, "https://openrouter.ai/api/v1/chat/completions", "", 0); break;
                            case 2: editProvider(null, provider, "http://127.0.0.1:11434/v1/chat/completions", "", 0); break;
                            case 3: editProvider(null, provider, ENDPOINTS[2], "", 2); break;
                            case 4: editProvider(null, provider, ENDPOINTS[3], "", 3); break;
                            case 5: editProvider(null, provider, "https://opencode.ai/inference/openai/v1/chat/completions", "glm-5.3-flash", 0); break;
                            default: editProvider(null, "", "", "", 0);
                        }
                    }).setNegativeButton("Cancel", null).show();
        });
        for (ActionLibrary.Provider provider : library.providers) {
            button(provider.name + (provider.id.equals(library.defaultProvider) ? " · Default" : ""),
                    () -> editProvider(provider, provider.name, provider.endpoint, provider.model, protocolIndex(provider.protocol)));
        }
    }

    private void editProvider(ActionLibrary.Provider old, String preset, String address, String modelId, int type) {
        screen(old == null ? "New provider" : "Edit provider", this::providers);
        EditText name = field("Profile name", preset, TEXT, 80);
        Spinner protocol = spinner("API format", PROTOCOL_LABELS);
        protocol.setSelection(type);
        EditText endpoint = field("Endpoint URL (Gemini: URL ending in /models)", address, URL, 2048);
        EditText model = field("Exact model ID", modelId, TEXT, 256);
        EditText key = field(old != null && !old.key.isEmpty() ? "API key (blank keeps saved key)" : "API key",
                "", SECRET, 2048);
        CheckBox clear = check("Remove saved API key", false);
        clear.setVisibility(old != null && !old.key.isEmpty() ? View.VISIBLE : View.GONE);
        CheckBox makeDefault = check("Use as the default provider", library.providers.isEmpty() ||
                old != null && old.id.equals(library.defaultProvider));
        makeDefault.setEnabled(!makeDefault.isChecked());
        int advancedStart = form.getChildCount() + 1;
        button("Advanced: extra request header", () -> {
            for (int i = advancedStart; i < advancedStart + 5; i++) form.getChildAt(i).setVisibility(View.VISIBLE);
        });
        label("Optional, HTTPS only. For OpenCode use x-opencode-session with {session} to generate an ID per request.");
        EditText headerName = field("Header name", old == null ? "" : old.headerName, TEXT, 64);
        EditText headerValue = field("Header value", old == null ? "" : old.headerValue, SECRET, 2048);
        if (old == null || old.headerName.isEmpty()) {
            for (int i = advancedStart; i < form.getChildCount(); i++) form.getChildAt(i).setVisibility(View.GONE);
        }
        button("Save provider", () -> {
            String url = value(endpoint);
            String format = PROTOCOLS[protocol.getSelectedItemPosition()];
            String apiKey = value(key);
            if (apiKey.isEmpty() && !clear.isChecked() && old != null && !old.key.isEmpty()) {
                if (!url.equals(old.endpoint) || !format.equals(old.protocol)) {
                    toast("Re-enter or remove the saved key before changing the endpoint or API format.");
                    return;
                }
                apiKey = old.key;
            }
            if (old != null && !old.headerValue.isEmpty() && !"{session}".equals(old.headerValue) &&
                    (!url.equals(old.endpoint) || !format.equals(old.protocol)) && value(headerValue).equals(old.headerValue)) {
                toast("Remove or change the saved extra header value before changing the endpoint or API format.");
                return;
            }
            ActionLibrary.Provider next = new ActionLibrary.Provider(old == null ? id() : old.id,
                    value(name), url, value(model), apiKey, format, value(headerName), value(headerValue));
            if (next.name.isEmpty() || !next.config("Test").valid()) {
                toast("Check the name, URL, model, key, and header. Plain HTTP requires a private IPv4 address and no credentials.");
                return;
            }
            String previousDefault = library.defaultProvider;
            if (makeDefault.isChecked()) library.defaultProvider = next.id;
            int index = old == null ? -1 : library.providers.indexOf(old);
            if (index < 0) library.providers.add(next); else library.providers.set(index, next);
            persist(this::providers, () -> {
                library.defaultProvider = previousDefault;
                if (index < 0) library.providers.remove(next); else library.providers.set(index, old);
            });
        });
        if (old != null) button("Delete provider", () -> confirmDelete(old.name, () -> {
            int index = library.providers.indexOf(old);
            String previous = library.defaultProvider;
            library.providers.remove(index);
            // Don't silently reroute actions to another provider.
            if (old.id.equals(previous)) library.defaultProvider = "";
            persist(this::providers, () -> {
                library.providers.add(index, old);
                library.defaultProvider = previous;
            });
        }));
        button("Cancel", this::providers);
    }

    private void persist(Runnable done, Runnable undo) {
        try {
            library.save(this);
            PromptShortcuts.refresh(library);
            done.run();
        } catch (Exception e) {
            undo.run();
            toast("Could not save settings securely, or the library is too large.");
        }
    }

    private void confirmDelete(String name, Runnable delete) {
        new AlertDialog.Builder(this).setTitle("Delete " + name + "?").setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> delete.run()).show();
    }

    private TextView label(String text) {
        TextView view = theme.text(text, 14, theme.muted);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = theme.dp(12);
        form.addView(view, layout);
        return view;
    }

    private void setIcon(TextView view, int index, String png, int tint) {
        android.graphics.Bitmap bitmap = ImportedIcons.decode(png);
        android.graphics.drawable.Drawable drawable = bitmap != null
                ? new android.graphics.drawable.BitmapDrawable(getResources(), bitmap) : getDrawable(ActionIcons.drawable(index));
        if (drawable == null) return;
        drawable = drawable.mutate();
        drawable.setTint(tint);
        drawable.setBounds(0, 0, theme.dp(24), theme.dp(24));
        view.setCompoundDrawablesRelative(drawable, null, null, null);
        view.setCompoundDrawablePadding(theme.dp(10));
    }

    private void chooseIcon(int selected, java.util.function.IntConsumer choose, java.util.function.Consumer<String> imported) {
        LinearLayout palette = new LinearLayout(this);
        palette.setOrientation(LinearLayout.VERTICAL);
        palette.setPadding(theme.dp(14), theme.dp(8), theme.dp(14), theme.dp(14));
        palette.setBackground(theme.rounded(theme.surface, 24));
        TextView title = theme.text("Choose an icon", 20, theme.ink);
        palette.addView(title);
        android.widget.GridView grid = new android.widget.GridView(this);
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(theme.dp(4));
        grid.setVerticalSpacing(theme.dp(4));
        grid.setStretchMode(android.widget.GridView.STRETCH_COLUMN_WIDTH);
        grid.setAdapter(new android.widget.BaseAdapter() {
            @Override public int getCount() { return ActionIcons.LABELS.length; }
            @Override public Object getItem(int position) { return ActionIcons.LABELS[position]; }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View recycled, android.view.ViewGroup parent) {
                TextView tile = recycled instanceof TextView ? (TextView) recycled : theme.text("", 11, theme.cardInk);
                tile.setText(ActionIcons.LABELS[position]);
                tile.setGravity(android.view.Gravity.CENTER);
                tile.setSingleLine(true);
                tile.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tile.setPadding(theme.dp(3), theme.dp(6), theme.dp(3), theme.dp(4));
                tile.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, theme.dp(61)));
                int tint = position == selected ? theme.onPrimary : theme.cardInk;
                tile.setTextColor(tint);
                tile.setBackground(theme.rounded(position == selected ? theme.primary : theme.card, 12));
                android.graphics.drawable.Drawable icon = getDrawable(ActionIcons.drawable(position));
                if (icon != null) {
                    icon = icon.mutate();
                    icon.setTint(tint);
                    icon.setBounds(0, 0, theme.dp(24), theme.dp(24));
                }
                tile.setCompoundDrawables(null, icon, null, null);
                tile.setSelected(position == selected);
                return tile;
            }
        });
        palette.addView(grid, new LinearLayout.LayoutParams(-1, Math.min(theme.dp(330),
                getResources().getDisplayMetrics().heightPixels / 2)));
        AlertDialog dialog = new AlertDialog.Builder(this).setView(palette).create();
        grid.setOnItemClickListener((parent, view, item, id) -> { choose.accept(item); dialog.dismiss(); });
        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(android.view.Gravity.END);
        footer.addView(theme.compact("Cancel", false, false, dialog::dismiss));
        footer.addView(theme.compact("Import PNG", true, false, () -> {
            dialog.dismiss();
            pendingIcon = imported;
            try {
                startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("image/png"), PICK_ICON);
            } catch (android.content.ActivityNotFoundException e) {
                pendingIcon = null;
                toast("No file picker is available.");
            }
        }));
        palette.addView(footer);
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        dialog.show();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_ICON) return;
        java.util.function.Consumer<String> callback = pendingIcon;
        pendingIcon = null;
        if (callback == null || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri uri = data.getData();
        LinearLayout target = form;
        new Thread(() -> {
            try (java.io.InputStream stream = getContentResolver().openInputStream(uri)) {
                if (stream == null) throw new java.io.IOException("Could not open that PNG.");
                String png = ImportedIcons.importPng(stream);
                main.post(() -> {
                    if (!isFinishing() && !isDestroyed() && form == target) callback.accept(png);
                });
            } catch (java.io.IOException e) {
                main.post(() -> { if (!isFinishing() && !isDestroyed()) toast(e.getMessage()); });
            } catch (RuntimeException e) {
                main.post(() -> { if (!isFinishing() && !isDestroyed()) toast("Could not import that PNG."); });
            }
        }, "futo-icon-import").start();
    }

    private EditText field(String label, String initial, int type, int max) {
        TextView caption = label(label);
        EditText edit = new EditText(this);
        edit.setId(View.generateViewId());
        caption.setLabelFor(edit.getId());
        edit.setSaveEnabled(false);
        edit.setInputType(type);
        edit.setTextColor(theme.cardInk);
        edit.setHintTextColor(theme.cardMuted);
        edit.setBackground(theme.rounded(theme.card, 12));
        edit.setPadding(theme.dp(12), theme.dp(10), theme.dp(12), theme.dp(10));
        edit.setMinHeight(theme.dp(48));
        edit.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)});
        edit.setText(initial);
        form.addView(edit);
        return edit;
    }

    private Spinner spinner(String title, String[] values) {
        TextView caption = label(title);
        Spinner spinner = new Spinner(this);
        spinner.setId(View.generateViewId());
        caption.setLabelFor(spinner.getId());
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, values) {
            @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                if (view instanceof TextView) ((TextView) view).setTextColor(theme.cardInk);
                return view;
            }
            @Override public View getDropDownView(int position, View convertView, android.view.ViewGroup parent) {
                View view = super.getDropDownView(position, convertView, parent);
                view.setBackgroundColor(theme.surface);
                if (view instanceof TextView) ((TextView) view).setTextColor(theme.ink);
                return view;
            }
        };
        spinner.setBackground(theme.rounded(theme.card, 12));
        spinner.setPadding(theme.dp(12), 0, theme.dp(8), 0);
        spinner.setMinimumHeight(theme.dp(48));
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        form.addView(spinner);
        return spinner;
    }

    private CheckBox check(String text, boolean selected) {
        CheckBox view = new CheckBox(this);
        view.setText(text);
        view.setTextColor(theme.ink);
        view.setButtonTintList(android.content.res.ColorStateList.valueOf(theme.primary));
        view.setChecked(selected);
        form.addView(view);
        return view;
    }

    private void button(String text, Runnable click) {
        boolean primary = text.startsWith("Save ") || text.startsWith("Add ");
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = theme.dp(8);
        form.addView(theme.control(text, primary, click), layout);
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
    private static String value(EditText edit) { return edit.getText().toString().trim(); }
    private static String id() { return UUID.randomUUID().toString(); }
    private static int protocolIndex(String protocol) {
        for (int i = 0; i < PROTOCOLS.length; i++) if (PROTOCOLS[i].equals(protocol)) return i;
        return 0;
    }
}
