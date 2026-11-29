package app.gogamid.morphed.extension.futo;

import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.IBinder;
import android.text.InputType;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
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

    public static void editorStarted(InputMethodService ime) {
        editorFinished();
        keyboard = new WeakReference<>(ime);
    }

    public static void editorFinished() {
        revision++;
        keyboard.clear();
        if (open != null) open.close();
    }

    public static void selectionChanged(int oldStart, int oldEnd, int newStart, int newEnd) {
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
            return "";
        }
    }

    private static void run() {
        InputMethodService ime = keyboard.get();
        if (ime == null || open != null) return;
        InputConnection editor = eligible(ime);
        if (editor == null) {
            notice(ime, "Grammar is unavailable in this field.");
            return;
        }
        String text = selected(editor);
        try {
            WritingConfig provider = WritingConfig.read(ime);
            Session session = new Session(ime, editor, text);
            open = session;
            if (provider == null || text.trim().isEmpty() || text.length() > 8000) {
                String message = provider == null ? "Configure a provider before sending any text."
                        : text.length() > 8000 ? "Select at most 8,000 characters."
                        : "Highlight the text you want to improve, then open Grammar again.";
                session.show(new AlertDialog.Builder(ime, android.R.style.Theme_Material_Light_Dialog_Alert)
                        .setTitle("Grammar").setMessage(message)
                        .setPositiveButton("Settings", (dialog, which) -> settings(ime))
                        .setNegativeButton("Close", null));
                return;
            }
            session.confirm(provider);
        } catch (Exception e) {
            if (open != null) open.close();
            notice(ime, "Could not open Grammar settings.");
        }
    }

    private static void settings(InputMethodService ime) {
        try {
            ime.startActivity(new Intent(ime, GrammarSettings.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            notice(ime, "Could not open Grammar settings.");
        }
    }

    private static void notice(InputMethodService ime, String message) {
        Toast.makeText(ime, message, Toast.LENGTH_SHORT).show();
    }

    private static final class Session {
        final InputMethodService ime;
        final InputConnection editor;
        final String input;
        final long captured = revision;
        AlertDialog dialog;
        Future<?> task;
        boolean closed;

        Session(InputMethodService ime, InputConnection editor, String input) {
            this.ime = ime;
            this.editor = editor;
            this.input = input;
        }

        boolean valid() {
            return !closed && revision == captured && keyboard.get() == ime &&
                    eligible(ime) == editor && input.equals(selected(editor));
        }

        void confirm(WritingConfig config) {
            String destination = config.destination();
            String warning = config.url().getScheme().equalsIgnoreCase("http")
                    ? "\n\nThis local HTTP connection is not encrypted." : "";
            show(builder().setMessage("Send the selected text and prompt to " + destination + "?" + warning)
                    .setNegativeButton("Cancel", null)
                    .setNeutralButton("Settings", (d, which) -> settings(ime))
                    .setPositiveButton("Send", (d, which) -> send(config)));
        }

        void send(WritingConfig config) {
            if (!valid()) {
                notice(ime, "The selection changed. Open Grammar again.");
                close();
                return;
            }
            if (!show(builder().setMessage("Waiting for the provider…").setNegativeButton("Cancel", null))) return;
            task = NETWORK.submit(() -> {
                try {
                    String rewritten = WritingRequest.rewrite(config, input);
                    MAIN.post(() -> preview(rewritten));
                } catch (Exception e) {
                    String message = e instanceof WritingRequest.ProviderError
                            ? e.getMessage() : "Could not rewrite text. Check the endpoint, model, and connection.";
                    MAIN.post(() -> {
                        if (!closed) show(builder().setMessage(message).setPositiveButton("Close", null));
                    });
                }
            });
        }

        void preview(String text) {
            if (closed) return;
            if (!valid()) {
                close();
                return;
            }
            show(builder().setMessage(text).setNegativeButton("Cancel", null)
                    .setPositiveButton("Replace selection", (d, which) -> {
                        boolean replaced = false;
                        try {
                            replaced = valid() && editor.finishComposingText() && valid() &&
                                    editor.commitText(text, 1);
                        } catch (RuntimeException ignored) {
                            // The editor vanished or does not implement replacement.
                        }
                        if (!replaced) notice(ime, "Could not replace the selection.");
                    }));
        }

        AlertDialog.Builder builder() {
            return new AlertDialog.Builder(ime, android.R.style.Theme_Material_Light_Dialog_Alert)
                    .setTitle("Grammar");
        }

        boolean show(AlertDialog.Builder builder) {
            AlertDialog previous = dialog;
            Window imeWindow = ime.getWindow().getWindow();
            IBinder token = imeWindow == null ? null : imeWindow.getDecorView().getWindowToken();
            if (closed || token == null) {
                close();
                return false;
            }
            AlertDialog next = builder.create();
            Window window = next.getWindow();
            if (window == null) {
                close();
                return false;
            }
            window.setType(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.token = token;
            window.setAttributes(attributes);
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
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
