package jp.co.prot.wallpaper.nagisa;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.InputStream;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/** Parsed view of the original XML-driven asset tables. Instances are private to a renderer. */
final class LegacyWallpaperData {
    private static final String[] AREA_FILES = {
            "Sapporo", "Sendai", "Tokyo", "Osaka", "Fukuoka", "Naha"
    };
    private static final String[] MONTHS = {
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };

    final Map<String, CharacterData> characters;
    final Map<String, BackImageData> backImages;
    final Map<String, Map<String, Map<String, TimeRange>>> areaTimes;
    final Map<String, String> guestsByDate;
    final String mainCharacter;
    final String rareCharacter;
    final Map<String, ClockData> clocks;

    private LegacyWallpaperData(Context context) throws IOException, XmlPullParserException {
        characters = new HashMap<>();
        for (String name : new String[]{"nagisa", "fuko", "akio", "sanae"}) {
            characters.put(name, readCharacter(context, name));
        }
        backImages = Collections.unmodifiableMap(readBackImages(context));
        areaTimes = Collections.unmodifiableMap(readAllAreaTimes(context));
        TableData table = readCharacterTable(context);
        guestsByDate = Collections.unmodifiableMap(table.guestsByDate);
        mainCharacter = table.mainCharacter;
        rareCharacter = table.rareCharacter;

        Map<String, ClockData> loadedClocks = new HashMap<>();
        for (String name : new String[]{"analog1", "analog2", "digital1", "digital2"}) {
            loadedClocks.put(name, readClock(context, name));
        }
        clocks = Collections.unmodifiableMap(loadedClocks);
    }

    static LegacyWallpaperData load(Context context) {
        try {
            return new LegacyWallpaperData(context.getApplicationContext());
        } catch (IOException | XmlPullParserException error) {
            throw new IllegalStateException("Could not parse the original wallpaper XML assets", error);
        }
    }

    String timeZoneFor(Calendar now, String areaPreference) {
        int areaIndex = parseAreaIndex(areaPreference);
        String areaName = AREA_FILES[areaIndex];
        Map<String, Map<String, TimeRange>> months = areaTimes.get(areaName);
        Map<String, TimeRange> zones = months == null ? null : months.get(MONTHS[now.get(Calendar.MONTH)]);
        if (zones == null) return fallbackZone(now);

        int current = now.get(Calendar.HOUR_OF_DAY) * 100 + now.get(Calendar.MINUTE);
        for (Map.Entry<String, TimeRange> item : zones.entrySet()) {
            if (item.getValue().contains(current)) return item.getKey();
        }
        return fallbackZone(now);
    }

    String characterFor(Calendar now, SharedPreferences preferences) {
        String selected = preferences.getString("render_character_key", "auto");
        if (!"auto".equals(selected) && characters.containsKey(selected)) return selected;

        String scheduledGuest = guestsByDate.get(dateKey(now));
        if (scheduledGuest != null) return scheduledGuest;

        if (isRareWindow(now)) return rareCharacter;
        return mainCharacter;
    }

    String backgroundFor(Calendar now, String timeZone, SharedPreferences preferences) {
        String selected = preferences.getString("render_background_key", "auto");
        if (!"auto".equals(selected) && selected.matches("bg00[1-7]\\.png")) return selected;

        BackImageData data = backImages.get(timeZone);
        if (data == null) data = backImages.get("noon");
        if (data == null) return "bg001.png";
        if ("midnight_2".equals(timeZone) && data.indoor != null
                && preferences.getBoolean("render_indoor_background_key", false)) return data.indoor;
        if (data.summer != null && now.get(Calendar.MONTH) >= Calendar.MAY
                && now.get(Calendar.MONTH) <= Calendar.SEPTEMBER) return data.summer;
        return data.defaultImage;
    }

    CharacterData character(String name) {
        CharacterData found = characters.get(name);
        if (found != null) return found;
        return characters.get(mainCharacter);
    }

    ClockData clock(String name) {
        return clocks.get(name);
    }

    private static boolean isRareWindow(Calendar now) {
        int minuteOfDay = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        long seed = now.get(Calendar.YEAR) * 372L + now.get(Calendar.DAY_OF_YEAR) * 31L;
        long raw = (seed * 1103515245L + 12345L) % (1440L - 5);
        int start = (int) (raw < 0 ? raw + 1435L : raw);
        return minuteOfDay >= start && minuteOfDay < start + 5;
    }

    private static String dateKey(Calendar calendar) {
        return calendar.get(Calendar.MONTH) + ":" + calendar.get(Calendar.DAY_OF_MONTH);
    }

