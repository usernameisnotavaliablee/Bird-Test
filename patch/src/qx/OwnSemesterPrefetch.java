package qx;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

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

/**
 * 首次课表查询成功后，按 >=3000ms 请求间隔静默补齐当前学期缺失周次（1..maxzc）。
 * - 使用实际 DEX 字段/枚举名：Lt9/j0;->a, Lda/b$e;->a, Lwsxk/zx/d;->c
 * - 通过 OwnTimetableStore.rememberWeekIfAbsent 写入，绝不覆盖前台已写入的新鲜周次
 * - 账号切换或退出时通过 OwnTimetableStore.isCurrent 自动失效停止
 */
public final class OwnSemesterPrefetch {
    private static final long MIN_REQUEST_INTERVAL = 3000L;
    private static final long REQUEST_TIMEOUT = 45000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Job active;
    private static long nextRequestAt;

    private OwnSemesterPrefetch() {
    }

    public static void afterQuery(Context context, OwnTimetableStore.Request scope, String semester, String response) {
        if (context == null || semester == null || semester.trim().isEmpty() || response == null) return;
        PersonMessage person = j0.a;
        final OwnTimetableStore.Request resolvedScope;
        if (scope != null && scope.forWeek(1) != null) {
            resolvedScope = scope;
        } else if (person != null) {
            resolvedScope = OwnTimetableStore.request(context, person.xxdm, person.userid, person.usertype, semester, 0);
        } else {
            resolvedScope = null;
        }
        if (resolvedScope == null || resolvedScope.forWeek(1) == null) return;

        final int weeks = OwnTimetableStore.semesterWeeks(resolvedScope, response, new Date());
        if (weeks == 0) return;

        final Context appOrActCtx = context;
        final String trimmedSemester = semester.trim();
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                Job next = new Job(appOrActCtx, resolvedScope, trimmedSemester, weeks);
                if (next.currentContext() == null) return;
                if (active != null) {
                    if (active.scope.sameSemester(resolvedScope) && active.currentContext() != null) return;
                    active.stop();
                }
                active = next;
                MAIN.post(next.advance);
            }
        });
    }

    private static final class Job {
        private final WeakReference<Context> context;
        private final OwnTimetableStore.Request scope;
        private final String semester;
        private final int weeks;
        private final Runnable advance = new Runnable() {
            @Override
            public void run() {
                dispatch();
            }
        };
        private int week = 1;
        private int attempt;
        private JSONObject pendingRemarks;
        private Runnable timeout;

        Job(Context context, OwnTimetableStore.Request scope, String semester, int weeks) {
            this.context = new WeakReference<>(context);
            this.scope = scope;
            this.semester = semester;
            this.weeks = weeks;
        }

        private Context currentContext() {
            Context ctx = context.get();
            PersonMessage person = j0.a;
            if (ctx == null || person == null || person.serviceUrl == null || person.serviceUrl.isEmpty()) return null;
            if (ctx instanceof Activity && (((Activity) ctx).isFinishing() || ((Activity) ctx).isDestroyed())) {
                return null;
            }
            if (!scope.matchesScope(person.xxdm, person.userid, person.usertype, semester)
                    || !OwnTimetableStore.isCurrent(ctx, scope)
                    || !i0.c(ctx)) {
                return null;
            }
            return ctx;
        }

        private void dispatch() {
            if (active != this) return;
            Context ctx = currentContext();
            if (ctx == null || week > weeks) {
                stop();
                return;
            }
            final OwnTimetableStore.Request slot = scope.forWeek(week);
            if (slot == null) {
                stop();
                return;
            }
            if (pendingRemarks == null && OwnTimetableStore.read(ctx, slot, new Date()) != null) {
                nextWeek();
                return;
            }
            long remaining = nextRequestAt - SystemClock.elapsedRealtime();
            if (remaining > 0) {
                MAIN.postDelayed(advance, remaining);
                return;
            }
            nextRequestAt = SystemClock.elapsedRealtime() + MIN_REQUEST_INTERVAL;
            PersonMessage person = j0.a;
            if (person == null || !scope.matchesScope(person.xxdm, person.userid, person.usertype, semester)) {
                stop();
                return;
            }
            final boolean direct = "0".equals(d.c);
            final boolean remarks = pendingRemarks != null;
            final String school = person.xxdm;
            final boolean teacher = "TEA".equals(person.usertype);
            HashMap<String, String> input = new HashMap<>();
            input.put("action", "getKb");
            input.put("step", remarks ? "kbdetail_bz_1" : "kbdetail_bz");
            input.put("bjdm", "");
            input.put("jsdm", "");
            input.put("xnxq", semester);
            input.put("week", remarks ? "" : Integer.toString(week));
            input.put("usertype", person.usertype);
            final String shortUser = person.userid.substring(person.userid.indexOf('_') + 1);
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
            final int id = ++attempt;
            timeout = new Runnable() {
                @Override
                public void run() {
                    failed(id, slot);
                }
            };
            MAIN.postDelayed(timeout, REQUEST_TIMEOUT);
            try {
                b request = new b(ctx, "1");
                request.B(person.serviceUrl + "/wap/wapController.jsp");
                request.y(input);
                request.A("GET");
                request.v(new b.f() {
                    @Override
                    public void callback(final String raw) {
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                received(id, slot, raw, direct, remarks, school, shortUser, teacher);
                            }
                        });
                    }

                    @Override
                    public void callbackError(Exception error) {
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                failed(id, slot);
                            }
                        });
                    }

                    @Override
                    public boolean validate(String raw) {
                        return true;
                    }
                });
                TimetableHooks.refreshOwnTimetableSilently(request, ctx, remarks ? "HOME_JRKB" : "KB_DETAIL", b.e.a);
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

        private void received(int id, OwnTimetableStore.Request slot, String raw, boolean direct, boolean remarks,
                              String school, String user, boolean teacher) {
            Context ctx = finishAttempt(id);
            if (ctx == null) return;
            try {
                if (remarks) {
                    JSONObject bzObj = new JSONObject(raw);
                    JSONArray bz = bzObj.optJSONArray("bz");
                    if (bz != null) {
                        pendingRemarks.put("bz", bz);
                        saveWeek(ctx, slot, pendingRemarks.toString());
                    } else if (bzObj.has("errcode") || bzObj.has("flag")) {
                        keepWeekWithoutRemarks(ctx, slot);
                        stop();
                    } else {
                        pendingRemarks.put("bz", new JSONArray());
                        saveWeek(ctx, slot, pendingRemarks.toString());
                    }
                    return;
                }
                String response = direct ? m.f(raw, school, user, teacher) : raw;
                if (!OwnTimetableStore.hasChanged(slot, null, response, new Date())) {
                    stop();
                    return;
                }
                if (direct && "0".equals(u0.f(ctx))) {
                    pendingRemarks = new JSONObject(response);
                    MAIN.post(advance);
                } else {
                    if (direct) {
                        response = new JSONObject(response).put("bz", new JSONArray()).toString();
                    }
                    saveWeek(ctx, slot, response);
                }
            } catch (Exception invalid) {
                keepWeekWithoutRemarks(ctx, slot);
                stop();
            }
        }

        private void failed(int id, OwnTimetableStore.Request slot) {
            Context ctx = finishAttempt(id);
            if (ctx == null) return;
            keepWeekWithoutRemarks(ctx, slot);
            stop();
        }

        private void keepWeekWithoutRemarks(Context ctx, OwnTimetableStore.Request slot) {
            if (pendingRemarks == null) return;
            try {
                String response = pendingRemarks.put("bz", new JSONArray()).toString();
                OwnTimetableStore.rememberWeekIfAbsent(ctx, slot, response, new Date());
            } catch (JSONException ignored) {
            }
        }

        private void saveWeek(Context ctx, OwnTimetableStore.Request slot, String response) {
            Date now = new Date();
            if (OwnTimetableStore.rememberWeekIfAbsent(ctx, slot, response, now)
                    || OwnTimetableStore.read(ctx, slot, now) != null) {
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
