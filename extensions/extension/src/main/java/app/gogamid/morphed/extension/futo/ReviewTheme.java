package app.gogamid.morphed.extension.futo;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.inputmethodservice.InputMethodService;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import java.lang.reflect.Method;

/** View-based UI using FUTO's shipped Material color roles without bundling Compose again. */
final class ReviewTheme {
    static final String PALETTE = "morphed_futo_palette";
    final Context context;
    final int surface, card, ink, muted, primary, onPrimary, addition, removal;
    final int cardInk, cardMuted, additionInk, outline;

    ReviewTheme(Context context) {
        this(context, null);
    }

    ReviewTheme(Context context, int[] keyboardPalette) {
        this.context = context;
        boolean night = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int[] colors = {night ? 0xff1e1b22 : 0xfffffbff, night ? 0xff302d37 : 0xfff1edf6,
                night ? 0xffe8e1eb : 0xff1e1b22, night ? 0xffccc4d2 : 0xff49454f,
                night ? 0xffcfbcff : 0xff625b92, night ? 0xff33275a : Color.WHITE,
                night ? 0xff275044 : 0xffc1eedc, night ? 0xff66352f : 0xffffd9d3};
        if (keyboardPalette != null && keyboardPalette.length == 8) {
            colors = keyboardPalette;
        } else if (context instanceof InputMethodService) {
            try {
                Object scheme = context.getClass().getMethod("getColorScheme").invoke(context);
                Object base = scheme.getClass().getField("base").get(scheme);
                Method argb = Class.forName("androidx.compose.ui.graphics.ColorKt")
                        .getMethod("toArgb-8_81llA", long.class);
                String[] roles = {"surface", "surfaceContainerHigh", "onSurface", "onSurfaceVariant",
                        "primary", "onPrimary", "tertiaryContainer", "errorContainer"};
                int[] nativeColors = new int[roles.length];
                for (int i = 0; i < roles.length; i++) {
                    long packed = base.getClass().getField(roles[i]).getLong(base);
                    nativeColors[i] = (Integer) argb.invoke(null, packed);
                }
                colors = nativeColors;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep the accessible light/dark fallback if a theme cannot be read.
            }
        } else {
            String[] roles = {"colorSurface", "colorSurfaceContainerHigh", "colorOnSurface", "colorOnSurfaceVariant",
                    "colorPrimary", "colorOnPrimary", "colorTertiaryContainer", "colorErrorContainer"};
            for (int i = 0; i < roles.length; i++) {
                int attr = context.getResources().getIdentifier(roles[i], "attr", context.getPackageName());
                TypedValue value = new TypedValue();
                if (attr != 0 && context.getTheme().resolveAttribute(attr, value, true)) {
                    if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                        colors[i] = value.data;
                    }
                }
            }
        }
        surface = PanelContrast.opaque(colors[0], night ? 0xff1e1b22 : 0xfffffbff);
        ink = PanelContrast.readable(colors[2], surface);
        muted = PanelContrast.readable(colors[3], surface);
        int container = PanelContrast.opaque(colors[1], surface);
        card = PanelContrast.ratio(container, surface) < 1.15 ? PanelContrast.blend(surface, ink, .09f) : container;
        cardInk = PanelContrast.readable(colors[2], card);
        cardMuted = PanelContrast.readable(colors[3], card);
        int accent = PanelContrast.opaque(colors[4], surface);
        primary = PanelContrast.ratio(accent, surface) < 3 ? ink : accent;
        onPrimary = PanelContrast.readable(colors[5], primary);
        int highlight = PanelContrast.blend(surface, PanelContrast.opaque(colors[6], surface), .65f);
        addition = PanelContrast.ratio(highlight, surface) < 1.2 ? PanelContrast.blend(surface, primary, .22f) : highlight;
        additionInk = PanelContrast.readable(ink, addition);
        removal = PanelContrast.opaque(colors[7], surface);
        outline = PanelContrast.blend(surface, ink, .26f);
    }

    int[] palette() { return new int[]{surface, card, ink, muted, primary, onPrimary, addition, removal}; }

    int dp(float n) { return Math.round(n * context.getResources().getDisplayMetrics().density); }

    GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(radius));
        shape.setColor(color);
        return shape;
    }

    TextView text(CharSequence value, int size, int color) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    TextView control(String label, boolean prominent, Runnable click) {
        return button(label, prominent, false, false, click);
    }

    TextView compact(String label, boolean prominent, boolean flexible, Runnable click) {
        return button(label, prominent, true, flexible, click);
    }

    private TextView button(String label, boolean prominent, boolean compact, boolean flexible, Runnable click) {
        int background = prominent ? primary : compact ? Color.TRANSPARENT : card;
        int foreground = prominent ? onPrimary : compact ? ink : cardInk;
        TextView view = text(label, 14, foreground);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        int horizontal = dp(compact ? (flexible ? 2 : 5) : 16);
        view.setPadding(horizontal, dp(6), horizontal, dp(6));
        view.setMinHeight(dp(48));
        if (compact && !flexible) view.setMinWidth(dp(48));
        view.setBackground(new RippleDrawable(ColorStateList.valueOf((foreground & 0x00ffffff) | 0x26000000),
                rounded(background, 24), rounded(Color.WHITE, 24)));
        view.setFocusable(true);
        if (click != null) view.setOnClickListener(ignored -> click.run());
        view.setAccessibilityDelegate(new android.view.View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(android.view.View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Button.class.getName());
            }
        });
        return view;
    }
}
