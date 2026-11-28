package com.kingosoft.activity_kb_common.timetable;

import android.content.Context;
import android.content.ContextWrapper;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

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
        OwnWeekCache.Request currentWeek = OwnWeekCache.request("test-school", "student-a", "STU", "20260", 0);
        OwnWeekCache.Request week9 = OwnWeekCache.request("test-school", "student-a", "STU", "20260", 9);
        OwnWeekCache.Request home = OwnWeekCache.today("test-school", "student-a", "STU", "20260", friday);
        OwnWeekCache.Request homeWithoutTerm = OwnWeekCache.today("test-school", "student-a", "STU", "", friday);
        if (args.length > 1) {
            require(SAMPLE.equals(OwnWeekCache.read(context, week9, next)), "new process reads persisted week");
            require(DAILY.equals(OwnWeekCache.read(context, homeWithoutTerm, friday)), "new process reads today before term lookup");
            System.out.println("OwnWeekCache restart smoke passed");
            return;
        }
        require(OwnWeekCache.read(context, week9, current) == null, "cache miss");
        require(OwnWeekCache.request("test-school", "", "STU", "20260", 9) == null, "no account");

        OwnWeekCache.remember(context, currentWeek, SAMPLE, current);
        require(SAMPLE.equals(OwnWeekCache.read(context, currentWeek, current)), "valid current week");
        require(SAMPLE.equals(OwnWeekCache.read(context, week9, next)), "historical week by selection");
        require(SAMPLE.equals(OwnWeekCache.read(context, homeWithoutTerm, friday)), "home falls back to full current week");
        require(OwnWeekCache.read(context, currentWeek, next) == null, "new week rejects old current alias");
        require(OwnWeekCache.read(context, OwnWeekCache.request("test-school", "student-b", "STU", "20260", 9), next)
                == null, "account isolation");
        require(OwnWeekCache.read(context, OwnWeekCache.request("other-school", "student-a", "STU", "20260", 9), next)
                == null, "school isolation");
        require(OwnWeekCache.read(context, OwnWeekCache.request("test-school", "student-a", "STU", "20261", 9), next)
                == null, "semester isolation");
        require(!week9.matches("test-school", "student-a", "STU", "20260", 10), "request changed week");
        require(!week9.matches("test-school", "student-b", "STU", "20260", 9), "request changed account");

        OwnWeekCache.remember(context, week9, "{\"error\":\"offline\"}", current);
        OwnWeekCache.remember(context, week9, SAMPLE.replace("\"09\"", "\"10\""), current);
        OwnWeekCache.remember(context, week9, SAMPLE.replace("\"09\"", "\"9.5\""), current);
        OwnWeekCache.remember(context, week9, SAMPLE.replace("2026/11/01", "2026/02/30"), current);
        require(SAMPLE.equals(OwnWeekCache.read(context, week9, current)), "failed responses keep cached week");

        OwnWeekCache.remember(context, home, DAILY, friday);
        require(DAILY.equals(OwnWeekCache.read(context, homeWithoutTerm, friday)), "today cache before term lookup");
        require(SAMPLE.equals(OwnWeekCache.read(context, week9, friday)), "daily response does not replace full week");
        OwnWeekCache.remember(context, home, SAMPLE, saturday);
        require(!home.matchesToday("test-school", "student-a", "STU", "20260", saturday), "old day request no longer current");
        require(DAILY.equals(OwnWeekCache.read(context, home, friday)), "late callback does not replace daily entry");
        require(OwnWeekCache.read(context, home, saturday) == null, "stale daily request is not rendered");
        OwnWeekCache.Request nextDay = OwnWeekCache.today("test-school", "student-a", "STU", null, saturday);
        require(SAMPLE.equals(OwnWeekCache.read(context, nextDay, saturday)), "next day uses valid full week");
        require(OwnWeekCache.read(context, OwnWeekCache.today("test-school", "student-a", "STU", "20261", friday), friday)
                == null, "daily term isolation");
        require(OwnWeekCache.read(context, OwnWeekCache.today("test-school", "student-b", "STU", "", friday), friday)
                == null, "daily account isolation");

        System.out.println("OwnWeekCache Android storage smoke passed");
    }

    private static void require(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
