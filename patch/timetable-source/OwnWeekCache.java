package com.kingosoft.activity_kb_common.timetable;

import android.content.Context;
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
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class OwnWeekCache {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final String INITIAL_GENERATION = "initial";

    private OwnWeekCache() {}

    public static final class Request {
        private final String account;
        private final String semester;
        private final int week;
        private final String day;
        private final String generation;

        private Request(String account, String semester, int week, String day, String generation) {
            this.account = account;
            this.semester = semester;
            this.week = week;
            this.day = day;
            this.generation = generation;
        }

        public boolean matches(String school, String user, String role, String semester, int week) {
            return this.week == week && matchesScope(school, user, role, semester);
        }

        public boolean matchesScope(String school, String user, String role, String semester) {
            return this.semester.equals(semesterKey(semester)) && this.account.equals(accountKey(school, user, role));
        }

        public boolean matchesToday(String school, String user, String role, String semester, Date now) {
            return this.day != null && this.day.equals(dayKey(now)) && matches(school, user, role, semester, 0);
        }

        Request forWeek(int week) {
            return this.semester.isEmpty() || week < 1 || week > 60
                    ? null : new Request(this.account, this.semester, week, null, this.generation);
        }

        boolean sameSemester(Request other) {
            return this.account.equals(other.account) && this.semester.equals(other.semester)
                    && this.generation.equals(other.generation);
        }
    }

    public static Request request(Context context, String school, String user, String role, String semester, int week) {
        String account = accountKey(school, user, role);
        if (account == null || missing(semester) || week < 0 || week > 60) return null;
        return newRequest(context, account, semesterKey(semester), week, null);
    }

    public static Request today(Context context, String school, String user, String role, String semester, Date now) {
        String account = accountKey(school, user, role);
        return account == null ? null : newRequest(context, account, semesterKey(semester), 0, dayKey(now));
    }

    public static Request semesterList(Context context, String school, String user, String role) {
        String account = accountKey(school, user, role);
        return account == null ? null : newRequest(context, account, "", 0, null);
    }

    public static JSONArray readSemesters(Context context, Request request) {
        if (!isSemesterList(request)) return null;
        return withLock(context, generation -> {
            if (!request.generation.equals(generation)) return null;
            return normalizedSemesters(new JSONArray(readFile(semestersFile(context, request))));
        }, null);
    }

    public static void rememberSemesters(Context context, Request request, JSONArray records) {
        if (!isSemesterList(request) || records == null) return;
        withLock(context, generation -> {
            if (!request.generation.equals(generation)) return null;
            JSONArray checked = normalizedSemesters(records);
            if (checked != null) {
                writeFile(semestersFile(context, request), checked.toString().getBytes(StandardCharsets.UTF_8));
            }
            return null;
        }, null);
    }

    private static boolean isSemesterList(Request request) {
        return request != null && request.semester.isEmpty() && request.week == 0 && request.day == null;
    }

    private static JSONArray normalizedSemesters(JSONArray records) throws JSONException {
        if (records.length() == 0) return null;
        JSONArray normalized = new JSONArray();
        Set<String> ids = new HashSet<>();
        int current = 0;
        for (int index = 0; index < records.length(); index++) {
            JSONObject row = records.getJSONObject(index);
            String id = semesterText(row.opt("dm"));
            String label = semesterText(row.opt("mc"));
            if (missing(id) || missing(label) || !ids.add(id)) return null;
            boolean active = "1".equals(row.optString("dqxq").trim());
            if (active) current++;
            normalized.put(new JSONObject().put("dm", id).put("mc", label).put("dqxq", active ? "1" : "0"));
        }
        return current == 1 ? normalized : null;
    }

    private static String semesterText(Object value) {
        return value instanceof String || value instanceof Number ? value.toString().trim() : "";
    }

    private static Request newRequest(Context context, String account, String semester, int week, String day) {
        return withLock(context, generation -> new Request(account, semester, week, day, generation), null);
    }

    public static boolean isCurrent(Context context, Request request) {
        return request != null && withLock(context, request.generation::equals, false);
    }

    public static String read(Context context, Request request, Date today) {
        if (request == null) return null;
        return withLock(context, generation -> {
            if (!request.generation.equals(generation)) return null;
            return request.day == null ? readWeek(context, request, today) : readToday(context, request, today);
        }, null);
    }

    private static String readWeek(Context context, Request request, Date today) {
        try {
            File directory = directory(context, request);
            String response = readFile(new File(directory, fileName(request.week)));
            return valid(response, request.week, today) > 0 ? response : null;
        } catch (IOException | JSONException | SecurityException invalid) {
            return null;
        }
    }

    public static void remember(Context context, Request request, String response, Date today) {
        rememberChanged(context, request, null, response, today);
    }

    public static boolean rememberChanged(Context context, Request request, String displayed, String response, Date today) {
        return store(context, request, displayed, response, today, false);
    }

    static boolean rememberWeekIfAbsent(Context context, Request request, String response, Date today) {
        if (request == null || request.day != null || request.week == 0) return false;
        return store(context, request, null, response, today, true);
    }

    private static boolean store(Context context, Request request, String displayed, String response, Date today, boolean onlyMissing) {
        if (request == null || response == null || response.length() > MAX_BYTES) return false;
        return withLock(context, generation -> {
            if (!request.generation.equals(generation)) return false;
            if (onlyMissing && readWeek(context, request, today) != null) return false;
            int week = changedWeek(request, displayed, response, today);
            if (week < 1) return false;
            if (request.day != null) {
                JSONObject entry = new JSONObject()
                        .put("date", request.day)
                        .put("semester", request.semester)
                        .put("schedule", response);
                writeFile(todayFile(context, request), entry.toString().getBytes(StandardCharsets.UTF_8));
                return true;
            }
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            File directory = directory(context, request);
            writeFile(new File(directory, fileName(week)), bytes);
            if (request.week == 0) {
                writeFile(new File(directory, fileName(0)), bytes);
                writeFile(currentSemesterFile(context, request), request.semester.getBytes(StandardCharsets.UTF_8));
            }
            return true;
        }, false);
    }

    static int semesterWeeks(Request request, String response, Date today) {
        if (request == null || response == null || response.length() > MAX_BYTES) return 0;
        try {
            int week = changedWeek(request, null, response, today);
            int max = integer(new JSONObject(response), "maxzc");
            return week > 0 && max >= week && max <= 60 ? max : 0;
        } catch (JSONException invalid) {
            return 0;
        }
    }

    public static boolean hasChanged(Request request, String displayed, String response, Date today) {
        if (request == null || response == null || response.length() > MAX_BYTES) return false;
        try {
            return changedWeek(request, displayed, response, today) > 0;
        } catch (JSONException invalid) {
            return false;
        }
    }

    private static int changedWeek(Request request, String displayed, String response, Date today) throws JSONException {
        if (request.day != null && !request.day.equals(dayKey(today))) return -1;
        int week = valid(response, request.week, today);
        return week < 1 || sameContent(displayed, response) ? -1 : week;
    }

    public static boolean sameContent(String first, String second) {
        if (first == null || second == null) return false;
        if (first.equals(second)) return true;
        try {
            JSONObject left = new JSONObject(first);
            JSONObject right = new JSONObject(second);
            left.remove("updatetime");
            right.remove("updatetime");
            return equivalent(left, right);
        } catch (JSONException invalid) {
            return false;
        }
    }

    private static boolean equivalent(Object left, Object right) throws JSONException {
        if (left instanceof JSONObject && right instanceof JSONObject) {
            JSONObject first = (JSONObject) left;
            JSONObject second = (JSONObject) right;
            if (first.length() != second.length()) return false;
            for (Iterator<String> keys = first.keys(); keys.hasNext();) {
                String key = keys.next();
                if (!second.has(key) || !equivalent(first.get(key), second.get(key))) return false;
            }
            return true;
        }
        if (left instanceof JSONArray && right instanceof JSONArray) {
            JSONArray first = (JSONArray) left;
            JSONArray second = (JSONArray) right;
            if (first.length() != second.length()) return false;
            for (int index = 0; index < first.length(); index++) {
                if (!equivalent(first.get(index), second.get(index))) return false;
            }
            return true;
        }
        return left.equals(right);
    }

    private static String readToday(Context context, Request request, Date now) {
        if (!request.day.equals(dayKey(now))) return null;
        try {
            JSONObject entry = new JSONObject(readFile(todayFile(context, request)));
            String semester = entry.optString("semester");
            if (request.day.equals(entry.optString("date"))
                    && (request.semester.isEmpty() || request.semester.equals(semester))) {
                String schedule = entry.getString("schedule");
                if (valid(schedule, 0, now) > 0) return schedule;
            }
        } catch (IOException | JSONException | SecurityException ignored) {
            // A missing daily record can fall back to an already cached full week.
        }
        try {
            String semester = request.semester.isEmpty()
                    ? readFile(currentSemesterFile(context, request)) : request.semester;
            if (missing(semester)) return null;
            return readWeek(context, new Request(request.account, semester, 0, null, request.generation), now);
        } catch (IOException | SecurityException invalid) {
            return null;
        }
    }

    public static void clearOnLogout(Context context) {
        File retired = withLock(context, generation -> {
            String next = UUID.randomUUID().toString();
            File marker = generationFile(context);
            writeFile(marker, next.getBytes(StandardCharsets.UTF_8));
            if (!next.equals(readFile(marker))) throw new IOException("Cannot retire timetable cache");
            return root(context, generation);
        }, null);
        if (retired != null) {
            try {
                deleteTree(retired);
            } catch (SecurityException ignored) {
                // The new generation cannot see the retired cache directory.
            }
        }
    }

    private interface LockedOperation<T> {
        T run(String generation) throws IOException, JSONException;
    }

    private static synchronized <T> T withLock(Context context, LockedOperation<T> operation, T fallback) {
        try (RandomAccessFile file = new RandomAccessFile(
                new File(context.getNoBackupFilesDir(), "own-week-schedule.lock"), "rw");
                FileLock lock = file.getChannel().lock()) {
            return operation.run(currentGeneration(context));
        } catch (IOException | JSONException | SecurityException ignored) {
            return fallback;
        }
    }

    private static File generationFile(Context context) {
        return new File(context.getNoBackupFilesDir(), "own-week-schedule-generation");
    }

    private static String currentGeneration(Context context) throws IOException {
        File marker = generationFile(context);
        try {
            String value = readFile(marker);
            if (!UUID.fromString(value).toString().equals(value)) throw new IOException("Invalid timetable generation");
            return value;
        } catch (FileNotFoundException missing) {
            if (marker.exists()) throw missing;
            return INITIAL_GENERATION;
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid timetable generation", invalid);
        }
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        file.delete();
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

    private static String dayKey(Date date) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(date);
    }

    private static String semesterKey(String semester) {
        return missing(semester) ? "" : semester.trim();
    }

    private static int integer(JSONObject object, String key) {
        try {
            return Integer.parseInt(object.optString(key).trim());
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }

    private static File directory(Context context, Request request) {
        return new File(root(context, request.generation),
                request.account + "-" + sha256(request.semester));
    }

    private static File root(Context context, String generation) {
        String name = generation.equals(INITIAL_GENERATION) ? "own-week-schedule-v1" : "own-week-schedule-v1-" + generation;
        return new File(context.getNoBackupFilesDir(), name);
    }

    private static File todayFile(Context context, Request request) {
        return new File(root(context, request.generation), request.account + "-home.json");
    }

    private static File currentSemesterFile(Context context, Request request) {
        return new File(root(context, request.generation), request.account + "-current-term");
    }

    private static File semestersFile(Context context, Request request) {
        return new File(root(context, request.generation), request.account + "-semesters.json");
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
        if (bytes.length > MAX_BYTES) throw new IOException("Oversize timetable cache");
        File parent = path.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            throw new IOException("Cannot create timetable cache directory");
        }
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
