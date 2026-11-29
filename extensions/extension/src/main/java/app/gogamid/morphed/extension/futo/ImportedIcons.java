package app.gogamid.morphed.extension.futo;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import android.util.TypedValue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/** Runtime icons are local masks, not APK resource files. */
public final class ImportedIcons {
    private static final int SLOT_BASE = 0x6e080000;
    private static final int PLACEHOLDER_PNG = 0x7f0800bf;
    private static final int SIZE = 96, INSET = 12;
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static volatile Map<Integer, Bitmap> icons = new LinkedHashMap<>();

    private ImportedIcons() {}

    static int slot(int index) { return SLOT_BASE + index; }
    private static boolean reserved(int id) { return id >= SLOT_BASE && id < SLOT_BASE + PromptShortcuts.LIMIT; }

    static void install(Map<Integer, Bitmap> values) { icons = new LinkedHashMap<>(values); }

    static String importPng(InputStream stream) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = stream.read(buffer)) != -1;) {
            if (bytes.size() + n > MAX_BYTES) throw new IOException("PNG must be at most 2 MB.");
            bytes.write(buffer, 0, n);
        }
        byte[] data = bytes.toByteArray();
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (!"image/png".equals(options.outMimeType) || options.outWidth < 1 || options.outHeight < 1) {
            throw new IOException("Choose a valid PNG image.");
        }
        if (options.outWidth > 1024 || options.outHeight > 1024) {
            throw new IOException("PNG dimensions must be at most 1024 × 1024.");
        }
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap original = BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (original == null) throw new IOException("Could not decode that PNG.");
        Bitmap normalized = null;
        try {
            normalized = mask(original);
            bytes.reset();
            if (!normalized.compress(Bitmap.CompressFormat.PNG, 100, bytes)) throw new IOException("Could not save icon.");
            return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
        } finally {
            original.recycle();
            if (normalized != null) normalized.recycle();
        }
    }

    private static Bitmap mask(Bitmap bitmap) throws IOException {
        int width = bitmap.getWidth(), height = bitmap.getHeight();
        int left = width, right = 0, top = height, bottom = 0;
        boolean hasVisible = false, hasTransparent = false;
        int[] pixels = new int[width];
        for (int y = 0; y < height; y++) {
            bitmap.getPixels(pixels, 0, width, 0, y, width, 1);
            for (int x = 0; x < width; x++) {
                int alpha = pixels[x] >>> 24;
                if (alpha < 16) hasTransparent = true;
                if (alpha < 16) continue;
                hasVisible = true;
                left = Math.min(left, x); right = Math.max(right, x + 1);
                top = Math.min(top, y); bottom = Math.max(bottom, y + 1);
            }
        }
        if (!hasVisible || !hasTransparent) throw new IOException("Use a visible symbol on a transparent background.");
        Rect crop = new Rect(left, top, right, bottom);
        float scale = (float) (SIZE - 2 * INSET) / Math.max(crop.width(), crop.height());
        float w = crop.width() * scale, h = crop.height() * scale;
        Bitmap result = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        paint.setColorFilter(new android.graphics.PorterDuffColorFilter(
                android.graphics.Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN));
        new Canvas(result).drawBitmap(bitmap, crop,
                new RectF((SIZE - w) / 2, (SIZE - h) / 2, (SIZE + w) / 2, (SIZE + h) / 2), paint);
        return result;
    }

    static Bitmap decode(String png) {
        if (png.isEmpty() || png.length() > 65_536) return null;
        try {
            byte[] data = Base64.decode(png, Base64.NO_WRAP);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, options);
            if (options.outWidth != SIZE || options.outHeight != SIZE || !"image/png".equals(options.outMimeType)) return null;
            options.inJustDecodeBounds = false;
            Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length, options);
            if (bitmap != null) bitmap.setDensity(640);
            return bitmap;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public static void resourceValue(Resources resources, int id, TypedValue result, boolean resolveRefs) {
        resources.getValue(reserved(id) ? PLACEHOLDER_PNG : id, result, resolveRefs);
    }

    public static Drawable drawable(Resources resources, int id, Resources.Theme theme) {
        if (!reserved(id)) return resources.getDrawable(id, theme);
        Bitmap bitmap = icons.get(id);
        return bitmap == null ? resources.getDrawable(PLACEHOLDER_PNG, theme) : new BitmapDrawable(resources, bitmap);
    }

    public static Drawable shortcutDrawable(Context context, int id) {
        return reserved(id) ? drawable(context.getResources(), id, context.getTheme()) : null;
    }
}
