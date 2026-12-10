package jp.co.prot.wallpaper.nagisa;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.IOException;
import java.io.InputStream;

/** Shared immutable bitmap cache. Renderer and lifecycle state remain per Engine/View. */
final class BitmapCache {
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(MAX_BYTES) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getRowBytes() * value.getHeight());
        }
    };

    private BitmapCache() {}

    static Bitmap get(Context context, String assetPath) throws IOException {
        synchronized (CACHE) {
            Bitmap hit = CACHE.get(assetPath);
            if (hit != null && !hit.isRecycled()) return hit;

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (InputStream input = context.getAssets().open(assetPath)) {
                Bitmap decoded = BitmapFactory.decodeStream(input, null, options);
                if (decoded == null) throw new IOException("BitmapFactory returned null for " + assetPath);
                CACHE.put(assetPath, decoded);
                return decoded;
            }
        }
    }

    static void clear() {
        synchronized (CACHE) {
            CACHE.evictAll();
        }
    }
}
