package qx;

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
import java.util.TreeSet;
import java.util.UUID;

/**
 * 本人课表私有持久化存储（对齐 OwnWeekCache 语义并修复跨周/假期回退漏洞）：
 *   - 存储根路径：Context.getNoBackupFilesDir() + FileLock + AtomicFile + 跨进程 generation 标记
 *   - 账号隔离：xxdm + userid + role 的长度前缀 SHA-256
 *   - 学期/周次隔离：current.json / week-N.json / home.json / semesters.json / current-term
 *   - 关键修复：requestedWeek == 0（本周/今日）在 today 超出 [qssj, jssj] 时不再返回 null，
 *     而是依次优先匹配包含 today 的 week-*.json -> current.json -> 最新已缓存 week-*.json -> home.json 兜底。
 */
public final class OwnTimetableStore {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final String INITIAL_GENERATION = "initial";

    private OwnTimetableStore() {
    }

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

        public String getSemester() {
            return semester;
        }

        public int getWeek() {
            return week;
        }

        public boolean matches(String school, String user, String role, String semester, int week) {
            return this.week == week && matchesScope(school, user, role, semester);
        }

        public boolean matchesScope(String school, String user, String role, String semester) {
            return this.semester.equals(semesterKey(semester))
                    && this.account.equals(accountKey(school, user, role));
        }

        public boolean matchesToday(String school, String user, String role, String semester, Date now) {
            return this.day != null && this.day.equals(dayKey(now)) && matches(school, user, role, semester, 0);
        }

        public Request forWeek(int week) {
            return this.semester.isEmpty() || week < 1 || week > 60
                    ? null : new Request(this.account, this.semester, week, null, this.generation);
        }

