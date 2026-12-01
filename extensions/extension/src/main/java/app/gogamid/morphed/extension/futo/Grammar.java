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
import android.text.style.ForegroundColorSpan;
import android.text.style.UnderlineSpan;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Toast;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.PopupMenu;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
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
    private static final int MAX_INPUT = 32_000;
    private static WeakReference<InputMethodService> keyboard = new WeakReference<>(null);
    private static long revision;
    private static int selectionStart = -1, selectionEnd = -1;
    private static boolean overridden;
    private static boolean changingPromptConnection;
    private static Session open;

    private Grammar() {}

    public static Map<String, Object> appendAction(Map<String, Object> original, Object action, Object ask) {
        Map<String, Object> actions = new LinkedHashMap<>(original);
        actions.put("morphed_grammar", action);
        actions.put("morphed_ask_ai", ask);
        PromptShortcuts.append(actions, action);
        return actions;
    }

    public static final class Press implements Function2<Object, Object, Unit> {
        private final String preset;
        public Press() { this(null); }
        Press(String preset) { this.preset = preset; }

        @Override public Unit invoke(Object manager, Object state) {
            run(preset, false);
            return Unit.INSTANCE;
        }
    }

    public static final class Ask implements Function2<Object, Object, Unit> {
        public Ask() {}

        @Override public Unit invoke(Object manager, Object state) {
            run(null, true);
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
            Session session = open;
            if (session != null && session.reviewVisible) MAIN.post(() -> {
                if (session.reviewVisible && !session.waiting && !session.closed) session.preview();
            });
        }
    }

    public static void overrideChanged(InputConnection override) {
        overridden = override != null;
        if (changingPromptConnection) return;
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
            int start = Math.min(selectionStart, selectionEnd), end = Math.max(selectionStart, selectionEnd);
            if (start >= 0 && end > start && (value == null || value.length() != end - start)) {
                if (end - start > MAX_INPUT) return null;
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    android.view.inputmethod.SurroundingText surrounding = editor.getSurroundingText(0, 0, 0);
                    if (surrounding != null && surrounding.getOffset() >= 0) {
                        int from = Math.min(surrounding.getSelectionStart(), surrounding.getSelectionEnd());
                        int to = Math.max(surrounding.getSelectionStart(), surrounding.getSelectionEnd());
                        CharSequence text = surrounding.getText();
                        if (text != null && from >= 0 && to <= text.length() &&
                                from + surrounding.getOffset() == start && to + surrounding.getOffset() == end) {
                            return text.subSequence(from, to).toString();
                        }
                    }
                }
                android.view.inputmethod.ExtractedTextRequest request = new android.view.inputmethod.ExtractedTextRequest();
                request.hintMaxChars = MAX_INPUT + 1;
                android.view.inputmethod.ExtractedText extracted = editor.getExtractedText(request, 0);
                if (extracted == null || extracted.text == null || extracted.partialStartOffset >= 0 ||
                        extracted.startOffset < 0 || extracted.startOffset > start ||
                        end - extracted.startOffset > extracted.text.length() ||
                        Math.min(extracted.selectionStart, extracted.selectionEnd) != start - extracted.startOffset ||
                        Math.max(extracted.selectionStart, extracted.selectionEnd) != end - extracted.startOffset) return null;
                value = extracted.text.subSequence(start - extracted.startOffset, end - extracted.startOffset);
            }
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

    private static void run(String shortcutId, boolean ask) {
        InputMethodService ime = keyboard.get();
        if (ime == null || open != null) return;
        InputConnection editor = eligible(ime);
        if (editor == null) {
            EditorInfo info = ime.getCurrentInputEditorInfo();
            notice(ime, info != null && (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
                    ? "This app marked the field private. AI Actions will not send text from it."
                    : "AI Actions is unavailable in this editor.");
            return;
        }
        try {
            ActionLibrary library = ActionLibrary.load(ime);
            ActionLibrary.Preset shortcut = shortcutId == null ? null : library.shortcut(shortcutId);
            if (shortcutId != null && shortcut == null) {
                notice(ime, "This shortcut was removed. Restart FUTO to update the action list.");
                return;
            }
            String selection = selected(editor);
            if (selection == null) {
                notice(ime, "This editor did not provide the full selection. Copy the text, then place the cursor and try again.");
                return;
            }
            boolean noSelection = selection.isEmpty() && selectionStart == selectionEnd;
            String text = noSelection && !library.providers.isEmpty() ? copiedText(ime) : selection;
            Session session = new Session(ime, editor, text, noSelection);
            open = session;
            if (library.providers.isEmpty() || (!ask && library.actions.isEmpty()) ||
                    (!ask && text.trim().isEmpty()) || text.length() > MAX_INPUT) {
                String message = library.providers.isEmpty() ? "Add a provider before sending any text."
                        : library.actions.isEmpty() ? "Add an action to get started."
                        : text.length() > MAX_INPUT ? "Use at most 32,000 characters, or split the text into sections."
                        : "Select text or copy plain text, then open AI Actions again.";
                session.message("AI Actions", message, false, null);
                return;
            }
            if (ask) {
                ActionLibrary.Provider provider = library.provider(library.defaultProvider);
                if (provider == null) session.message("Ask AI", "Set a default provider in Settings.", false, null);
                else session.ask(provider);
            } else if (shortcut == null) session.choose(library);
            else session.start(shortcut, library.resolve(shortcut));
        } catch (Exception e) {
            if (open != null) open.close();
            notice(ime, "Could not open AI Actions settings.");
        }
    }

    private static void settings(InputMethodService ime) {
        try {
            ime.startActivity(new Intent(ime, GrammarSettings.class)
                    .putExtra(ReviewTheme.PALETTE, new ReviewTheme(ime).palette())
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
        boolean waiting;
        boolean reviewVisible;
        int resultX, resultY;
        Runnable deadline;
        int requestId;
        ActionLibrary.Provider provider;
        ActionLibrary.Preset action;
        String lastResult;
        Attempt lastSuccessful;
        ReplyMarkdown formatted;
        InputConnection promptConnection;

        Session(InputMethodService ime, InputConnection editor, String input, boolean fromClipboard) {
            this.ime = ime;
            this.editor = editor;
            this.input = input;
            this.fromClipboard = fromClipboard;
            theme = new ReviewTheme(ime);
        }

        boolean valid() {
            return sameEditor() && revision == captured &&
                    (fromClipboard ? selectionStart == selectionEnd &&
                    "".equals(selected(editor)) : input.equals(selected(editor)));
        }

        boolean sameEditor() {
            return !closed && keyboard.get() == ime && eligible(ime) == editor;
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
                    start(entry, target);
                }));
            }
            panel.button("Settings", false, () -> settings(ime));
            panel.button("Close", false, this::close);
            show(panel.root);
        }

        String source() { return fromClipboard ? (input.trim().isEmpty() ? "No source text" : "Clipboard") : "Selected text"; }

        void start(ActionLibrary.Preset preset, ActionLibrary.Provider target) {
            if (target == null) {
                message(preset.name, "Choose a provider for this action in Settings.", false, null);
                return;
            }
            provider = target;
            action = preset;
            send(false);
        }

        void send(boolean retry) {
            submit(input, action.prompt, retry);
        }

        void submit(String baseline, String instruction, boolean retry) {
            submit(baseline, instruction, retry, action.effort);
        }

        void submit(String baseline, String instruction, boolean retry, String effort) {
            if (lastResult == null ? !valid() : !sameEditor()) {
                notice(ime, "The selection changed. Open AI Actions again.");
                close();
                return;
            }
            WritingConfig config = provider.config(instruction);
            Runnable again = () -> submit(baseline, instruction, retry, effort);
            if (!message(action.name, "Waiting for " + provider.name + "…", true, null)) return;
            waiting = true;
            int id = ++requestId;
            deadline = () -> {
                if (!complete(id)) return;
                requestId++;
                if (task != null) task.cancel(true);
                message(action.name, "The provider took too long. Try a shorter selection or a lower thinking level.", false, again);
            };
            MAIN.postDelayed(deadline, 125_000);
            task = NETWORK.submit(() -> {
                try {
                    String rewritten = WritingRequest.rewrite(config, baseline, retry, effort);
                    ReplyMarkdown markdown = ReplyMarkdown.parse(rewritten);
                    MAIN.post(() -> {
                        if (!complete(id)) return;
                        lastResult = rewritten;
                        lastSuccessful = new Attempt(baseline, instruction, effort);
                        formatted = markdown;
                        preview();
                    });
                } catch (Exception e) {
                    String message = e instanceof WritingRequest.ProviderError
                            ? e.getMessage() : e instanceof java.net.SocketTimeoutException
                            ? "The provider timed out. Try a shorter selection or a lower thinking level."
                            : "Could not read a rewrite from the provider. Check the model and connection.";
                    MAIN.post(() -> {
                        if (complete(id)) message(action.name, message, false, again);
                    });
                }
            });
        }

        private static final class Attempt {
            final String input, instruction, effort;

            Attempt(String input, String instruction, String effort) {
                this.input = input;
                this.instruction = instruction;
                this.effort = effort;
            }
        }

        boolean complete(int id) {
            if (closed || requestId != id) return false;
            waiting = false;
            if (deadline != null) MAIN.removeCallbacks(deadline);
            deadline = null;
            return true;
        }

        void preview() {
            if (closed) return;
            if (!sameEditor()) {
                close();
                return;
            }
            String text = lastResult;
            boolean canWrite = valid();
            LinearLayout card = card();
            LinearLayout header = row();
            TextView title = theme.text(action.name, 16, theme.ink);
            title.setMaxLines(1);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
            header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            View grip = theme.text("⠿", 18, theme.muted);
            grip.setPadding(theme.dp(10), 0, theme.dp(10), 0);
            grip.setMinHeight(theme.dp(44));
            ((TextView) grip).setGravity(Gravity.CENTER);
            header.addView(grip, 0);
            bindDrag(grip);
            bindDrag(title);
            grip.setContentDescription("Drag to move result");
            TextView close = theme.compact("×", false, false, this::close);
            close.setContentDescription("Close result");
            header.addView(close);
            card.addView(header);
            ScrollView scroll = new ScrollView(ime) {
                @Override protected void onMeasure(int width, int height) {
                    int cap = Math.min(theme.dp(238),
                            Math.round(ime.getResources().getDisplayMetrics().heightPixels * .36f));
                    if (MeasureSpec.getMode(height) != MeasureSpec.UNSPECIFIED) cap = Math.min(cap, MeasureSpec.getSize(height));
                    super.onMeasure(width, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
                }
            };
            scroll.addView(replyBody());
            card.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
            View divider = new View(ime);
            divider.setBackgroundColor(theme.outline);
            card.addView(divider, new LinearLayout.LayoutParams(-1, theme.dp(1)));
            LinearLayout footer = row();
            String verb = fromClipboard ? "Insert" : "Replace";
            footer.addView(theme.compact("Try again", false, true, () -> send(true)), new LinearLayout.LayoutParams(0, -2, 1));
            footer.addView(theme.compact("Copy", false, false, () -> output(text, false, true)));
            TextView more = theme.compact("⋯", false, false, null);
            more.setContentDescription("More result actions");
            more.setOnClickListener(v -> {
                PopupMenu menu = new PopupMenu(ime, more);
                menu.getMenu().add("Refine with a prompt…").setOnMenuItemClickListener(item -> { refine(); return true; });
                Attempt attempt = lastSuccessful;
                if (attempt != null) {
                    android.view.SubMenu levels = menu.getMenu().addSubMenu("Retry with thinking level");
                    for (int i = 0; i < ThinkingLevels.VALUES.length; i++) {
                        String effort = ThinkingLevels.VALUES[i];
                        if (!ThinkingLevels.offers(provider.protocol, effort)) continue;
                        String label = ThinkingLevels.LABELS[i] + (effort.equals(attempt.effort) ? " (current)" : "");
                        levels.add(label).setOnMenuItemClickListener(item -> {
                            submit(attempt.input, attempt.instruction, true, effort);
                            return true;
                        });
                    }
                }
                if (canWrite) menu.getMenu().add(verb + " & copy").setOnMenuItemClickListener(item -> {
                        output(text, true, true);
                        return true;
                    });
                menu.show();
            });
            footer.addView(more);
            if (canWrite) footer.addView(theme.compact(verb, true, true, () -> output(text, true, false)),
                    new LinearLayout.LayoutParams(0, -2, 1.1f));
            card.addView(footer);
            if (!canWrite) card.addView(theme.text("The selection changed. You can still copy the result.", 12, theme.muted));
            reviewVisible = show(card, false, true);
        }

        private View replyBody() {
            LinearLayout body = new LinearLayout(ime);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(theme.dp(4), theme.dp(4), theme.dp(4), theme.dp(10));
            if (formatted == null || formatted.text.length() == 0 && formatted.tables.isEmpty()) {
                body.addView(replyText(lastResult));
                return body;
            }
            int start = 0;
            for (ReplyMarkdown.Table table : formatted.tables) {
                if (table.offset > start) body.addView(replyText(renderReply(formatted, start, table.offset)));
                body.addView(tableView(table));
                start = table.offset;
                if (start < formatted.text.length() && formatted.text.charAt(start) == '\n') start++;
            }
            if (start < formatted.text.length()) body.addView(replyText(renderReply(formatted, start, formatted.text.length())));
            return body;
        }

        private TextView replyText(CharSequence text) {
            TextView view = theme.text(text, 16, theme.ink);
            view.setLineSpacing(theme.dp(3), 1f);
            return view;
        }

        private View tableView(ReplyMarkdown.Table table) {
            android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(ime);
            scroll.setFillViewport(false);
            android.widget.TableLayout grid = new android.widget.TableLayout(ime);
            int[] widths = new int[table.align.size()];
            for (java.util.List<ReplyMarkdown> row : table.rows) {
                for (int i = 0; i < row.size(); i++) {
                    int estimate = (int) Math.min(232L, 24 + row.get(i).text.length() * 7L);
                    widths[i] = Math.max(widths[i], Math.max(84, estimate));
                }
            }
            for (int index = 0; index < table.rows.size(); index++) {
                android.widget.TableRow row = new android.widget.TableRow(ime);
                boolean header = index == 0;
                for (int col = 0; col < widths.length; col++) {
                    ReplyMarkdown cell = table.rows.get(index).get(col);
                    TextView text = theme.text(renderReply(cell, 0, cell.text.length()), 14,
                            header ? theme.cardInk : theme.ink);
                    text.setPadding(theme.dp(8), theme.dp(7), theme.dp(8), theme.dp(7));
                    String align = table.align.get(col);
                    text.setGravity(Gravity.TOP | (align.endsWith(":")
                            ? (align.startsWith(":") ? Gravity.CENTER_HORIZONTAL : Gravity.RIGHT)
                            : Gravity.LEFT));
                    android.graphics.drawable.GradientDrawable background = theme.rounded(
                            header ? theme.card : theme.surface, 0);
                    background.setStroke(theme.dp(1), theme.outline);
                    text.setBackground(background);
                    if (header) {
                        text.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
                        if (android.os.Build.VERSION.SDK_INT >= 28) text.setAccessibilityHeading(true);
                    }
                    row.addView(text, new android.widget.TableRow.LayoutParams(theme.dp(widths[col]), -1));
                }
                grid.addView(row, new android.widget.TableLayout.LayoutParams(-1, -2));
            }
            scroll.addView(grid, new android.widget.HorizontalScrollView.LayoutParams(-2, -2));
            return scroll;
        }

        private void bindDrag(View handle) {
            handle.setOnTouchListener(new View.OnTouchListener() {
                float downX, downY;
                int left, top, width, height, initialX, initialY;
                final android.graphics.Rect visible = new android.graphics.Rect();
                boolean dragging;

                @Override public boolean onTouch(View view, android.view.MotionEvent event) {
                    Window window = dialog == null ? null : dialog.getWindow();
                    if (window == null || !reviewVisible) return false;
                    switch (event.getActionMasked()) {
                        case android.view.MotionEvent.ACTION_DOWN:
                            downX = event.getRawX();
                            downY = event.getRawY();
                            initialX = resultX; initialY = resultY;
                            View decor = window.getDecorView();
                            int[] location = new int[2];
                            decor.getLocationOnScreen(location);
                            left = location[0]; top = location[1];
                            width = decor.getWidth(); height = decor.getHeight();
                            decor.getWindowVisibleDisplayFrame(visible);
                            dragging = false;
                            return true;
                        case android.view.MotionEvent.ACTION_MOVE:
                            int dx = Math.round(event.getRawX() - downX);
                            int dy = Math.round(event.getRawY() - downY);
                            if (!dragging && Math.max(Math.abs(dx), Math.abs(dy)) < theme.dp(6)) return true;
                            dragging = true;
                            resultX = initialX + clamp(dx, visible.left - left, visible.right - left - width);
                            resultY = initialY + clamp(dy, visible.top - top, visible.bottom - top - height);
                            WindowManager.LayoutParams params = window.getAttributes();
                            params.x = resultX; params.y = resultY;
                            window.setAttributes(params);
                            return true;
                        case android.view.MotionEvent.ACTION_UP:
                            if (!dragging) view.performClick();
                            return true;
                        case android.view.MotionEvent.ACTION_CANCEL:
                            return true;
                        default: return true;
                    }
                }
            });
        }

        private static int clamp(int value, int lower, int upper) {
            return lower <= upper ? Math.max(lower, Math.min(upper, value)) : 0;
        }

        LinearLayout card() {
            LinearLayout card = new LinearLayout(ime);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(theme.dp(14), theme.dp(4), theme.dp(14), theme.dp(6));
            card.setBackground(theme.rounded(theme.surface, 24));
            return card;
        }

        LinearLayout row() {
            LinearLayout row = new LinearLayout(ime);
            row.setGravity(Gravity.CENTER_VERTICAL);
            return row;
        }

        void refine() {
            if (!sameEditor() || lastResult == null) return;
            prompt("Refine current draft", "Refine", lastResult, this::preview, false);
        }

        void ask(ActionLibrary.Provider target) {
            provider = target;
            prompt("Ask AI", "Run", input, this::close, true);
        }

        void prompt(String title, String submitLabel, String draft, Runnable cancel, boolean ask) {
            LinearLayout panel = card();
            panel.addView(theme.text(title, 18, theme.ink));
            if (ask) panel.addView(theme.text(source() + " · " + provider.name + " · " +
                    provider.config("Ask AI").destination(), 13, theme.muted));
            EditText prompt = new EditText(ime);
            prompt.setHint("What should change?");
            prompt.setTextColor(theme.cardInk);
            prompt.setHintTextColor(theme.cardMuted);
            prompt.setHighlightColor(theme.addition);
            android.graphics.drawable.GradientDrawable promptSurface = theme.rounded(theme.card, 12);
            promptSurface.setStroke(theme.dp(1), theme.outline);
            prompt.setBackground(promptSurface);
            prompt.setPadding(theme.dp(12), theme.dp(10), theme.dp(12), theme.dp(10));
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                android.graphics.drawable.Drawable cursor = prompt.getTextCursorDrawable();
                if (cursor != null) {
                    cursor = cursor.mutate();
                    cursor.setTint(theme.cardInk);
                    prompt.setTextCursorDrawable(cursor);
                }
            }
            prompt.setTextSize(16);
            prompt.setMinLines(2);
            prompt.setMaxLines(3);
            prompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            prompt.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            prompt.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            prompt.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1000)});
            prompt.setSaveEnabled(false);
            panel.addView(prompt, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout buttons = row();
            buttons.setGravity(Gravity.END);
            buttons.addView(theme.compact("Cancel", false, false, () -> {
                if (endPrompt()) cancel.run(); else close();
            }));
            buttons.addView(theme.compact(submitLabel, true, false, () -> {
                String instruction = prompt.getText().toString().trim();
                if (instruction.isEmpty()) {
                    notice(ime, "Enter an instruction.");
                    return;
                }
                if (!endPrompt()) {
                    close();
                    return;
                }
                if (ask) action = new ActionLibrary.Preset("morphed_ask_ai", "Ask AI", instruction, provider.id, false);
                submit(draft, instruction, false);
            }));
            panel.addView(buttons);
            if (!show(panel, true)) return;
            prompt.requestFocus();
            EditorInfo info = new EditorInfo();
            InputConnection connection = prompt.onCreateInputConnection(info);
            if (connection == null || !setPromptConnection(connection, info)) {
                notice(ime, "Could not open prompt input.");
                if (endPrompt()) cancel.run(); else close();
            }
        }

        boolean setPromptConnection(InputConnection connection, EditorInfo info) {
            changingPromptConnection = true;
            try {
                if (connection != null) promptConnection = connection;
                ime.getClass().getMethod("overrideInputConnection", InputConnection.class, EditorInfo.class)
                        .invoke(ime, connection, info);
                if (connection == null) promptConnection = null;
                return true;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                return false;
            } finally {
                changingPromptConnection = false;
            }
        }

        boolean endPrompt() {
            if (promptConnection == null) return true;
            if (ime.getCurrentInputConnection() != promptConnection) {
                promptConnection = null;
                return !overridden;
            }
            return setPromptConnection(null, null);
        }

        void output(String text, boolean replace, boolean copy) {
            if (!sameEditor()) return;
            if (replace && !valid()) {
                preview();
                return;
            }
            boolean copied = copy && copy(text);
            boolean replaced = replace && replace(text);
            if (copy && !copied) notice(ime, "Could not copy the result.");
            if (replace && !replaced) notice(ime, fromClipboard ? "Could not insert at the cursor." :
                    "Could not replace the selection.");
            if (copy && !replace && copied) notice(ime, "Copied.");
            if (replaced || (replace && copied)) close();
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

        CharSequence renderReply(ReplyMarkdown markdown, int from, int to) {
            SpannableStringBuilder text = new SpannableStringBuilder(markdown.text.subSequence(from, to));
            for (ReplyMarkdown.Span span : markdown.spans) {
                int start = Math.max(span.start, from) - from, end = Math.min(span.end, to) - from;
                if (start >= end) continue;
                int flags = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE;
                switch (span.style) {
                    case HEADING:
                        text.setSpan(new android.text.style.RelativeSizeSpan(1.25f), start, end, flags);
                        // Headings are bold as well.
                    case BOLD:
                        text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, end, flags);
                        break;
                    case ITALIC:
                        text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC), start, end, flags);
                        break;
                    case CODE:
                        text.setSpan(new android.text.style.TypefaceSpan("monospace"), start, end, flags);
                        text.setSpan(new BackgroundColorSpan(theme.card), start, end, flags);
                        text.setSpan(new ForegroundColorSpan(theme.cardInk), start, end, flags);
                        break;
                    case QUOTE:
                        text.setSpan(new ForegroundColorSpan(theme.muted), start, end, flags);
                        break;
                    case LINK:
                        text.setSpan(new UnderlineSpan(), start, end, flags);
                        break;
                    case STRIKE:
                        text.setSpan(new android.text.style.StrikethroughSpan(), start, end, flags);
                        break;
                }
            }
            return text;
        }

        boolean message(String title, String text, boolean waiting, Runnable retry) {
            Panel panel = new Panel(title, source());
            panel.add(panel.body, theme.text(text, 16, theme.ink));
            if (waiting) {
                ProgressBar bar = new ProgressBar(ime);
                bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(theme.primary));
                panel.body.addView(bar, new LinearLayout.LayoutParams(theme.dp(32), theme.dp(32)));
            } else if (retry != null) {
                panel.button("Try again", true, retry);
                if (lastResult != null) panel.button("Previous result", false, this::preview);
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
            return show(content, false);
        }

        boolean show(View content, boolean typing) {
            return show(content, typing, false);
        }

        boolean show(View content, boolean typing, boolean floatingResult) {
            reviewVisible = false;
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
            if (floatingResult) {
                attributes.gravity = Gravity.CENTER;
                attributes.x = resultX;
                attributes.y = resultY;
            }
            window.setAttributes(attributes);
            window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            if (typing) {
                window.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            }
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
            endPrompt();
            if (dialog != null) dialog.dismiss();
            if (task != null) task.cancel(true);
            if (deadline != null) MAIN.removeCallbacks(deadline);
        }
    }
}
