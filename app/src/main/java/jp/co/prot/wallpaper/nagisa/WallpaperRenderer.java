package jp.co.prot.wallpaper.nagisa;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.BatteryManager;
import android.preference.PreferenceManager;
import android.util.Log;

import java.io.IOException;
import java.util.Calendar;
import java.util.Locale;

/** One Canvas renderer shared by the WallpaperService and the in-app home screen. */
final class WallpaperRenderer {
    private static final String TAG = "NagisaRenderer";
    private static final float WORLD_WIDTH = 480f;
    private static final float WORLD_HEIGHT = 800f;
    private static final Paint BITMAP_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

    private final Context context;
    private final LegacyWallpaperData data;

    WallpaperRenderer(Context context) {
        this.context = context.getApplicationContext();
        this.data = LegacyWallpaperData.load(this.context);
    }

    void draw(Canvas output, int width, int height, long timestamp, SharedPreferences preferences) {
        if (width <= 0 || height <= 0) return;
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(timestamp);

        int saveCount = output.save();
        try {
            output.drawColor(Color.BLACK);
            float scale = Math.max(width / WORLD_WIDTH, height / WORLD_HEIGHT);
            float offsetX = (width - WORLD_WIDTH * scale) * 0.5f;
            float offsetY = (height - WORLD_HEIGHT * scale) * 0.5f;
            output.translate(offsetX, offsetY);
            output.scale(scale, scale);

            String timeZone = data.timeZoneFor(now, preferences.getString("area_select_key", "area3"));
            drawBackground(output, data.backgroundFor(now, timeZone, preferences));
            drawCharacter(output, now, timeZone, preferences);
            drawClock(output, now, preferences, scale);
        } finally {
            output.restoreToCount(saveCount);
        }
    }

    static long nextFrameDelay(SharedPreferences preferences) {
        String clock = preferences.getString("clock_select_key", "analog1");
        boolean seconds = preferences.getBoolean("clock_second_key", false);
        if (seconds && ("analog1".equals(clock) || "analog2".equals(clock)
                || "digital1".equals(clock) || "digital2".equals(clock))) return 1000L;
        return 30_000L;
    }

    private void drawBackground(Canvas canvas, String filename) {
        Bitmap background = bitmap("image/" + filename);
        canvas.drawBitmap(background, null, new RectF(0f, 0f, WORLD_WIDTH, WORLD_HEIGHT), BITMAP_PAINT);
    }

    private void drawCharacter(Canvas canvas, Calendar now, String timeZone, SharedPreferences preferences) {
        if ("midnight_2".equals(timeZone) && !preferences.getBoolean("chara_check_key", true)) return;

        String name = data.characterFor(now, preferences);
        LegacyWallpaperData.CharacterData character = data.character(name);
        if (character == null) return;

        int battery = batteryPercent();
        String mood = battery >= 75 ? "full" : battery >= 45 ? "much" : battery >= 20 ? "little" : "low";
        String image = character.image(timeZone, mood);
        if (image == null) {
            Log.e(TAG, "No character image is declared for " + name + " at " + timeZone + "/" + mood);
            return;
        }
        Bitmap sprite = bitmap("image/" + image);
        canvas.drawBitmap(sprite, character.x, character.y, BITMAP_PAINT);
    }

