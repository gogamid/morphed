package app.gogamid.morphed.extension.futo;

import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.IBinder;
import android.text.InputType;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.BackgroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.UnderlineSpan;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Toast;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import kotlin.Unit;
import kotlin.jvm.functions.Function2;

/** Entry points called only from the version-pinned FUTO patch. */
public final class Grammar {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    private static WeakReference<InputMethodService> keyboard = new WeakReference<>(null);
    private static long revision;
    private static int selectionStart = -1, selectionEnd = -1;
    private static boolean overridden;
    private static Session open;

    private Grammar() {}

    public static Map<String, Object> appendAction(Map<String, Object> original, Object action) {
        Map<String, Object> actions = new LinkedHashMap<>(original);
        actions.put("morphed_grammar", action);
        return actions;
    }

    public static final class Press implements Function2<Object, Object, Unit> {
        public Press() {}

        @Override public Unit invoke(Object manager, Object state) {
            run();
            return Unit.INSTANCE;
        }
    }

    public static void editorStarted(InputMethodService ime, EditorInfo info) {
        editorFinished();
        keyboard = new WeakReference<>(ime);
        selectionStart = info == null ? -1 : info.initialSelStart;
        selectionEnd = info == null ? -1 : info.initialSelEnd;
    }

    public static void editorFinished() {
        revision++;
        keyboard.clear();
        selectionStart = selectionEnd = -1;
        if (open != null) open.close();
    }

    public static void selectionChanged(int oldStart, int oldEnd, int newStart, int newEnd) {
        selectionStart = newStart;
        selectionEnd = newEnd;
        if (oldStart != newStart || oldEnd != newEnd) {
            revision++;
            if (open != null) open.close();
        }
    }

    public static void overrideChanged(InputConnection override) {
        overridden = override != null;
        revision++;
        if (open != null) open.close();
    }

