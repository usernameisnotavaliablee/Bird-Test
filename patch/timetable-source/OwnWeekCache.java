package com.kingosoft.activity_kb_common.timetable;

import android.content.Context;
import android.util.AtomicFile;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class OwnWeekCache {
    private static final int MAX_BYTES = 1024 * 1024;

    private OwnWeekCache() {}

    public static final class Request {
        private final String account;
        private final String semester;
        private final int week;

        private Request(String account, String semester, int week) {
            this.account = account;
            this.semester = semester;
            this.week = week;
        }

        public boolean matches(String school, String user, String role, String semester, int week) {
            return this.week == week && this.semester.equals(semester)
                    && this.account.equals(accountKey(school, user, role));
        }
    }

    public static Request request(String school, String user, String role, String semester, int week) {
        String account = accountKey(school, user, role);
        if (account == null || missing(semester) || week < 0 || week > 60) return null;
        return new Request(account, semester, week);
    }

    public static synchronized String read(Context context, Request request, Date today) {
        if (request == null) return null;
        try {
            File directory = directory(context, request);
            String response = readFile(new File(directory, fileName(request.week)));
            return valid(response, request.week, today) > 0 ? response : null;
        } catch (IOException | JSONException | SecurityException invalid) {
            return null;
        }
    }

    public static synchronized void remember(Context context, Request request, String response, Date today) {
        if (request == null || response == null || response.length() > MAX_BYTES) return;
        try {
            int week = valid(response, request.week, today);
            if (week < 1) return;
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_BYTES) return;
            File directory = directory(context, request);
            if (!directory.isDirectory() && !directory.mkdirs()) return;
            writeFile(new File(directory, fileName(week)), bytes);
            if (request.week == 0) writeFile(new File(directory, fileName(0)), bytes);
        } catch (IOException | JSONException | SecurityException ignored) {
            // A cache failure must not discard the response being rendered.
        }
    }

    private static int valid(String response, int requestedWeek, Date today) throws JSONException {
        JSONObject object = new JSONObject(response);
        int week = integer(object, "zc");
        if (week < 1 || week > 60 || (requestedWeek != 0 && week != requestedWeek)) return -1;
        if (missing(object.optString("xn")) || missing(object.optString("xq"))
                || integer(object, "maxjc") < 1) return -1;
        boolean hasDays = false;
        for (int day = 1; day <= 7; day++) {
            String key = "week" + day;
            if (!object.has(key)) continue;
            if (object.optJSONArray(key) == null) return -1;
            hasDays = true;
        }
        if (!hasDays) return -1;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        format.setLenient(false);
        Date start = date(format, object.optString("qssj"));
        Date end = date(format, object.optString("jssj"));
        if (start == null || end == null || end.before(start)) return -1;
        if (requestedWeek == 0) {
            Date localDay = date(format, format.format(today));
            if (localDay == null || localDay.before(start) || localDay.after(end)) return -1;
        }
        return week;
    }

    private static Date date(SimpleDateFormat format, String input) {
        String value = input.trim().replace('/', '-');
        ParsePosition position = new ParsePosition(0);
        Date date = format.parse(value, position);
        return position.getIndex() == value.length() ? date : null;
    }

    private static int integer(JSONObject object, String key) {
        try {
            return Integer.parseInt(object.optString(key).trim());
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }

    private static File directory(Context context, Request request) {
        return new File(new File(context.getNoBackupFilesDir(), "own-week-schedule-v1"),
                request.account + "-" + sha256(request.semester));
    }

    private static String fileName(int week) {
        return week == 0 ? "current.json" : "week-" + week + ".json";
    }

    private static String readFile(File path) throws IOException {
        try (InputStream input = new AtomicFile(path).openRead();
                ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (bytes.size() + count > MAX_BYTES) throw new IOException("Oversize week schedule");
                bytes.write(buffer, 0, count);
            }
            return bytes.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static void writeFile(File path, byte[] bytes) throws IOException {
        AtomicFile file = new AtomicFile(path);
        FileOutputStream output = file.startWrite();
        try {
            output.write(bytes);
            file.finishWrite(output);
        } catch (IOException failed) {
            file.failWrite(output);
            throw failed;
        }
    }

    private static String accountKey(String school, String user, String role) {
        if (missing(school) || missing(user) || missing(role)) return null;
        return sha256(school.length() + ":" + school + user.length() + ":" + user + role);
    }

    private static boolean missing(String value) {
        return value == null || value.trim().isEmpty() || "null".equalsIgnoreCase(value.trim());
    }

    private static String sha256(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte item : bytes) {
                hex.append(Character.forDigit((item >>> 4) & 15, 16));
                hex.append(Character.forDigit(item & 15, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