    private int batteryPercent() {
        Intent status = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (status == null) return 100;
        int level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level < 0 || scale <= 0) return 100;
        return Math.max(0, Math.min(100, Math.round(level * 100f / scale)));
    }

    private void drawClock(Canvas canvas, Calendar now, SharedPreferences preferences, float screenScale) {
        String selected = preferences.getString("clock_select_key", "analog1");
        if ("nothing".equals(selected)) return;
        float oldOffsetX = preferences.getInt("offsetX", 0) / screenScale;
        float oldOffsetY = preferences.getInt("offsetY", 0) / screenScale;
        if ("analog1".equals(selected) || "analog2".equals(selected)) {
            drawAnalog(canvas, now, preferences, data.clock(selected), oldOffsetX, oldOffsetY);
        } else if ("digital1".equals(selected) || "digital2".equals(selected)) {
            drawDigital(canvas, now, preferences, data.clock(selected), oldOffsetX, oldOffsetY);
        }
    }

    private void drawAnalog(Canvas canvas, Calendar now, SharedPreferences preferences,
                            LegacyWallpaperData.ClockData spec, float oldOffsetX, float oldOffsetY) {
        String filename = spec.files.get("filename");
        if (filename == null) throw new IllegalStateException("Analog clock XML has no filename: " + spec.name);
        Bitmap atlas = bitmap("image/" + filename);
        LegacyWallpaperData.Point framePosition = point(spec, "frame_pos");
        float scale = clockScale(preferences);
        float moveX = preferences.getFloat("inapp_clock_x", 0f) + oldOffsetX;
        float moveY = preferences.getFloat("inapp_clock_y", 0f) + oldOffsetY;

        LegacyWallpaperData.Box frame = box(spec, "frame");
        float frameX = movedX(framePosition.x, framePosition.x, moveX, scale);
        float frameY = movedY(framePosition.y, framePosition.y, moveY, scale);
        drawSprite(canvas, atlas, frame, frameX, frameY, scale, BITMAP_PAINT);

        LegacyWallpaperData.Point center = point(spec, "needle_center_pos");
        float pivotX = movedX(center.x, framePosition.x, moveX, scale);
        float pivotY = movedY(center.y, framePosition.y, moveY, scale);
        drawHand(canvas, atlas, box(spec, "hour"), pivotX, pivotY,
                ((now.get(Calendar.HOUR) % 12) + now.get(Calendar.MINUTE) / 60f) * 30f, scale);
        drawHand(canvas, atlas, box(spec, "minute"), pivotX, pivotY,
                (now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60f) * 6f, scale);
        if (preferences.getBoolean("clock_second_key", false)) {
            drawHand(canvas, atlas, box(spec, "second"), pivotX, pivotY,
                    now.get(Calendar.SECOND) * 6f, scale);
        }
        LegacyWallpaperData.Box cap = box(spec, "center");
        LegacyWallpaperData.Point capPosition = point(spec, "center_pos");
        drawSprite(canvas, atlas, cap,
                movedX(capPosition.x, framePosition.x, moveX, scale),
                movedY(capPosition.y, framePosition.y, moveY, scale), scale, BITMAP_PAINT);

        drawAtlasDate(canvas, now, atlas, spec, framePosition, moveX, moveY, scale);
    }

    private void drawAtlasDate(Canvas canvas, Calendar now, Bitmap atlas, LegacyWallpaperData.ClockData spec,
                               LegacyWallpaperData.Point origin, float moveX, float moveY, float scale) {
        LegacyWallpaperData.Box digits = box(spec, "date_num");
        LegacyWallpaperData.Box weekdays = box(spec, "date_day");
        LegacyWallpaperData.Point digitPosition = point(spec, "date_num_pos");
        LegacyWallpaperData.Point dayPosition = point(spec, "date_day_pos");
        String day = String.format(Locale.US, "%02d", now.get(Calendar.DAY_OF_MONTH));
        for (int i = 0; i < day.length(); i++) {
            LegacyWallpaperData.Box source = new LegacyWallpaperData.Box(
                    digits.x + (day.charAt(i) - '0') * digits.width, digits.y, digits.width, digits.height);
            float x = movedX(digitPosition.x + i * digits.width, origin.x, moveX, scale);
            float y = movedY(digitPosition.y, origin.y, moveY, scale);
            drawSprite(canvas, atlas, source, x, y, scale, BITMAP_PAINT);
        }
        int weekday = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        LegacyWallpaperData.Box weekdaySource = new LegacyWallpaperData.Box(
                weekdays.x + weekday * weekdays.width, weekdays.y, weekdays.width, weekdays.height);
        drawSprite(canvas, atlas, weekdaySource,
                movedX(dayPosition.x, origin.x, moveX, scale),
                movedY(dayPosition.y, origin.y, moveY, scale), scale, BITMAP_PAINT);
    }

    private void drawHand(Canvas canvas, Bitmap atlas, LegacyWallpaperData.Box source,
                          float pivotX, float pivotY, float degrees, float scale) {
        int count = canvas.save();
        canvas.rotate(degrees, pivotX, pivotY);
        float w = source.width * scale;
        float h = source.height * scale;
        RectF destination = new RectF(pivotX - w * 0.5f, pivotY - h, pivotX + w * 0.5f, pivotY);
        canvas.drawBitmap(atlas, sourceRect(source), destination, BITMAP_PAINT);
        canvas.restoreToCount(count);
    }

    private void drawDigital(Canvas canvas, Calendar now, SharedPreferences preferences,
                             LegacyWallpaperData.ClockData spec, float oldOffsetX, float oldOffsetY) {
        String baseName = spec.files.get("basefile");
        String layerName = spec.files.get("layerfile");
        if (baseName == null || layerName == null) throw new IllegalStateException("Digital clock XML is incomplete: " + spec.name);
        Bitmap base = bitmap("image/" + baseName);
        Bitmap layer = bitmap("image/" + layerName);
        float scale = clockScale(preferences);
        float moveX = preferences.getFloat("inapp_clock_x", 0f) + oldOffsetX;
        float moveY = preferences.getFloat("inapp_clock_y", 0f) + oldOffsetY;
        Paint colorLayer = layerPaint(preferences.getString("color_select_key", "red"));

        boolean showSeconds = preferences.getBoolean("clock_second_key", false);
        if (showSeconds) {
            LegacyWallpaperData.Box digits = box(spec, "large_num");
            LegacyWallpaperData.Box colon = box(spec, "colon");
            LegacyWallpaperData.Point position = point(spec, "clock_pos");
            String time = String.format(Locale.US, "%02d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
            drawDigitalString(canvas, base, layer, digits, colon, time, position, moveX, moveY, scale, colorLayer);

            LegacyWallpaperData.Box small = box(spec, "small_num");
            LegacyWallpaperData.Point secondsPosition = point(spec, "clock_second_pos");
            drawDigitalString(canvas, base, layer, small, null,
                    String.format(Locale.US, "%02d", now.get(Calendar.SECOND)), secondsPosition,
                    moveX, moveY, scale, colorLayer);
        } else {
            LegacyWallpaperData.Box digits = box(spec, "high_large_num");
            LegacyWallpaperData.Box colon = box(spec, "colon_large");
            LegacyWallpaperData.Point position = point(spec, "high_large_clock_pos");
            String time = String.format(Locale.US, "%02d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
            drawDigitalString(canvas, base, layer, digits, colon, time, position, moveX, moveY, scale, colorLayer);
        }

        LegacyWallpaperData.Box dateDigits = box(spec, "date_num");
        LegacyWallpaperData.Point datePosition = point(spec, "date_num_pos");
        drawDigitalString(canvas, base, layer, dateDigits, null,
                String.format(Locale.US, "%02d", now.get(Calendar.DAY_OF_MONTH)), datePosition,
                moveX, moveY, scale, colorLayer);

        LegacyWallpaperData.Box weekdays = box(spec, "date_day");
        LegacyWallpaperData.Point weekdayPosition = point(spec, "date_day_pos");
        int weekday = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        drawLayered(canvas, base, layer,
                new LegacyWallpaperData.Box(weekdays.x + weekday * weekdays.width, weekdays.y,
                        weekdays.width, weekdays.height),
                movedX(weekdayPosition.x, 0, moveX, scale),
                movedY(weekdayPosition.y, 0, moveY, scale), scale, colorLayer);
    }

    private void drawDigitalString(Canvas canvas, Bitmap base, Bitmap layer,
                                   LegacyWallpaperData.Box digits, LegacyWallpaperData.Box colon,
                                   String value, LegacyWallpaperData.Point position,
                                   float moveX, float moveY, float scale, Paint layerPaint) {
        float x = movedX(position.x, 0, moveX, scale);
        float y = movedY(position.y, 0, moveY, scale);
        float cursor = x;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == ':' && colon != null) {
                drawLayered(canvas, base, layer, colon, cursor, y, scale, layerPaint);
                cursor += colon.width * scale;
            } else if (ch >= '0' && ch <= '9') {
                LegacyWallpaperData.Box source = new LegacyWallpaperData.Box(
                        digits.x + (ch - '0') * digits.width, digits.y, digits.width, digits.height);
                drawLayered(canvas, base, layer, source, cursor, y, scale, layerPaint);
                cursor += digits.width * scale;
            }
        }
    }

    private void drawLayered(Canvas canvas, Bitmap base, Bitmap layer, LegacyWallpaperData.Box source,
                             float x, float y, float scale, Paint layerPaint) {
        Rect src = sourceRect(source);
        RectF dst = new RectF(x, y, x + source.width * scale, y + source.height * scale);
        canvas.drawBitmap(base, src, dst, BITMAP_PAINT);
        if (source.x >= 0 && source.y >= 0
                && source.x + source.width <= layer.getWidth()
                && source.y + source.height <= layer.getHeight()) {
            canvas.drawBitmap(layer, src, dst, layerPaint);
        }
    }

    private Paint layerPaint(String color) {
        int tint;
        if ("blue".equals(color)) tint = Color.rgb(80, 175, 255);
        else if ("green".equals(color)) tint = Color.rgb(110, 230, 145);
        else tint = Color.rgb(255, 105, 130);
        Paint paint = new Paint(BITMAP_PAINT);
        paint.setColorFilter(new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_ATOP));
        return paint;
    }

    private void drawSprite(Canvas canvas, Bitmap atlas, LegacyWallpaperData.Box source,
                            float x, float y, float scale, Paint paint) {
        RectF dst = new RectF(x, y, x + source.width * scale, y + source.height * scale);
        canvas.drawBitmap(atlas, sourceRect(source), dst, paint);
    }

    private static Rect sourceRect(LegacyWallpaperData.Box box) {
        return new Rect(box.x, box.y, box.x + box.width, box.y + box.height);
    }

    private static LegacyWallpaperData.Box box(LegacyWallpaperData.ClockData data, String name) {
        LegacyWallpaperData.Box box = data.rects.get(name);
        if (box == null || box.width <= 0 || box.height <= 0) {
            throw new IllegalStateException("Clock XML " + data.name + " is missing rect " + name);
        }
        return box;
    }

    private static LegacyWallpaperData.Point point(LegacyWallpaperData.ClockData data, String name) {
        LegacyWallpaperData.Point point = data.points.get(name);
        if (point == null) throw new IllegalStateException("Clock XML " + data.name + " is missing point " + name);
        return point;
    }

    private static float movedX(float value, float origin, float move, float scale) {
        return origin + (value - origin) * scale + move;
    }

    private static float movedY(float value, float origin, float move, float scale) {
        return origin + (value - origin) * scale + move;
    }

    private static float clockScale(SharedPreferences preferences) {
        return Math.max(0.5f, Math.min(1.35f, preferences.getFloat("inapp_clock_scale", 1f)));
    }

    private Bitmap bitmap(String path) {
        try {
            return BitmapCache.get(context, path);
        } catch (IOException error) {
            throw new IllegalStateException("Original wallpaper bitmap could not be loaded: " + path, error);
        }
    }
}
