package app.gogamid.morphed.extension.futo;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Non-exported configuration screen; never receives any editor text. */
public final class GrammarSettings extends Activity {
    private LinearLayout form;
    private WritingConfig saved;
    private EditText endpoint;
    private EditText model;
    private EditText key;
    private EditText prompt;
    private CheckBox clear;
    private TextView status;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        ScrollView scroll = new ScrollView(this);
        scroll.setSaveEnabled(false);
        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        int margin = Math.round(18 * getResources().getDisplayMetrics().density);
        form.setPadding(margin, margin, margin, margin);
        scroll.addView(form);
        setContentView(scroll);

        TextView title = label("Grammar settings");
        title.setTextSize(23);
        label("Unofficial Morphed modification of FUTO Keyboard. Grammar sends only selected text " +
                "after you confirm. Your provider may retain what you send.");
        status = new TextView(this);
        try {
            saved = WritingConfig.read(this);
        } catch (Exception e) {
            status.setText("Could not load saved settings. You can save a new configuration.");
        }
        endpoint = field("Full API URL ending in /chat/completions",
                saved == null ? WritingConfig.DEFAULT_URL : saved.endpoint,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        model = field("Model ID", saved == null ? WritingConfig.DEFAULT_MODEL : saved.model, InputType.TYPE_CLASS_TEXT);
        key = field(saved != null && !saved.key.isEmpty() ? "API key (saved; leave blank to keep)" : "API key (optional)",
                "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        clear = new CheckBox(this);
        clear.setText("Remove saved key");
        if (saved != null && !saved.key.isEmpty()) form.addView(clear);
        prompt = field("Prompt", saved == null ? WritingConfig.DEFAULT_PROMPT : saved.prompt,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        prompt.setMinLines(3);
        Button save = new Button(this);
        save.setText("Save");
        save.setOnClickListener(view -> save());
        form.addView(save);
        form.addView(status);
    }

    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        form.addView(view);
        return view;
    }

    private EditText field(String label, String initial, int type) {
        TextView caption = label(label);
        EditText edit = new EditText(this);
        edit.setId(View.generateViewId());
        caption.setLabelFor(edit.getId());
        edit.setSaveEnabled(false);
        edit.setInputType(type);
        edit.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        edit.setText(initial);
        form.addView(edit);
        return edit;
    }

    private void save() {
        String url = endpoint.getText().toString().trim();
        String apiKey = key.getText().toString().trim();
        if (apiKey.isEmpty() && !clear.isChecked() && saved != null && !saved.key.isEmpty()) {
            if (!url.equals(saved.endpoint)) {
                status.setText("Re-enter or remove the saved key before changing the provider URL.");
                return;
            }
            apiKey = saved.key;
        }
        WritingConfig config = new WritingConfig(url, model.getText().toString().trim(), apiKey,
                prompt.getText().toString().trim());
        if (!config.valid()) {
            status.setText("Check the URL, model and prompt. Use HTTPS, or HTTP with a private IPv4 address and no key.");
            return;
        }
        try {
            WritingConfig.save(this, config);
            finish();
        } catch (Exception e) {
            status.setText("Could not save provider settings securely.");
        }
    }
}
