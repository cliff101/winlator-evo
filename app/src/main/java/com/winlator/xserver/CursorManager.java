package com.winlator.xserver;

import android.util.SparseArray;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

public class CursorManager extends XResourceManager {
    private final SparseArray<Cursor> cursors = new SparseArray<>();
    private final DrawableManager drawableManager;

    public CursorManager(DrawableManager drawableManager) {
        this.drawableManager = drawableManager;
    }

    public Cursor getCursor(int id) {
        return cursors.get(id);
    }

    public Cursor createCursor(int id, short x, short y, Pixmap sourcePixmap, Pixmap maskPixmap) {
        if (cursors.indexOfKey(id) >= 0) return null;
        Drawable drawable = drawableManager.createDrawable(0, sourcePixmap.drawable.width, sourcePixmap.drawable.height, sourcePixmap.drawable.visual);
        Cursor cursor = new Cursor(id, x, y, drawable, sourcePixmap.drawable, maskPixmap != null ? maskPixmap.drawable : null);
        cursors.put(id, cursor);
        triggerOnCreateResourceListener(cursor);
        return cursor;
    }

    public Cursor createCursor(int id, short x, short y, Drawable image, boolean premultiplied) {
        if (cursors.indexOfKey(id) >= 0) return null;
        Drawable drawable = drawableManager.createDrawable(0, image.width, image.height, image.visual);
        ByteBuffer src = image.getData();
        ByteBuffer dst = drawable.getData();
        // RENDER images have colors premultiplied by alpha, cursor images do not
        for (int i = 0; src != null && dst != null && i + 3 < src.capacity() && i + 3 < dst.capacity(); i += 4) {
            int alpha = src.get(i + 3) & 0xff;
            for (int c = 0; c < 3; c++) {
                int value = src.get(i + c) & 0xff;
                if (premultiplied) value = alpha > 0 ? Math.min(255, value * 255 / alpha) : 0;
                dst.put(i + c, (byte)value);
            }
            dst.put(i + 3, (byte)alpha);
        }
        drawable.forceUpdate();

        Cursor cursor = new Cursor(id, x, y, drawable, image, null);
        cursors.put(id, cursor);
        triggerOnCreateResourceListener(cursor);
        return cursor;
    }

    public void freeCursor(int id) {
        triggerOnFreeResourceListener(cursors.get(id));
        cursors.remove(id);
    }

    private static boolean isEmptyMaskImage(Drawable maskImage) {
        IntBuffer maskData = maskImage.getData().asIntBuffer();
        boolean result = true;
        for (int i = 0; i < maskData.capacity(); i++) {
            if (maskData.get(i) != 0x000000) {
                result = false;
                break;
            }
        }
        return result;
    }

    public void recolorCursor(Cursor cursor, byte foreRed, byte foreGreen, byte foreBlue, byte backRed, byte backGreen, byte backBlue) {
        if (cursor.maskImage != null) {
            boolean visible = !isEmptyMaskImage(cursor.maskImage);
            cursor.setVisible(visible);
            if (visible) cursor.cursorImage.drawAlphaMaskedBitmap(foreRed, foreGreen, foreBlue, backRed, backGreen, backBlue, cursor.sourceImage, cursor.maskImage);
        }
    }
}