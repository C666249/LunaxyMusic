package com.xingyu.music.ui;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;

import java.io.IOException;
import java.io.InputStream;

/** A small filtered texture blurs the wallpaper on all supported Android versions. */
public final class PlayerWallpaper {
    private static final int EDGE = 36;

    private PlayerWallpaper() {}

    public static Bitmap fromCover(Bitmap cover) {
        if (cover == null || cover.isRecycled()) return null;
        return Bitmap.createScaledBitmap(cover, size(cover.getWidth(), cover.getHeight()),
                size(cover.getHeight(), cover.getWidth()), true);
    }

    public static Bitmap fromDocument(ContentResolver resolver, Uri uri) throws IOException {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri), (decoder, info, source) -> {
                int width = info.getSize().getWidth();
                int height = info.getSize().getHeight();
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setTargetSize(size(width, height), size(height, width));
            });
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("Invalid wallpaper");
        options.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(options.outWidth, options.outHeight) / EDGE));
        options.inJustDecodeBounds = false;
        try (InputStream input = resolver.openInputStream(uri)) {
            Bitmap bitmap = fromCover(BitmapFactory.decodeStream(input, null, options));
            if (bitmap == null) throw new IOException("Invalid wallpaper");
            return bitmap;
        }
    }

    private static int size(int edge, int other) {
        return Math.max(1, Math.round(edge * Math.min(1f, EDGE / (float) Math.max(edge, other))));
    }
}
