package jp.co.prot.wallpaper.nagisa;

import android.app.Application;
import android.content.ComponentCallbacks2;

public final class NagisaApplication extends Application {
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) BitmapCache.clear();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        BitmapCache.clear();
    }
}