    private static InputConnection eligible(InputMethodService ime) {
        KeyguardManager lock = ime.getSystemService(KeyguardManager.class);
        EditorInfo editor = ime.getCurrentInputEditorInfo();
        if (overridden || lock == null || lock.isDeviceLocked() || editor == null ||
                ime.getPackageName().equals(editor.packageName) ||
                (editor.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0 ||
                (editor.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return null;
        int variation = editor.inputType & InputType.TYPE_MASK_VARIATION;
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) return null;
        return ime.getCurrentInputConnection();
    }

    private static String selected(InputConnection editor) {
        try {
            CharSequence value = editor.getSelectedText(0);
            return value == null ? "" : value.toString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String copiedText(InputMethodService ime) {
        try {
            ClipboardManager clipboard = ime.getSystemService(ClipboardManager.class);
            ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() != 1) return "";
            PersistableBundle extras = clip.getDescription().getExtras();
            if (extras != null && extras.getBoolean("android.content.extra.IS_SENSITIVE")) return "";
            CharSequence plain = clip.getItemAt(0).getText();
            return plain == null ? "" : plain.toString();
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static void run() {
        InputMethodService ime = keyboard.get();
        if (ime == null || open != null) return;
        InputConnection editor = eligible(ime);
        if (editor == null) {
            notice(ime, "AI Actions is unavailable in this field.");
            return;
        }
        try {
            ActionLibrary library = ActionLibrary.load(ime);
            String selection = selected(editor);
            boolean fromClipboard = selection != null && selection.isEmpty() && selectionStart == selectionEnd;
            String text = selection == null ? "" : fromClipboard && !library.providers.isEmpty()
                    && !library.actions.isEmpty() ? copiedText(ime) : selection;
            Session session = new Session(ime, editor, text, fromClipboard);
            open = session;
            if (library.providers.isEmpty() || library.actions.isEmpty() ||
                    text.trim().isEmpty() || text.length() > 8000) {
                String message = library.providers.isEmpty() ? "Add a provider before sending any text."
                        : library.actions.isEmpty() ? "Add an action to get started."
                        : text.length() > 8000 ? "Use at most 8,000 characters."
                        : "Select text or copy plain text, then open AI Actions again.";
                session.message("AI Actions", message, false, false);
                return;
            }
            session.choose(library);
        } catch (Exception e) {
            if (open != null) open.close();
            notice(ime, "Could not open AI Actions settings.");
        }
    }

    private static void settings(InputMethodService ime) {
        try {
            ime.startActivity(new Intent(ime, GrammarSettings.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            notice(ime, "Could not open AI Actions settings.");
        }
    }

    private static void notice(InputMethodService ime, String message) {
        Toast.makeText(ime, message, Toast.LENGTH_SHORT).show();
    }

    private static final class Session {
        final InputMethodService ime;
        final InputConnection editor;
        final String input;
        final boolean fromClipboard;
        final ReviewTheme theme;
        final long captured = revision;
        AlertDialog dialog;
        Future<?> task;
        boolean closed;
        ActionLibrary.Provider provider;
        ActionLibrary.Preset action;
        String lastResult;
        List<TextChanges.Part> changes;

        Session(InputMethodService ime, InputConnection editor, String input, boolean fromClipboard) {
            this.ime = ime;
            this.editor = editor;
            this.input = input;
            this.fromClipboard = fromClipboard;
            theme = new ReviewTheme(ime);
        }

        boolean valid() {
            return !closed && revision == captured && keyboard.get() == ime &&
                    eligible(ime) == editor && (fromClipboard ? selectionStart == selectionEnd &&
                    "".equals(selected(editor)) : input.equals(selected(editor)));
        }

        void choose(ActionLibrary library) {
            ArrayList<ActionLibrary.Preset> actions = new ArrayList<>(library.actions);
            actions.sort((a, b) -> Boolean.compare(b.favorite, a.favorite));
            Panel panel = new Panel("AI Actions", source() + " · " + input.length() + " characters\n" +
                    "Tap an action to send this text to its provider.");
            if (fromClipboard) {
                int end = input.offsetByCodePoints(0, Math.min(100, input.codePointCount(0, input.length())));
                panel.add(panel.body, theme.text(input.substring(0, end) + (end < input.length() ? "…" : ""),
                        14, theme.muted));
            }
            for (ActionLibrary.Preset entry : actions) {
                ActionLibrary.Provider target = library.resolve(entry);
                String destination = target == null ? "Provider not set" : target.name + " · " +
                        target.config(entry.prompt).destination() +
                        (target.endpoint.regionMatches(true, 0, "http:", 0, 5) ? " (unencrypted)" : "");
                panel.add(panel.body, theme.control((entry.favorite ? "★  " : "") + entry.name +
                        "\n" + destination, false, () -> {
                    if (target == null) {
                        message(entry.name, "Choose a provider for this action in Settings.", false, false);
                    } else {
                        provider = target;
                        action = entry;
                        send(false);
                    }
                }));
            }
            panel.button("Settings", false, () -> settings(ime));
            panel.button("Close", false, this::close);
            show(panel.root);
        }

        String source() { return fromClipboard ? "Clipboard" : "Selected text"; }

        void send(boolean retry) {
            if (!valid()) {
                notice(ime, "The selection changed. Open AI Actions again.");
                close();
                return;
            }
            WritingConfig config = provider.config(action.prompt);
            if (!message(action.name, "Waiting for " + provider.name + "…", true, false)) return;
            task = NETWORK.submit(() -> {
                try {
                    String rewritten = WritingRequest.rewrite(config, input, retry);
                    List<TextChanges.Part> diff = TextChanges.diff(input, rewritten);
                    MAIN.post(() -> {
                        if (closed) return;
                        lastResult = rewritten;
                        changes = diff;
                        preview(false);
                    });
                } catch (Exception e) {
                    String message = e instanceof WritingRequest.ProviderError
                            ? e.getMessage() : "Could not rewrite text. Check the endpoint, model, and connection.";
                    MAIN.post(() -> {
                        if (!closed) message(action.name, message, false, true);
                    });
                }
            });
        }

        void preview(boolean compare) {
            if (closed) return;
            if (!valid()) {
                close();
                return;
            }
            String text = lastResult;
            Panel panel = new Panel(action.name, source() + " · " + provider.name);
            if (compare) {
                panel.add(panel.body, theme.text(input.equals(text) ? "No changes" :
                        "Underlined: added · Struck through: removed", 13, theme.muted));
            }
            TextView result = theme.text(compare ? diffText() : text, 16, theme.ink);
            result.setPadding(theme.dp(14), theme.dp(12), theme.dp(14), theme.dp(12));
            result.setBackground(theme.rounded(theme.card, 16));
            panel.add(panel.body, result);
            panel.button(compare ? "Show result" : "Show changes", false, () -> preview(!compare));
            panel.button("Try again", false, () -> send(true));
            panel.button(fromClipboard ? "Insert" : "Replace", true, () -> output(text, true, false));
            panel.button("Copy", false, () -> output(text, false, true));
            panel.button(fromClipboard ? "Insert & copy" : "Replace & copy", false, () -> output(text, true, true));
            show(panel.root);
        }

        void output(String text, boolean replace, boolean copy) {
            if (!valid()) return;
            boolean copied = copy && copy(text);
            boolean replaced = replace && replace(text);
            if (copy && !copied) notice(ime, "Could not copy the result.");
            if (replace && !replaced) notice(ime, fromClipboard ? "Could not insert at the cursor." :
                    "Could not replace the selection.");
            if (copy && !replace && copied) notice(ime, "Copied.");
            if (copied || replaced) close();
        }

        boolean replace(String text) {
            try {
                return valid() && editor.finishComposingText() && valid() && editor.commitText(text, 1);
            } catch (RuntimeException ignored) {
                return false;
            }
        }

        boolean copy(String text) {
            try {
                ClipboardManager clipboard = ime.getSystemService(ClipboardManager.class);
                if (clipboard == null) return false;
                ClipData clip = ClipData.newPlainText("AI Actions result", text);
                PersistableBundle privacy = new PersistableBundle();
                privacy.putBoolean("android.content.extra.IS_SENSITIVE", true);
                clip.getDescription().setExtras(privacy);
                clipboard.setPrimaryClip(clip);
                return true;
            } catch (RuntimeException ignored) {
                return false;
            }
        }

        CharSequence diffText() {
            SpannableStringBuilder text = new SpannableStringBuilder();
            for (TextChanges.Part part : changes) {
                int start = text.length();
                text.append(part.text);
                if (part.kind == TextChanges.SAME) continue;
                boolean added = part.kind == TextChanges.ADDED;
                text.setSpan(new BackgroundColorSpan(added ? theme.addition : theme.removal), start,
                        text.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.setSpan(added ? new UnderlineSpan() : new StrikethroughSpan(), start,
                        text.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            return text;
        }

        boolean message(String title, String text, boolean waiting, boolean retry) {
            Panel panel = new Panel(title, source());
            panel.add(panel.body, theme.text(text, 16, theme.ink));
            if (waiting) {
                ProgressBar bar = new ProgressBar(ime);
                bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(theme.primary));
                panel.body.addView(bar, new LinearLayout.LayoutParams(theme.dp(32), theme.dp(32)));
            } else if (retry) {
                panel.button("Try again", true, () -> send(true));
                if (lastResult != null) panel.button("Previous result", false, () -> preview(false));
            } else {
                panel.button("Settings", true, () -> settings(ime));
            }
            panel.button(waiting ? "Cancel" : "Close", false, this::close);
            return show(panel.root);
        }

        private final class Panel {
            final LinearLayout root = new LinearLayout(ime);
            final LinearLayout body = new LinearLayout(ime);
            final LinearLayout buttons = new LinearLayout(ime);

            Panel(String title, String subtitle) {
                root.setOrientation(LinearLayout.VERTICAL);
                root.setPadding(theme.dp(20), theme.dp(16), theme.dp(20), theme.dp(12));
                root.setBackground(theme.rounded(theme.surface, 28));
                TextView heading = theme.text(title, 22, theme.ink);
                if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
                root.addView(heading);
                add(root, theme.text(subtitle, 14, theme.muted));
                body.setOrientation(LinearLayout.VERTICAL);
                buttons.setOrientation(LinearLayout.VERTICAL);
                ScrollView scroll = new ScrollView(ime) {
                    @Override protected void onMeasure(int w, int h) {
                        int cap = Math.round(ime.getResources().getDisplayMetrics().heightPixels * .52f);
                        super.onMeasure(w, MeasureSpec.makeMeasureSpec(
                                Math.min(MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? cap :
                                        MeasureSpec.getSize(h), cap), MeasureSpec.AT_MOST));
                    }
                };
                scroll.setFillViewport(false);
                scroll.addView(body);
                add(root, scroll);
                add(body, buttons);
            }

            void add(LinearLayout parent, View view) {
                LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
                layout.topMargin = theme.dp(8);
                if (parent == body && view != buttons) parent.addView(view, parent.getChildCount() - 1, layout);
                else parent.addView(view, layout);
            }

            void button(String label, boolean primary, Runnable click) {
                add(buttons, theme.control(label, primary, click));
            }
        }

        boolean show(View content) {
            AlertDialog previous = dialog;
            Window imeWindow = ime.getWindow().getWindow();
            IBinder token = imeWindow == null ? null : imeWindow.getDecorView().getWindowToken();
            if (closed || token == null) {
                close();
                return false;
            }
            AlertDialog next = new AlertDialog.Builder(ime).setView(content).create();
            Window window = next.getWindow();
            if (window == null) {
                close();
                return false;
            }
            window.setType(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.token = token;
            window.setAttributes(attributes);
            window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            next.setOnDismissListener(ignored -> {
                if (dialog == next) close();
            });
            dialog = next;
            try {
                next.show();
            } catch (WindowManager.BadTokenException e) {
                dialog = previous;
                close();
                return false;
            }
            if (previous != null) previous.dismiss();
            return true;
        }

        void close() {
            if (closed) return;
            closed = true;
            if (open == this) open = null;
            if (dialog != null) dialog.dismiss();
            if (task != null) task.cancel(true);
        }
    }
}