    private static int parseAreaIndex(String value) {
        if (value != null && value.startsWith("area")) {
            try {
                return Math.min(AREA_FILES.length - 1, Math.max(0,
                        Integer.parseInt(value.substring(4)) - 1));
            } catch (NumberFormatException ignored) {
                // An unknown legacy preference falls back to Tokyo below.
            }
        }
        return 2;
    }

    private static String fallbackZone(Calendar now) {
        int h = now.get(Calendar.HOUR_OF_DAY);
        if (h >= 6 && h < 8) return "earlymorning";
        if (h >= 8 && h < 11) return "morning";
        if (h >= 11 && h < 16) return "noon";
        if (h >= 16 && h < 18) return "evening";
        if (h >= 18 && h < 20) return "night";
        if (h >= 20 && h < 22) return "midnight";
        return "midnight_2";
    }

    private static CharacterData readCharacter(Context context, String name)
            throws IOException, XmlPullParserException {
        CharacterData data = new CharacterData();
        XmlPullParser parser = parser(context, "data/" + name + ".xml");
        int event;
        while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
            if (event != XmlPullParser.START_TAG) continue;
            String tag = parser.getName();
            if ("drawpoint".equals(tag)) {
                Map<String, String> values = readSimpleChildren(parser);
                data.x = parseInt(values.get("x"), 0);
                data.y = parseInt(values.get("y"), 0);
            } else if ("imagefolder".equals(tag)) {
                data.folder = parser.nextText().trim();
            } else if ("timezone".equals(tag)) {
                String zone = parser.getAttributeValue(null, "name");
                Map<String, String> values = readSimpleChildren(parser);
                if (zone != null) data.imagesByZone.put(zone, values);
            }
        }
        return data;
    }

    private static Map<String, BackImageData> readBackImages(Context context)
            throws IOException, XmlPullParserException {
        Map<String, BackImageData> result = new HashMap<>();
        XmlPullParser parser = parser(context, "data/backimages.xml");
        int event;
        while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
            if (event != XmlPullParser.START_TAG || !"backimage".equals(parser.getName())) continue;
            String zone = parser.getAttributeValue(null, "timezone");
            Map<String, String> values = readSimpleChildren(parser);
            if (zone != null) {
                result.put(zone, new BackImageData(values.get("default"), values.get("summer"), values.get("indoor")));
            }
        }
        return result;
    }

    private static Map<String, Map<String, Map<String, TimeRange>>> readAllAreaTimes(Context context)
            throws IOException, XmlPullParserException {
        Map<String, Map<String, Map<String, TimeRange>>> result = new HashMap<>();
        for (String area : AREA_FILES) {
            Map<String, Map<String, TimeRange>> monthMap = new HashMap<>();
            XmlPullParser parser = parser(context, "data/timezoneTbl_" + area + ".xml");
            String currentMonth = null;
            int event;
            while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
                if (event != XmlPullParser.START_TAG) continue;
                String tag = parser.getName();
                if (isMonth(tag)) {
                    currentMonth = tag;
                    monthMap.put(currentMonth, new HashMap<String, TimeRange>());
                } else if ("timezone".equals(tag) && currentMonth != null) {
                    String zone = parser.getAttributeValue(null, "name");
                    Map<String, String> values = readSimpleChildren(parser);
                    if (zone != null) {
                        monthMap.get(currentMonth).put(zone,
                                new TimeRange(parseInt(values.get("start"), 0), parseInt(values.get("end"), 2400)));
                    }
                }
            }
            result.put(area, monthMap);
        }
        return result;
    }

    private static TableData readCharacterTable(Context context)
            throws IOException, XmlPullParserException {
        TableData result = new TableData();
        XmlPullParser parser = parser(context, "data/character_table.xml");
        String currentMonth = null;
        int event;
        while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
            if (event != XmlPullParser.START_TAG) continue;
            String tag = parser.getName();
            if ("main".equals(tag)) {
                result.mainCharacter = stripXml(parser.nextText().trim());
            } else if ("rare".equals(tag)) {
                result.rareCharacter = stripXml(parser.nextText().trim());
            } else if ("guest".equals(tag)) {
                String guestName = parser.getAttributeValue(null, "name");
                String characterName = stripXml(parser.nextText().trim());
                if (guestName != null) result.guestNames.put(guestName, characterName);
            } else if (isMonth(tag)) {
                currentMonth = tag;
            } else if ("day".equals(tag) && currentMonth != null) {
                String day = parser.getAttributeValue(null, "num");
                String guest = parser.nextText().trim();
                String character = result.guestNames.get(guest);
                if (day != null && character != null) {
                    result.guestsByDate.put(monthIndex(currentMonth) + ":" + day, character);
                }
            }
        }
        if (result.mainCharacter == null) result.mainCharacter = "nagisa";
        if (result.rareCharacter == null) result.rareCharacter = "fuko";
        return result;
    }

    private static ClockData readClock(Context context, String name)
            throws IOException, XmlPullParserException {
        ClockData data = new ClockData(name);
        XmlPullParser parser = parser(context, "data/" + name + ".xml");
        int event;
        while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
            if (event != XmlPullParser.START_TAG) continue;
            String tag = parser.getName();
            if ("rect".equals(tag)) {
                String key = parser.getAttributeValue(null, "name");
                Map<String, String> values = readSimpleChildren(parser);
                if (key != null) data.rects.put(key, new Box(
                        parseInt(values.get("left"), 0), parseInt(values.get("top"), 0),
                        parseInt(values.get("width"), 0), parseInt(values.get("height"), 0)));
            } else if ("point".equals(tag)) {
                String key = parser.getAttributeValue(null, "name");
                Map<String, String> values = readSimpleChildren(parser);
                if (key != null) data.points.put(key, new Point(
                        parseInt(values.get("x"), 0), parseInt(values.get("y"), 0)));
            } else if ("filename".equals(tag) || "basefile".equals(tag) || "layerfile".equals(tag)) {
                data.files.put(tag, parser.nextText().trim());
            }
        }
        return data;
    }

    private static Map<String, String> readSimpleChildren(XmlPullParser parser)
            throws IOException, XmlPullParserException {
        Map<String, String> values = new HashMap<>();
        int parentDepth = parser.getDepth();
        int event;
        while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.END_TAG && parser.getDepth() == parentDepth) break;
            if (event == XmlPullParser.START_TAG) {
                String name = parser.getName();
                values.put(name, parser.nextText().trim());
            }
        }
        return values;
    }

    private static XmlPullParser parser(Context context, String path)
            throws IOException, XmlPullParserException {
        byte[] bytes;
        try (InputStream input = context.getAssets().open(path);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            bytes = output.toByteArray();
        }
        XmlPullParser parser = Xml.newPullParser();
        parser.setInput(new ByteArrayInputStream(bytes), "UTF-8");
        return parser;
    }

    private static boolean isMonth(String value) {
        for (String month : MONTHS) if (month.equals(value)) return true;
        return false;
    }

    private static int monthIndex(String month) {
        for (int i = 0; i < MONTHS.length; i++) if (MONTHS[i].equals(month)) return i;
        return 0;
    }

    private static String stripXml(String value) {
        return value.endsWith(".xml") ? value.substring(0, value.length() - 4) : value;
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    static final class CharacterData {
        int x;
        int y;
        String folder;
        final Map<String, Map<String, String>> imagesByZone = new HashMap<>();

        String image(String zone, String mood) {
            Map<String, String> values = imagesByZone.get(zone);
            if (values == null) values = imagesByZone.get("earlymorning");
            if (values == null) values = imagesByZone.get("noon");
            if (values == null) return null;
            String file = values.get(mood);
            if (file == null) file = values.get("full");
            return file == null || folder == null ? null : folder + "/" + file;
        }
    }

    static final class BackImageData {
        final String defaultImage;
        final String summer;
        final String indoor;
        BackImageData(String defaultImage, String summer, String indoor) {
            this.defaultImage = defaultImage;
            this.summer = summer;
            this.indoor = indoor;
        }
    }

    static final class ClockData {
        final String name;
        final Map<String, Box> rects = new HashMap<>();
        final Map<String, Point> points = new HashMap<>();
        final Map<String, String> files = new HashMap<>();
        ClockData(String name) { this.name = name; }
    }

    static final class Box {
        final int x, y, width, height;
        Box(int x, int y, int width, int height) {
            this.x = x; this.y = y; this.width = width; this.height = height;
        }
    }

    static final class Point {
        final int x, y;
        Point(int x, int y) { this.x = x; this.y = y; }
    }

    private static final class TimeRange {
        final int start;
        final int end;
        TimeRange(int start, int end) { this.start = start; this.end = end; }
        boolean contains(int hhmm) {
            if (start <= end) return hhmm >= start && hhmm < end;
            return hhmm >= start || hhmm < end;
        }
    }

    private static final class TableData {
        String mainCharacter;
        String rareCharacter;
        final Map<String, String> guestNames = new HashMap<>();
        final Map<String, String> guestsByDate = new HashMap<>();
    }

}
