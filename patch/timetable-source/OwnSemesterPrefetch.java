package com.kingosoft.activity_kb_common.timetable;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.baidu.mapapi.http.wrapper.HttpManager;
import com.kingosoft.activity_kb_common.bean.PersonMessage;
import com.kingosoft.activity_kb_common.ui.activity.wsxk.zx.d;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.Date;
import java.util.HashMap;

import da.b;
import t9.i0;
import t9.j0;
import t9.m;
import t9.u0;

public final class OwnSemesterPrefetch {
    private static final long MIN_REQUEST_INTERVAL = 3000L;
    private static final long REQUEST_TIMEOUT = 45000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Job active;
    private static long nextRequestAt;

    private OwnSemesterPrefetch() {}

    public static void afterQuery(Context context, OwnWeekCache.Request scope, String semester, String response) {
        if (context == null || scope == null || semester == null || scope.forWeek(1) == null) return;
        int weeks = OwnWeekCache.semesterWeeks(scope, response, new Date());
        if (weeks == 0) return;
        MAIN.post(() -> {
            Job next = new Job(context, scope, semester, weeks);
            if (next.currentContext() == null) return;
            if (active != null) {
                if (active.scope.sameSemester(scope) && active.currentContext() != null) return;
                active.stop();
            }
            active = next;
            MAIN.post(next.advance);
        });
    }

    private static final class Job {
        private final WeakReference<Context> context;
        private final OwnWeekCache.Request scope;
        private final String semester;
        private final int weeks;
        private final Runnable advance = this::dispatch;
        private int week = 1;
        private int attempt;
        private JSONObject pendingRemarks;
        private Runnable timeout;

        Job(Context context, OwnWeekCache.Request scope, String semester, int weeks) {
            this.context = new WeakReference<>(context);
            this.scope = scope;
            this.semester = semester;
            this.weeks = weeks;
        }

        private Context currentContext() {
            Context ctx = context.get();
            PersonMessage person = j0.f47325a;
            if (ctx == null || person == null || person.serviceUrl == null || person.serviceUrl.isEmpty()) return null;
            if (ctx instanceof Activity && (((Activity) ctx).isFinishing() || ((Activity) ctx).isDestroyed())) return null;
            if (!scope.matchesScope(person.xxdm, person.userid, person.usertype, semester)
                    || !OwnWeekCache.isCurrent(ctx, scope) || !i0.c(ctx)) return null;
            return ctx;
        }

        private void dispatch() {
            if (active != this) return;
            Context ctx = currentContext();
            if (ctx == null || week > weeks) {
                stop();
                return;
            }
            OwnWeekCache.Request slot = scope.forWeek(week);
            if (OwnWeekCache.read(ctx, slot, new Date()) != null) {
                nextWeek();
                return;
            }
            long remaining = nextRequestAt - SystemClock.elapsedRealtime();
            if (remaining > 0) {
                MAIN.postDelayed(advance, remaining);
                return;
            }
            nextRequestAt = SystemClock.elapsedRealtime() + MIN_REQUEST_INTERVAL;
            PersonMessage person = j0.f47325a;
            if (person == null || !scope.matchesScope(person.xxdm, person.userid, person.usertype, semester)) {
                stop();
                return;
            }
            boolean direct = "0".equals(d.f31797c);
            boolean remarks = pendingRemarks != null;
            String school = person.xxdm;
            boolean teacher = "TEA".equals(person.usertype);
            HashMap<String, String> input = new HashMap<>();
            input.put("action", "getKb");
            input.put("step", remarks ? "kbdetail_bz_1" : "kbdetail_bz");
            input.put("bjdm", "");
            input.put("jsdm", "");
            input.put("xnxq", semester);
            input.put("week", remarks ? "" : Integer.toString(week));
            input.put("usertype", person.usertype);
            String shortUser = person.userid.substring(person.userid.indexOf('_') + 1);
            if (remarks) {
                input.put("userId", shortUser);
                input.put("uuid", person.userid);
                input.put("xxdm", person.xxdm);
                input.put("zc", pendingRemarks.optString("zc"));
            } else if (direct) {
                input.put("userid", shortUser);
            } else {
                input.put("userId", person.userid);
                input.put("channel", "jrkb");
            }
            int id = ++attempt;
            timeout = () -> failed(id, slot);
            MAIN.postDelayed(timeout, REQUEST_TIMEOUT);
            try {
                b request = new b(ctx);
                request.B(person.serviceUrl + "/wap/wapController.jsp");
                request.y(input);
                request.A(HttpManager.HTTP_GET);
                request.v(new b.f() {
                    @Override public void callback(String raw) {
                        MAIN.post(() -> received(id, slot, raw, direct, remarks, school, shortUser, teacher));
                    }

                    @Override public void callbackError(Exception error) {
                        MAIN.post(() -> failed(id, slot));
                    }

                    @Override public boolean validate(String raw) {
                        return true;
                    }
                });
                request.refreshOwnTimetableSilently(ctx, remarks ? "HOME_JRKB" : "KB_DETAIL", b.e.HTTP_DEFALUT);
            } catch (RuntimeException unavailable) {
                failed(id, slot);
            }
        }