        public boolean sameSemester(Request other) {
            return other != null && this.account.equals(other.account)
                    && this.semester.equals(other.semester)
                    && this.generation.equals(other.generation);
        }
    }

    private interface LockedOperation<T> {
        T run(String generation) throws IOException, JSONException;
    }

    private static final class ResolvedPayload {
        final String json;
        final long updatedAtMs;

        ResolvedPayload(String json, long updatedAtMs) {
            this.json = json;
            this.updatedAtMs = updatedAtMs;
        }
    }

    public static Request request(Context context, String school, String user, String role, String semester, int week) {
        if (context == null) return null;
        String account = accountKey(school, user, role);
        if (account == null || missing(semester) || week < 0 || week > 60) return null;
        return newRequest(context, account, semesterKey(semester), week, null);
    }

    public static Request today(Context context, String school, String user, String role, String semester, Date now) {
        if (context == null || now == null) return null;
        String account = accountKey(school, user, role);
        return account == null ? null : newRequest(context, account, semesterKey(semester), 0, dayKey(now));
    }

    public static Request semesterList(Context context, String school, String user, String role) {
        if (context == null) return null;
        String account = accountKey(school, user, role);
        return account == null ? null : newRequest(context, account, "", 0, null);
    }

    public static boolean isCurrent(Context context, Request request) {
        return context != null && request != null
                && withLock(context, new LockedOperation<Boolean>() {
                    @Override
                    public Boolean run(String generation) {
                        return request.generation.equals(generation);
                    }
                }, Boolean.FALSE);
    }

    public static JSONArray readSemesters(final Context context, final Request request) {
        if (context == null || !isSemesterList(request)) return null;
        return withLock(context, new LockedOperation<JSONArray>() {
            @Override
            public JSONArray run(String generation) throws IOException, JSONException {
                if (!request.generation.equals(generation)) return null;
                return normalizedSemesters(new JSONArray(readFile(semestersFile(context, request))));
            }
        }, null);
    }

    public static void rememberSemesters(final Context context, final Request request, final JSONArray records) {
        if (context == null || !isSemesterList(request) || records == null) return;
        withLock(context, new LockedOperation<Void>() {
            @Override
            public Void run(String generation) throws IOException, JSONException {
                if (!request.generation.equals(generation)) return null;
                JSONArray checked = normalizedSemesters(records);
                if (checked != null) {
                    writeFile(semestersFile(context, request), checked.toString().getBytes(StandardCharsets.UTF_8));
                    String active = findActiveSemester(checked);
                    if (!missing(active)) {
                        writeFile(currentSemesterFile(context, request.generation, request.account),
                                active.getBytes(StandardCharsets.UTF_8));
                    }
                }
                return null;
            }
        }, null);
    }

    /** 读取账号可用学期列表；若尚未缓存 semesters.json，则从 current-term / home.json 合成兜底列表。 */
    public static JSONArray listAvailableSemesters(final Context context, final String school,
                                                   final String user, final String role) {
        final String account = accountKey(school, user, role);
        if (context == null || account == null) return null;
        return withLock(context, new LockedOperation<JSONArray>() {
            @Override
            public JSONArray run(String generation) {
                try {
                    JSONArray stored = normalizedSemesters(
                            new JSONArray(readFile(semestersFile(context, generation, account))));
                    if (stored != null && stored.length() > 0) return stored;
                } catch (Exception ignored) {
                }
                String active = resolveFallbackSemesterLocked(context, generation, account);
                if (missing(active)) return null;
                JSONArray synthetic = new JSONArray();
                try {
                    synthetic.put(new JSONObject().put("dm", active).put("mc", active).put("dqxq", "1"));
                    return synthetic;
                } catch (JSONException ignored) {
                    return null;
                }
            }
        }, null);
    }

    public static String resolveCurrentSemester(final Context context, final String school,
                                                final String user, final String role) {
        final String account = accountKey(school, user, role);
        if (context == null || account == null) return "";
        return withLock(context, new LockedOperation<String>() {
            @Override
            public String run(String generation) {
                String sem = resolveFallbackSemesterLocked(context, generation, account);
                return sem == null ? "" : sem;
            }
        }, "");
    }

    public static Set<Integer> listCachedWeeks(final Context context, final String school,
                                               final String user, final String role, final String semester) {
        final Set<Integer> weeks = new TreeSet<>();
        final String account = accountKey(school, user, role);
        final String sem = semesterKey(semester);
        if (context == null || account == null || sem.isEmpty()) return weeks;
        return withLock(context, new LockedOperation<Set<Integer>>() {
            @Override
            public Set<Integer> run(String generation) {
                File dir = directoryFor(context, generation, account, sem);
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File file : files) {
                        if (!file.isFile()) continue;
                        String name = file.getName();
                        if ("current.json".equals(name) || (name.startsWith("week-") && name.endsWith(".json"))) {
                            try {
                                String body = readFile(file);
                                int zc = valid(body, 0);
                                if (zc >= 1 && zc <= 60) weeks.add(zc);
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }
                try {
                    JSONObject home = new JSONObject(readFile(todayFile(context, generation, account)));
                    if (sem.equals(home.optString("semester"))) {
                        int zc = valid(home.optString("schedule"), 0);
                        if (zc >= 1 && zc <= 60) weeks.add(zc);
                    }
                } catch (Exception ignored) {
                }
                return weeks;
            }
        }, weeks);
    }

    public static int readMaxWeeks(final Context context, final String school,
                                   final String user, final String role, final String semester) {
        final String account = accountKey(school, user, role);
        final String sem = semesterKey(semester);
        if (context == null || account == null || sem.isEmpty()) return 25;
        return withLock(context, new LockedOperation<Integer>() {
            @Override
            public Integer run(String generation) {
                int max = 0;
                File dir = directoryFor(context, generation, account, sem);
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File file : files) {
                        if (!file.isFile() || !file.getName().endsWith(".json")) continue;
                        try {
                            JSONObject obj = new JSONObject(readFile(file));
                            int m = integer(obj, "maxzc");
                            if (m >= 1 && m <= 60 && m > max) max = m;
                        } catch (Exception ignored) {
                        }
                    }
                }
                if (max == 0) {
                    try {
                        JSONObject home = new JSONObject(readFile(todayFile(context, generation, account)));
                        if (sem.equals(home.optString("semester"))) {
                            JSONObject obj = new JSONObject(home.optString("schedule"));
                            int m = integer(obj, "maxzc");
                            if (m >= 1 && m <= 60) max = m;
                        }
                    } catch (Exception ignored) {
                    }
                }
                return max > 0 ? max : 25;
            }
        }, 25);
    }

    public static long readUpdatedAtMs(final Context context, final Request request, final Date today) {
        if (context == null || request == null) return 0L;
        final Date effectiveToday = today != null ? today : new Date();
        return withLock(context, new LockedOperation<Long>() {
            @Override
            public Long run(String generation) {
                if (!request.generation.equals(generation)) return 0L;
                ResolvedPayload payload = request.day == null
                        ? readWeekPayload(context, request, effectiveToday)
                        : readTodayPayload(context, request, effectiveToday);
                return payload != null ? payload.updatedAtMs : 0L;
            }
        }, 0L);
    }

    public static String read(final Context context, final Request request, final Date today) {
        if (context == null || request == null) return null;
        final Date effectiveToday = today != null ? today : new Date();
        return withLock(context, new LockedOperation<String>() {
            @Override
            public String run(String generation) {
                if (!request.generation.equals(generation)) return null;
                ResolvedPayload payload = request.day == null
                        ? readWeekPayload(context, request, effectiveToday)
                        : readTodayPayload(context, request, effectiveToday);
                return payload != null ? payload.json : null;
            }
        }, null);
    }

    public static void remember(Context context, Request request, String response, Date today) {
        rememberChanged(context, request, null, response, today);
    }

    public static boolean rememberChanged(Context context, Request request, String displayed, String response, Date today) {
        return store(context, request, displayed, response, today, false);
    }

    public static boolean rememberWeekIfAbsent(Context context, Request request, String response, Date today) {
        if (request == null || request.day != null || request.week == 0) return false;
        return store(context, request, null, response, today, true);
    }

    public static int semesterWeeks(Request request, String response, Date today) {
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

    public static void clearOnLogout(final Context context) {
        if (context == null) return;
        File retired = withLock(context, new LockedOperation<File>() {
            @Override
            public File run(String generation) throws IOException {
                String next = UUID.randomUUID().toString();
                File marker = generationFile(context);
                writeFile(marker, next.getBytes(StandardCharsets.UTF_8));
                if (!next.equals(readFile(marker))) throw new IOException("Cannot retire timetable cache");
                return root(context, generation);
            }
        }, null);
        if (retired != null) {
            try {
                deleteTree(retired);
            } catch (SecurityException ignored) {
                // 新 generation 看不到已退役的目录
            }
        }
    }

    private static boolean store(final Context context, final Request request, final String displayed,
                                 final String response, final Date today, final boolean onlyMissing) {
        if (context == null || request == null || response == null || response.length() > MAX_BYTES) return false;
        final Date effectiveToday = today != null ? today : new Date();
        return withLock(context, new LockedOperation<Boolean>() {
            @Override
            public Boolean run(String generation) throws IOException, JSONException {
                if (!request.generation.equals(generation)) return false;
                if (onlyMissing && readExactWeek(context, request) != null) return false;
                int week = changedWeek(request, displayed, response, effectiveToday);
                if (week < 1) return false;
                if (request.day != null) {
                    JSONObject entry = new JSONObject()
                            .put("date", request.day)
                            .put("semester", request.semester)
                            .put("schedule", response);
                    writeFile(todayFile(context, request.generation, request.account),
                            entry.toString().getBytes(StandardCharsets.UTF_8));
                    if (!request.semester.isEmpty()) {
                        writeFile(currentSemesterFile(context, request.generation, request.account),
                                request.semester.getBytes(StandardCharsets.UTF_8));
                    }
                    return true;
                }
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                File dir = directoryFor(context, request.generation, request.account, request.semester);
                writeFile(new File(dir, fileName(week)), bytes);
                if (request.week == 0) {
                    writeFile(new File(dir, fileName(0)), bytes);
                    if (!request.semester.isEmpty()) {
                        writeFile(currentSemesterFile(context, request.generation, request.account),
                                request.semester.getBytes(StandardCharsets.UTF_8));
                    }
                }
                return true;
            }
        }, Boolean.FALSE);
    }

    private static String readExactWeek(Context context, Request request) {
        if (request.week < 1 || request.semester.isEmpty()) return null;
        try {
            File file = new File(directoryFor(context, request.generation, request.account, request.semester),
                    fileName(request.week));
            String response = readFile(file);
            return valid(response, request.week) > 0 ? response : null;
        } catch (IOException | JSONException | SecurityException invalid) {
            return null;
        }
    }

    private static ResolvedPayload readWeekPayload(Context context, Request request, Date today) {
        String semester = request.semester.isEmpty() && request.week == 0
                ? resolveFallbackSemesterLocked(context, request.generation, request.account)
                : request.semester;
        if (missing(semester)) return null;

        File dir = directoryFor(context, request.generation, request.account, semester);
        if (request.week > 0) {
            File file = new File(dir, fileName(request.week));
            try {
                String response = readFile(file);
                if (valid(response, request.week) > 0) {
                    return new ResolvedPayload(response, file.lastModified());
                }
            } catch (IOException | JSONException | SecurityException ignored) {
            }
            return null;
        }

        // requestedWeek == 0：优先匹配包含 today 的周次（先看 current.json，再看所有 week-*.json）；
        // 若 today 跨过周末或处于假期，再退回有效 current.json -> 最新 week-*.json，保证离线可用。
        File currentFile = new File(dir, fileName(0));
        ResolvedPayload validCurrent = null;
        try {
            String currentBody = readFile(currentFile);
            if (valid(currentBody, 0) > 0) {
                validCurrent = new ResolvedPayload(currentBody, currentFile.lastModified());
                if (inDateRange(currentBody, today)) {
                    return validCurrent;
                }
            }
        } catch (IOException | JSONException | SecurityException ignored) {
        }

        ResolvedPayload bestInRange = null;
        int bestInRangeWeek = -1;
        ResolvedPayload bestLatest = null;
        long bestLatestEnd = Long.MIN_VALUE;
        int bestLatestWeek = -1;

        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (!file.isFile()) continue;
                String name = file.getName();
                if (!name.startsWith("week-") || !name.endsWith(".json")) continue;
                try {
                    String body = readFile(file);
                    int weekNum = valid(body, 0);
                    if (weekNum <= 0) continue;
                    long mod = file.lastModified();
                    if (inDateRange(body, today)) {
                        if (bestInRange == null || weekNum > bestInRangeWeek
                                || (weekNum == bestInRangeWeek && mod > bestInRange.updatedAtMs)) {
                            bestInRange = new ResolvedPayload(body, mod);
                            bestInRangeWeek = weekNum;
                        }
                    }
                    long endMs = parseEndMs(body);
                    if (bestLatest == null || endMs > bestLatestEnd
                            || (endMs == bestLatestEnd && weekNum > bestLatestWeek)
                            || (endMs == bestLatestEnd && weekNum == bestLatestWeek && mod > bestLatest.updatedAtMs)) {
                        bestLatest = new ResolvedPayload(body, mod);
                        bestLatestEnd = endMs;
                        bestLatestWeek = weekNum;
                    }
                } catch (IOException | JSONException | SecurityException ignored) {
                }
            }
        }

        if (bestInRange != null) return bestInRange;
        if (validCurrent != null) return validCurrent;
        return bestLatest;
    }

    private static ResolvedPayload readTodayPayload(Context context, Request request, Date now) {
        ResolvedPayload fallbackDaily = null;
        File homeFile = todayFile(context, request.generation, request.account);
        try {
            JSONObject entry = new JSONObject(readFile(homeFile));
            String entrySemester = entry.optString("semester");
            if (request.semester.isEmpty() || request.semester.equals(entrySemester)) {
                String schedule = entry.getString("schedule");
                if (valid(schedule, 0) > 0) {
                    ResolvedPayload candidate = new ResolvedPayload(schedule, homeFile.lastModified());
                    if (request.day != null && request.day.equals(entry.optString("date"))
                            && request.day.equals(dayKey(now))) {
                        return candidate;
                    }
                    fallbackDaily = candidate;
                }
            }
        } catch (IOException | JSONException | SecurityException ignored) {
        }

        String semester = request.semester.isEmpty()
                ? resolveFallbackSemesterLocked(context, request.generation, request.account)
                : request.semester;
        if (!missing(semester)) {
            ResolvedPayload weekFallback = readWeekPayload(
                    context,
                    new Request(request.account, semester, 0, null, request.generation),
                    now);
            if (weekFallback != null) return weekFallback;
        }
        return fallbackDaily;
    }

    private static String resolveFallbackSemesterLocked(Context context, String generation, String account) {
        try {
            String term = readFile(currentSemesterFile(context, generation, account)).trim();
            if (!missing(term)) return term;
        } catch (IOException | SecurityException ignored) {
        }
        try {
            JSONArray terms = normalizedSemesters(new JSONArray(readFile(semestersFile(context, generation, account))));
            String active = findActiveSemester(terms);
            if (!missing(active)) return active;
            if (terms != null && terms.length() > 0) {
                String first = semesterText(terms.getJSONObject(0).opt("dm"));
                if (!missing(first)) return first;
            }
        } catch (Exception ignored) {
        }
        try {
            JSONObject entry = new JSONObject(readFile(todayFile(context, generation, account)));
            String sem = entry.optString("semester").trim();
            if (!missing(sem)) return sem;
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String findActiveSemester(JSONArray terms) {
        if (terms == null) return null;
        for (int i = 0; i < terms.length(); i++) {
            JSONObject row = terms.optJSONObject(i);
            if (row != null && "1".equals(row.optString("dqxq").trim())) {
                String id = semesterText(row.opt("dm"));
                if (!missing(id)) return id;
            }
        }
        return null;
    }

    private static boolean isSemesterList(Request request) {
        return request != null && request.semester.isEmpty() && request.week == 0 && request.day == null;
    }

    private static JSONArray normalizedSemesters(JSONArray records) throws JSONException {
        if (records == null || records.length() == 0) return null;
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

    private static Request newRequest(Context context, final String account, final String semester,
                                      final int week, final String day) {
        return withLock(context, new LockedOperation<Request>() {
            @Override
            public Request run(String generation) {
                return new Request(account, semester, week, day, generation);
            }
        }, null);
    }

    private static int changedWeek(Request request, String displayed, String response, Date today) throws JSONException {
        Date effective = today != null ? today : new Date();
        if (request.day != null && !request.day.equals(dayKey(effective))) return -1;
        int week = valid(response, request.week);
        return week < 1 || sameContent(displayed, response) ? -1 : week;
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

    private static int valid(String response, int requestedWeek) throws JSONException {
        if (missing(response)) return -1;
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
        Date start = parseDate(object.optString("qssj"));
        Date end = parseDate(object.optString("jssj"));
        if (start == null || end == null || end.before(start)) return -1;
        return week;
    }

    private static boolean inDateRange(String response, Date today) {
        if (today == null) return false;
        try {
            JSONObject object = new JSONObject(response);
            Date start = parseDate(object.optString("qssj"));
            Date end = parseDate(object.optString("jssj"));
            if (start == null || end == null) return false;
            SimpleDateFormat fmt = strictFormat("yyyy-MM-dd");
            Date localDay = date(fmt, fmt.format(today));
            return localDay != null && !localDay.before(start) && !localDay.after(end);
        } catch (JSONException ignored) {
            return false;
        }
    }

    private static long parseEndMs(String response) {
        try {
            Date end = parseDate(new JSONObject(response).optString("jssj"));
            return end != null ? end.getTime() : Long.MIN_VALUE;
        } catch (JSONException ignored) {
            return Long.MIN_VALUE;
        }
    }

    private static SimpleDateFormat strictFormat(String pattern) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.ROOT);
        format.setLenient(false);
        return format;
    }

    private static Date parseDate(String input) {
        Date exact = date(strictFormat("yyyy-MM-dd"), input);
        if (exact != null) return exact;
        return date(strictFormat("yyyy-M-d"), input);
    }

    private static Date date(SimpleDateFormat format, String input) {
        if (input == null) return null;
        String value = input.trim().replace('/', '-');
        if (value.isEmpty()) return null;
        ParsePosition position = new ParsePosition(0);
        Date parsed = format.parse(value, position);
        return position.getIndex() == value.length() ? parsed : null;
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

    private static File directoryFor(Context context, String generation, String account, String semester) {
        return new File(root(context, generation), account + "-" + sha256(semester));
    }

    private static File root(Context context, String generation) {
        String name = generation.equals(INITIAL_GENERATION)
                ? "own-week-schedule-v1"
                : "own-week-schedule-v1-" + generation;
        return new File(context.getNoBackupFilesDir(), name);
    }

    private static File todayFile(Context context, String generation, String account) {
        return new File(root(context, generation), account + "-home.json");
    }

    private static File currentSemesterFile(Context context, String generation, String account) {
        return new File(root(context, generation), account + "-current-term");
    }

    private static File semestersFile(Context context, Request request) {
        return semestersFile(context, request.generation, request.account);
    }

    private static File semestersFile(Context context, String generation, String account) {
        return new File(root(context, generation), account + "-semesters.json");
    }

    private static String fileName(int week) {
        return week == 0 ? "current.json" : "week-" + week + ".json";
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
            if (!UUID.fromString(value).toString().equals(value)) {
                throw new IOException("Invalid timetable generation");
            }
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
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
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
