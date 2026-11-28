package com.kingosoft.activity_kb_common.timetable;

import android.content.Context;
import android.content.ContextWrapper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class OwnWeekCacheSmoke {
    private static final String SAMPLE = "{\"xn\":\"2026\",\"xq\":\"0\",\"zc\":\"09\",\"maxjc\":12,"
            + "\"qssj\":\"2026-10-26\",\"jssj\":\"2026/11/01\",\"week1\":[],\"week7\":[]}";
    private static final String DAILY = SAMPLE.replace("\"week7\":[]", "\"week5\":[{\"kcmc\":\"测试课\"}]");

    public static void main(String[] args) throws Exception {
        File directory = new File(args[0]);
        Context context = new ContextWrapper(null) {
            @Override public File getNoBackupFilesDir() {
                return directory;
            }
        };
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        Date current = format.parse("2026-11-01");
        Date next = format.parse("2026-11-02");
        Date friday = format.parse("2026-10-30");
        Date saturday = format.parse("2026-10-31");
        OwnWeekCache.Request currentWeek = OwnWeekCache.request(context, "test-school", "student-a", "STU", "20260", 0);
        OwnWeekCache.Request week9 = OwnWeekCache.request(context, "test-school", "student-a", "STU", "20260", 9);
        OwnWeekCache.Request otherAccount = OwnWeekCache.request(context, "test-school", "student-b", "STU", "20260", 9);
        OwnWeekCache.Request home = OwnWeekCache.today(context, "test-school", "student-a", "STU", "20260", friday);
        OwnWeekCache.Request homeWithoutTerm = OwnWeekCache.today(context, "test-school", "student-a", "STU", "", friday);
        OwnWeekCache.Request semesters = OwnWeekCache.semesterList(context, "test-school", "student-a", "STU");
        String action = args.length > 1 ? args[1] : "";
        if ("restart".equals(action)) {
            require(SAMPLE.equals(OwnWeekCache.read(context, week9, next)), "new process reads persisted week");
            require(DAILY.equals(OwnWeekCache.read(context, homeWithoutTerm, friday)), "new process reads today before term lookup");
            require("20260".equals(OwnWeekCache.readSemesters(context, semesters).getJSONObject(1).getString("dm")),
                    "new process reads previously confirmed semester selection");
            System.out.println("OwnWeekCache restart smoke passed");
            return;
        }
        if ("await-logout".equals(action)) {
            require(OwnWeekCache.isCurrent(context, week9) && OwnWeekCache.isCurrent(context, home), "requests start before logout");
            require(SAMPLE.equals(OwnWeekCache.read(context, week9, current)), "week belongs to active generation");
            require(new File(directory, "await-ready").createNewFile(), "mark old callback ready");
            File signal = new File(directory, "logout-finished");
            for (int count = 0; count < 500 && !signal.exists(); count++) Thread.sleep(20);
            require(signal.isFile(), "logout process signaled");
            require(!OwnWeekCache.isCurrent(context, week9) && !OwnWeekCache.isCurrent(context, home), "old callbacks expire across processes");
            require(OwnWeekCache.read(context, week9, current) == null, "old request cannot read cache");
            require(OwnWeekCache.readSemesters(context, semesters) == null, "old request cannot read semester list");
            OwnWeekCache.remember(context, week9, SAMPLE, current);
            OwnWeekCache.remember(context, home, DAILY, friday);
            OwnWeekCache.rememberSemesters(context, semesters, new JSONArray()
                    .put(new JSONObject().put("dm", "20260").put("mc", "迟到数据").put("dqxq", "1")));
            System.out.println("OwnWeekCache cross-process late callback rejected");
            return;
        }
        if ("logout".equals(action)) {
            OwnWeekCache.clearOnLogout(context);
            require(!OwnWeekCache.isCurrent(context, home), "explicit logout advances generation");
            require(!new File(directory, "own-week-schedule-v1").exists(), "retired cache files deleted");
            require(new File(directory, "logout-finished").createNewFile(), "signal logout completion");
            return;
        }
        if ("after-logout".equals(action)) {
            require(OwnWeekCache.read(context, week9, current) == null, "fresh process cannot read logged-out week");
            require(OwnWeekCache.read(context, homeWithoutTerm, friday) == null, "fresh process cannot read logged-out day");
            require(OwnWeekCache.readSemesters(context, semesters) == null, "logged-out semester list is gone");
            require(OwnWeekCache.read(context, otherAccount, current) == null, "other timetable snapshots retire too");
            require(new File(directory, "unrelated-app-data").isFile(), "unrelated application data stays intact");
            require(!new File(directory, "own-week-schedule-v1").exists(), "late callbacks did not recreate old files");
            OwnWeekCache.remember(context, week9, SAMPLE, current);
            require(SAMPLE.equals(OwnWeekCache.read(context, week9, current)), "new session can cache again");
            System.out.println("OwnWeekCache logout restart and new session smoke passed");
            return;
        }
        require(OwnWeekCache.read(context, week9, current) == null, "cache miss");
        require(OwnWeekCache.request(context, "test-school", "", "STU", "20260", 9) == null, "no account");

        JSONArray terms = new JSONArray()
                .put(new JSONObject().put("dm", "20251").put("mc", "春季学期"))
                .put(new JSONObject().put("dm", 20260).put("mc", "秋季学期").put("dqxq", 1).put("unused", "sample"));
        OwnWeekCache.rememberSemesters(context, semesters, terms);
        JSONArray storedTerms = OwnWeekCache.readSemesters(context, semesters);
        require(storedTerms.length() == 2 && "1".equals(storedTerms.getJSONObject(1).getString("dqxq")), "valid current semester persists");
        require(!storedTerms.getJSONObject(1).has("unused"), "only selection data is persisted");
        OwnWeekCache.rememberSemesters(context, semesters, new JSONArray().put(terms.getJSONObject(0)));
        OwnWeekCache.rememberSemesters(context, semesters, new JSONArray().put(terms.getJSONObject(1)).put(terms.getJSONObject(1)));
        require(storedTerms.toString().equals(OwnWeekCache.readSemesters(context, semesters).toString()), "ambiguous semester replies preserve old data");
        require(OwnWeekCache.readSemesters(context, OwnWeekCache.semesterList(context, "test-school", "student-b", "STU"))
                == null, "semester cache stays within an account");

        OwnWeekCache.remember(context, currentWeek, SAMPLE, current);
        require(SAMPLE.equals(OwnWeekCache.read(context, currentWeek, current)), "valid current week");
        require(SAMPLE.equals(OwnWeekCache.read(context, week9, next)), "historical week by selection");
        require(SAMPLE.equals(OwnWeekCache.read(context, homeWithoutTerm, friday)), "home falls back to full current week");
        require(OwnWeekCache.read(context, currentWeek, next) == null, "new week rejects old current alias");
        require(OwnWeekCache.read(context, OwnWeekCache.request(context, "test-school", "student-b", "STU", "20260", 9), next)
                == null, "account isolation");
        require(OwnWeekCache.read(context, OwnWeekCache.request(context, "other-school", "student-a", "STU", "20260", 9), next)
                == null, "school isolation");
        require(OwnWeekCache.read(context, OwnWeekCache.request(context, "test-school", "student-a", "STU", "20261", 9), next)
                == null, "semester isolation");
        require(!week9.matches("test-school", "student-a", "STU", "20260", 10), "request changed week");
        require(!week9.matches("test-school", "student-b", "STU", "20260", 9), "request changed account");

        OwnWeekCache.remember(context, week9, "{\"error\":\"offline\"}", current);
        OwnWeekCache.remember(context, week9, SAMPLE.replace("\"09\"", "\"10\""), current);
        OwnWeekCache.remember(context, week9, SAMPLE.replace("\"09\"", "\"9.5\""), current);
        OwnWeekCache.remember(context, week9, SAMPLE.replace("2026/11/01", "2026/02/30"), current);
        require(SAMPLE.equals(OwnWeekCache.read(context, week9, current)), "failed responses keep cached week");

        String bounded = "{\"maxzc\":18," + SAMPLE.substring(1);
        require(OwnWeekCache.semesterWeeks(week9, bounded, current) == 18, "use verified semester count");
        require(OwnWeekCache.semesterWeeks(week9, bounded.replace("18", "99"), current) == 0, "reject implausible semester count");
        require(week9.sameSemester(week9.forWeek(12)), "prefetch slots keep the same semester and login generation");
        require(!OwnWeekCache.rememberWeekIfAbsent(context, week9, bounded, current), "prefetch cannot replace a foreground cache");
        require(SAMPLE.equals(OwnWeekCache.read(context, week9, current)), "foreground cache survives a racing prefetch");

        OwnWeekCache.remember(context, home, DAILY, friday);
        require(DAILY.equals(OwnWeekCache.read(context, homeWithoutTerm, friday)), "today cache before term lookup");
        require(SAMPLE.equals(OwnWeekCache.read(context, week9, friday)), "daily response does not replace full week");
        String timestampOnly = "{\"updatetime\":\"later\"," + DAILY.substring(1);
        require(!OwnWeekCache.rememberChanged(context, home, DAILY, timestampOnly, friday), "timestamp only preserves active schedule");
        require(DAILY.equals(OwnWeekCache.read(context, home, friday)), "timestamp only does not rewrite disk");
        require(OwnWeekCache.sameContent("{\"week1\":[{\"a\":1,\"b\":2}]}", "{\"week1\":[{\"b\":2,\"a\":1}]}"),
                "object field order does not redraw timetable");
        String changed = DAILY.replace("测试课", "调整后的课");
        require(OwnWeekCache.rememberChanged(context, home, DAILY, changed, friday), "confirmed course change is accepted");
        require(changed.equals(OwnWeekCache.read(context, home, friday)), "confirmed update persists");
        require(!OwnWeekCache.rememberChanged(context, home, changed, "{}", friday), "invalid refresh is ignored");
        require(changed.equals(OwnWeekCache.read(context, home, friday)), "invalid refresh keeps confirmed data");
        OwnWeekCache.remember(context, home, DAILY, friday);
        OwnWeekCache.remember(context, home, SAMPLE, saturday);
        require(!home.matchesToday("test-school", "student-a", "STU", "20260", saturday), "old day request no longer current");
        require(DAILY.equals(OwnWeekCache.read(context, home, friday)), "late callback does not replace daily entry");
        require(OwnWeekCache.read(context, home, saturday) == null, "stale daily request is not rendered");
        OwnWeekCache.Request nextDay = OwnWeekCache.today(context, "test-school", "student-a", "STU", null, saturday);
        require(SAMPLE.equals(OwnWeekCache.read(context, nextDay, saturday)), "next day uses valid full week");
        require(OwnWeekCache.read(context, OwnWeekCache.today(context, "test-school", "student-a", "STU", "20261", friday), friday)
                == null, "daily term isolation");
        require(OwnWeekCache.read(context, OwnWeekCache.today(context, "test-school", "student-b", "STU", "", friday), friday)
                == null, "daily account isolation");
        OwnWeekCache.remember(context, otherAccount, SAMPLE, current);
        require(SAMPLE.equals(OwnWeekCache.read(context, otherAccount, current)), "second account fixture");
        require(new File(directory, "unrelated-app-data").createNewFile(), "unrelated data fixture");
        checkOwnRequestScope();

        System.out.println("OwnWeekCache Android storage smoke passed");
    }

    private static void checkOwnRequestScope() {
        Map<String, String> input = new HashMap<>();
        input.put("action", "getKb");
        input.put("step", "kbdetail_bz");
        input.put("usertype", "STU");
        input.put("userid", "student-a");
        input.put("bjdm", "");
        input.put("jsdm", "");
        require(OwnTimetableRequest.matches(input, "test-school", "school_student-a", "STU"), "original direct own route");
        require(!OwnTimetableRequest.matches(input, "test-school", "school_student-b", "STU"), "other target is not refreshed");
        input.put("bjdm", "other-class");
        require(!OwnTimetableRequest.matches(input, "test-school", "school_student-a", "STU"), "class lookup is excluded");
        input.remove("bjdm");
        input.put("uuid", "school_student-b");
        require(!OwnTimetableRequest.matches(input, "test-school", "school_student-a", "STU"), "conflicting target is rejected");
        input.remove("uuid");
        input.put("step", "xnxq");
        input.put("action", "getXtgn");
        require(OwnTimetableRequest.matches(input, "test-school", "school_student-a", "STU"), "own semester lookup refreshes");
        input.put("step", "other");
        require(!OwnTimetableRequest.matches(input, "test-school", "school_student-a", "STU"), "other request keeps original path");
    }

    private static void require(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
