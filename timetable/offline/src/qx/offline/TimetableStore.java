package qx.offline;

import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

final class TimetableStore {
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final DateTimeFormatter SLASH_DATE =
            DateTimeFormatter.ofPattern("uuuu/M/d").withResolverStyle(ResolverStyle.STRICT);
    private final AtomicFile cache;

    TimetableStore(File directory) {
        cache = new AtomicFile(new File(directory, "timetable.json"));
    }

    List<JSONObject> read() throws IOException, JSONException {
        try (InputStream input = cache.openRead()) {
            return decode(input);
        } catch (FileNotFoundException missing) {
            if (cache.getBaseFile().exists()) throw missing;
            return new ArrayList<>();
        }
    }

    List<JSONObject> merge(InputStream input) throws IOException, JSONException {
        List<JSONObject> imported = decode(input);
        List<JSONObject> previous = read();
        Map<String, JSONObject> byWeek = new TreeMap<>();
        for (JSONObject week : previous) byWeek.put(key(week), week);
        for (JSONObject week : imported) byWeek.put(key(week), week);
        List<JSONObject> updated = new ArrayList<>(byWeek.values());
        String next = encode(updated);
        if (!next.equals(encode(previous))) write(next);
        return updated;
    }

    static String key(JSONObject week) {
        return week.optString("semester") + "\n" + week.optInt("week");
    }

    static List<JSONObject> decode(InputStream input) throws IOException, JSONException {
        ByteArrayOutputStream contents = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (contents.size() + count > MAX_BYTES) throw new IOException("课表文件过大");
            contents.write(buffer, 0, count);
        }
        JSONObject root = new JSONObject(contents.toString(StandardCharsets.UTF_8.name()));
        JSONArray entries = root.has("weeks") ? root.getJSONArray("weeks") : new JSONArray().put(root);
        if (entries.length() == 0) throw new JSONException("课表文件没有周次");
        Map<String, JSONObject> byWeek = new TreeMap<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject week = normalize(entries.getJSONObject(i));
            if (byWeek.put(key(week), week) != null) throw new JSONException("文件内周次重复");
        }
        return new ArrayList<>(byWeek.values());
    }

    private static JSONObject normalize(JSONObject source) throws JSONException {
        String semester = source.getString("semester").trim();
        if (semester.isEmpty() || semester.indexOf('\n') >= 0) throw new JSONException("学期无效");
        int week = integer(source.get("week"), 1, 60);
        int maxPeriods = integer(source.get("maxjc"), 1, 36);
        JSONObject sourceDays = source.getJSONObject("days");
        JSONObject days = new JSONObject();
        for (int day = 1; day <= 7; day++) {
            String dayKey = Integer.toString(day);
            JSONArray sourceCourses = sourceDays.getJSONArray(dayKey);
            List<JSONObject> courses = new ArrayList<>();
            for (int i = 0; i < sourceCourses.length(); i++) {
                JSONObject sourceCourse = sourceCourses.getJSONObject(i);
                JSONArray periods = sourceCourse.getJSONArray("periods");
                if (periods.length() == 0) throw new JSONException("课程缺节次");
                TreeSet<Integer> sortedPeriods = new TreeSet<>();
                for (int p = 0; p < periods.length(); p++) {
                    sortedPeriods.add(integer(periods.get(p), 1, maxPeriods));
                }
                String name = sourceCourse.getString("name").trim();
                if (name.isEmpty()) throw new JSONException("课程缺名称");
                courses.add(new JSONObject()
                        .put("name", name)
                        .put("periods", new JSONArray(sortedPeriods))
                        .put("room", field(sourceCourse, "room"))
                        .put("teacher", field(sourceCourse, "teacher"))
                        .put("note", field(sourceCourse, "note")));
            }
            courses.sort(Comparator.comparingInt((JSONObject course) -> course.optJSONArray("periods").optInt(0))
                    .thenComparing(course -> course.toString()));
            days.put(dayKey, new JSONArray(courses));
        }
        String start = date(source, "start_date");
        String end = date(source, "end_date");
        if (!start.isEmpty() && !end.isEmpty() && start.compareTo(end) > 0) {
            throw new JSONException("周起止日期无效");
        }
        return new JSONObject().put("semester", semester).put("week", week)
                .put("start_date", start).put("end_date", end).put("maxjc", maxPeriods).put("days", days);
    }

    private static String field(JSONObject source, String key) {
        return source.isNull(key) ? "" : source.optString(key).trim();
    }

    private static String date(JSONObject source, String key) throws JSONException {
        String text = field(source, key);
        if (text.isEmpty()) return "";
        try {
            return (text.indexOf('/') >= 0 ? LocalDate.parse(text, SLASH_DATE) : LocalDate.parse(text)).toString();
        } catch (DateTimeParseException invalid) {
            throw new JSONException("日期无效");
        }
    }

    private static int integer(Object value, int min, int max) throws JSONException {
        try {
            int parsed = Integer.parseInt(value.toString());
            if (min <= parsed && parsed <= max) return parsed;
        } catch (NumberFormatException invalid) {
            throw new JSONException("周次或节次无效");
        }
        throw new JSONException("周次或节次超出范围");
    }

    private static String encode(List<JSONObject> weeks) throws JSONException {
        return new JSONObject().put("weeks", new JSONArray(weeks)).toString();
    }

    private void write(String json) throws IOException {
        byte[] data = json.getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_BYTES) throw new IOException("课表缓存过大");
        FileOutputStream output = cache.startWrite();
        try {
            output.write(data);
            cache.finishWrite(output);
        } catch (IOException failed) {
            cache.failWrite(output);
            throw failed;
        }
    }
}