        private Context finishAttempt(int id) {
            if (active != this || timeout == null || attempt != id) return null;
            MAIN.removeCallbacks(timeout);
            timeout = null;
            Context ctx = currentContext();
            if (ctx == null) stop();
            return ctx;
        }

        private void received(int id, OwnWeekCache.Request slot, String raw, boolean direct, boolean remarks,
                              String school, String user, boolean teacher) {
            Context ctx = finishAttempt(id);
            if (ctx == null) return;
            try {
                if (remarks) {
                    pendingRemarks.put("bz", new JSONObject(raw).getJSONArray("bz"));
                    saveWeek(ctx, slot, pendingRemarks.toString());
                    return;
                }
                String response = direct ? m.f(raw, school, user, teacher) : raw;
                if (!OwnWeekCache.hasChanged(slot, null, response, new Date())) {
                    stop();
                    return;
                }
                if (direct && "0".equals(u0.f(ctx))) {
                    pendingRemarks = new JSONObject(response);
                    MAIN.post(advance);
                } else {
                    if (direct) response = new JSONObject(response).put("bz", new JSONArray()).toString();
                    saveWeek(ctx, slot, response);
                }
            } catch (Exception invalid) {
                keepWeekWithoutRemarks(ctx, slot);
                stop();
            }
        }

        private void failed(int id, OwnWeekCache.Request slot) {
            Context ctx = finishAttempt(id);
            if (ctx == null) return;
            keepWeekWithoutRemarks(ctx, slot);
            stop();
        }

        private void keepWeekWithoutRemarks(Context ctx, OwnWeekCache.Request slot) {
            if (pendingRemarks == null) return;
            try {
                String response = pendingRemarks.put("bz", new JSONArray()).toString();
                OwnWeekCache.rememberWeekIfAbsent(ctx, slot, response, new Date());
            } catch (JSONException ignored) {
                // Keep any earlier snapshot when optional remarks cannot be joined.
            }
        }

        private void saveWeek(Context ctx, OwnWeekCache.Request slot, String response) {
            Date now = new Date();
            if (OwnWeekCache.rememberWeekIfAbsent(ctx, slot, response, now) || OwnWeekCache.read(ctx, slot, now) != null) {
                nextWeek();
            } else {
                stop();
            }
        }

        private void nextWeek() {
            pendingRemarks = null;
            week++;
            MAIN.post(advance);
        }

        private void stop() {
            MAIN.removeCallbacks(advance);
            if (timeout != null) MAIN.removeCallbacks(timeout);
            timeout = null;
            if (active == this) active = null;
        }
    }
}
