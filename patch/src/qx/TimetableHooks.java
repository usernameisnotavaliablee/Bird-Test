package qx;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import com.google.gson.GsonBuilder;
import com.kingosoft.activity_kb_common.BaseApplication;
import com.kingosoft.activity_kb_common.bean.KeBiaoDetailBean;
import com.kingosoft.activity_kb_common.bean.PersonMessage;
import com.kingosoft.activity_kb_common.bean.SelectItem;
import com.kingosoft.activity_kb_common.ui.activity.zgjbxx.e;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.ConnectException;
import java.lang.reflect.Proxy;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import da.b;
import okhttp3.Call;
import t9.e1;
import t9.i0;
import t9.j0;
import t9.l0;

/**
 * 供 smali 最小钩子调用的集中式纯 Java 逻辑层。
 * 覆盖：
 *   1. BaseApplication.R() 早期会话/直连模式/TTL 水合
 *   2. yb.f.b(xb.b) 仅对 LogoImageActivity$l 与 Main$s 在有有效本地会话时秒过 wapCheckVersion.jsp（保持 AboutpgActivity / Me_F 原样）
 *   3. da.b 登录秒返（getLoginInfoNew zddl=1 & getThirdLoginInfoNew）+ 静默非破坏性后台刷新 + ACache 0ms 秒返 + 静默 SWR + 断网保护
 *   4. BaseApplication.F/C、LogoImageActivity$a/$b/$p、Main$t/$u、ca.f.a/e、v9.a 的会话与缓存保护（同时保留 SetActivity$k 显式退出清理）
 *   5. Home_F / WeekCourseFragment 通用缓存同步辅助
 */
public final class TimetableHooks {
    private static final String TAG = "qx";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long SILENT_LOGIN_INTERVAL_MS = 60_000L;
    private static final int LONG_TTL_SECONDS = 31536000;
    private static final String MAIN_CLASS =
            "com.kingosoft.activity_kb_common.ui.activity.frame.Main";

    private static final Map<Object, Map<String, String>> OWN_INPUTS =
            Collections.synchronizedMap(new WeakHashMap<Object, Map<String, String>>());
    private static final Set<Object> SILENT_REQUESTS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<Object, Boolean>()));
    private static final Set<Object> BYPASS_LOGIN_CACHE_REQUESTS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<Object, Boolean>()));
    private static final Set<Object> REFRESH_SCHEDULED =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<Object, Boolean>()));

    private static long lastSilentLoginAt;
    private static boolean silentLoginInFlight;
    private static long loginRecoveryStartedAt;
    private static int loginRecoveryCount;
    private static volatile boolean explicitLogoutPending;

    private TimetableHooks() {
    }

    // ───────────────────────── 1. 启动水合 & 会话判定 ─────────────────────────

    /** Lqx/TimetableHooks;->onBaseApplicationReady(Landroid/content/Context;)V */
    public static void onBaseApplicationReady(Context ctx) {
        if (ctx == null) return;
        try {
            ensureHydrated(ctx);
            SessionBackup.capture(ctx);
        } catch (Throwable t) {
            Log.w(TAG, "onBaseApplicationReady failed", t);
        }
    }

    /** 供兜底组件取得应用 Context，不暴露账号内容。 */
    public static Context applicationContext() {
        Context ctx = BaseApplication.u;
        if (ctx != null) return ctx;
        try {
            return BaseApplication.s();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 确保 j0.a、wsxk.zx.d、BaseApplication.B0 在快捷方式直达/离线启动时完成水合。 */
    public static synchronized void ensureHydrated(Context ctx) {
        if (ctx == null) return;
        String topic = ctx.getSharedPreferences("AllTopic", 0).getString("topic", "null");
        if (!"1".equals(topic)) return;
        String loginJson = new q7.a(ctx).E();
        if (isBlank(loginJson)) return;
        q7.a prefs = new q7.a(ctx);
        if (isBlank(prefs.K())) {
            // ModuleVerQx 对空字符串反序列化会得到 null，随后直接 list.toString()。
            prefs.V0("[]");
        }
        if (j0.a == null || isBlank(j0.a.userid)) {
            j0.g(ctx);
        }
        if (BaseApplication.B0 == null || BaseApplication.B0.isEmpty()) {
            e1.a(ctx);
            onCacheConfigUpdated(ctx);
        }
    }

    /** Lqx/TimetableHooks;->hasCachedSession(Landroid/content/Context;)Z */
    public static boolean hasCachedSession(Context ctx) {
        if (ctx == null) return false;
        try {
            ensureHydrated(ctx);
            String topic = ctx.getSharedPreferences("AllTopic", 0).getString("topic", "null");
            if (!"1".equals(topic)) return false;
            q7.a prefs = new q7.a(ctx);
            String loginJson = prefs.E();
            if (isBlank(loginJson) || !loginJson.trim().startsWith("{")) return false;
            PersonMessage person = j0.a;
            if (person == null || isBlank(person.userid)) return false;
            return !isBlank(person.pwdStr) || !isBlank(prefs.d()) || !isBlank(prefs.e0());
        } catch (Throwable t) {
            Log.w(TAG, "cached session check failed", t);
            return false;
        }
    }

    /** 只输出字段是否存在，不记录账号、密码或登录 JSON。 */
    public static void logSessionState(Context ctx, String stage) {
        try {
            String topic = ctx == null ? null
                    : ctx.getSharedPreferences("AllTopic", 0).getString("topic", "null");
            q7.a prefs = ctx == null ? null : new q7.a(ctx);
            PersonMessage person = j0.a;
            Log.i(TAG, "session state stage=" + stage
                    + " topic1=" + "1".equals(topic)
                    + " loginJson=" + (prefs != null && !isBlank(prefs.E()))
                    + " userid=" + (person != null && !isBlank(person.userid))
                    + " pwd=" + (person != null && !isBlank(person.pwdStr))
                    + " dsf=" + (prefs != null && !isBlank(prefs.d()))
                    + " mm=" + (prefs != null && !isBlank(prefs.e0()))
                    + " cached=" + hasCachedSession(ctx));
        } catch (Throwable t) {
            Log.w(TAG, "session state failed", t);
        }
    }

    // ───────────────────────── 2. 开屏版本检查秒过 ─────────────────────────

    /** Lqx/TimetableHooks;->interceptVersionCheck(Lyb/f;Lxb/b;)Z */
    public static boolean interceptVersionCheck(final yb.f call, final xb.b cb) {
        if (call == null || cb == null) return false;
        String cls = cb.getClass().getName();
        boolean cached = hasCachedSession(BaseApplication.u);
        boolean isLogo = "com.kingosoft.activity_kb_common.LogoImageActivity$l".equals(cls);
        boolean isMain = "com.kingosoft.activity_kb_common.ui.activity.frame.Main$s".equals(cls);
        if (!isLogo && !isMain) {
            return false;
        }
        Context ctx = BaseApplication.u;
        if (!cached) {
            return false;
        }
        if (isMain && (j0.a == null || isBlank(j0.a.pwdStr))) {
            return false;
        }
        try {
            /*
             * 开屏版本接口没有本地缓存可复用，也不能等待 30 秒网络超时。
             * 回调只需要一个可 cancel 的 Call；用调用时生成的代理满足该接口，
             * 不伪造业务响应，保存的原登录响应仍由后续 auto-login 路径使用。
             */
            final Call okCall = noopCall();
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        cb.d(okCall, new IOException("cached_session_bypass"), 0);
                    } catch (Throwable t) {
                        Log.w(TAG, "version bypass callback failed", t);
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "interceptVersionCheck failed", t);
            return false;
        }
    }

    private static Call noopCall() {
        return (Call) Proxy.newProxyInstance(
                Call.class.getClassLoader(),
                new Class<?>[]{Call.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        String name = method.getName();
                        Class<?> type = method.getReturnType();
                        if ("cancel".equals(name) || type == Void.TYPE) return null;
                        if (type == Boolean.TYPE) return Boolean.FALSE;
                        if (type == Integer.TYPE) return Integer.valueOf(0);
                        if (type == Long.TYPE) return Long.valueOf(0L);
                        if (type == Float.TYPE) return Float.valueOf(0f);
                        if (type == Double.TYPE) return Double.valueOf(0d);
                        return null;
                    }
                });
    }

    // ───────────────────────── 3. da.b 请求过滤、登录缓存、ACache 与 SWR ─────────────────────────

    /**
     * 包住 da.b 的回调，在业务页面收到正常响应前落盘。只在 y(Map) 已确认这是
     * 当前账号本人课表/学期请求时工作，不触碰他人页面或非本人请求。
     *
     * Lqx/TimetableHooks;->wrapCallback(Lda/b;Lda/b$f;)Lda/b$f;
     */
    public static b.f wrapCallback(b req, b.f original) {
        if (req == null || original == null) return original;
        return new ObservedCallback(req, original);
    }

    private static final class ObservedCallback implements b.f {
        private final b request;
        private final b.f delegate;

        ObservedCallback(b request, b.f delegate) {
            this.request = request;
            this.delegate = delegate;
        }

        @Override
        public void callback(String raw) {
            try {
                observe(request, raw);
            } catch (Throwable t) {
                Log.w(TAG, "observe timetable response failed", t);
            }
            delegate.callback(raw);
        }

        @Override
        public void callbackError(Exception exc) {
            delegate.callbackError(exc);
        }

        @Override
        public boolean validate(String raw) {
            return delegate.validate(raw);
        }
    }

    /** Lqx/TimetableHooks;->recordOwnInput(Lda/b;Ljava/util/Map;)V — 必须在 da.b.y(Map) 开头调用（da.a.a 修改 map 之前）。 */
    @SuppressWarnings("unchecked")
    public static void recordOwnInput(b req, Map params) {
        if (req == null) return;
        SILENT_REQUESTS.remove(req);
        PersonMessage person = j0.a;
        if (person != null && params != null
                && OwnTimetableRequest.matches(params, person.xxdm, person.userid, person.usertype)) {
            OWN_INPUTS.put(req, new HashMap<String, String>(params));
        } else {
            OWN_INPUTS.remove(req);
        }
    }

    /**
     * 在 da.b.n 进入旧 ACache/转圈逻辑之前，直接把本人原生页面需要的缓存同步回原回调。
     * 返回值 true 时调用方必须立即 return，不再创建 CountDownTimer 或网络请求。
     *
     * Lqx/TimetableHooks;->tryCachedTimetable(
     *   Lda/b;Landroid/content/Context;Ljava/util/Map;Lda/b$f;Ljava/lang/String;Lda/b$e;)Z
     */
    public static boolean tryCachedTimetable(final b req, Context ctx, Map params,
                                             final b.f callback, final String tag,
                                             final b.e mode) {
        try {
            return tryCachedTimetableUnsafe(req, ctx, params, callback, tag, mode);
        } catch (Throwable t) {
            Log.w(TAG, "cached timetable probe failed", t);
            return false;
        }
    }

    private static boolean tryCachedTimetableUnsafe(final b req, Context ctx, Map params,
                                                    final b.f callback, final String tag,
                                                    final b.e mode) {
        if (req == null || ctx == null || params == null) return false;
        Map<String, String> input = OWN_INPUTS.get(req);
        PersonMessage person = j0.a;
        if (input == null || person == null
                || !OwnTimetableRequest.matches(input, person.xxdm, person.userid, person.usertype)) {
            return false;
        }
        String action = input.get("action");
        String step = input.get("step");
        String semester = input.get("xnxq");
        if (isBlank(semester)) {
            semester = OwnTimetableStore.resolveCurrentSemester(
                    ctx, person.xxdm, person.userid, person.usertype);
        }
        final String body;
        if ("xnxq".equals(step)) {
            OwnTimetableStore.Request list = OwnTimetableStore.semesterList(
                    ctx, person.xxdm, person.userid, person.usertype);
            JSONArray rows = OwnTimetableStore.readSemesters(ctx, list);
            if (rows == null || rows.length() == 0) return false;
            try {
                body = new JSONObject().put("xnxq", rows).toString();
            } catch (JSONException impossible) {
                return false;
            }
        } else if ("getKb".equals(action)
                && ("kbdetail_bz".equals(step) || "kbdetail_bz_1".equals(step))) {
            int week = integer(input.get("week"), 0);
            OwnTimetableStore.Request slot = OwnTimetableStore.request(
                    ctx, person.xxdm, person.userid, person.usertype, semester, week);
            String stored = OwnTimetableStore.read(ctx, slot, new Date());
            if (stored == null) return false;
            if ("kbdetail_bz_1".equals(step)) {
                try {
                    JSONObject schedule = new JSONObject(stored);
                    JSONArray remarks = schedule.optJSONArray("bz");
                    body = new JSONObject().put("bz", remarks == null ? new JSONArray() : remarks).toString();
                } catch (JSONException invalid) {
                    return false;
                }
            } else {
                body = stored;
            }
        } else {
            return false;
        }

        Log.i(TAG, "native cache hit action=" + action + " step=" + step
                + " tag=" + tag + " bytes=" + body.length());
        deliver(callback, body);
        scheduleBackgroundRefresh(req, ctx, tag, mode);
        return true;
    }

    /**
     * 版本检查请求在缓存会话存在时直接返回非升级响应，避免 30 秒开屏等待。
     */
    public static boolean tryCachedVersion(final b req, Context ctx, final b.f callback) {
        try {
            return tryCachedVersionUnsafe(req, ctx, callback);
        } catch (Throwable t) {
            Log.w(TAG, "cached version probe failed", t);
            return false;
        }
    }

    private static boolean tryCachedVersionUnsafe(final b req, Context ctx, final b.f callback) {
        if (req == null || ctx == null || callback == null) return false;
        boolean cached = hasCachedSession(ctx);
        if (!cached) return false;
        String url;
        try {
            url = req.u();
        } catch (Throwable ignored) {
            return false;
        }
        if (url == null || (!url.contains("wapCheckVersion.jsp")
                && !url.contains("getXiqueerVer"))) {
            return false;
        }
        Log.i(TAG, "cached version check bypass");
        deliver(callback, "{\"versioncode\":\"0\"}");
        return true;
    }

    private static void deliver(final b.f callback, final String body) {
        if (callback == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    callback.callback(body);
                } catch (Throwable t) {
                    Log.w(TAG, "cached callback failed", t);
                }
            }
        });
    }

    private static void scheduleBackgroundRefresh(final b req, final Context ctx,
                                                   final String tag, final b.e mode) {
        if (!i0.c(ctx) || !REFRESH_SCHEDULED.add(req)) return;
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                REFRESH_SCHEDULED.remove(req);
                try {
                    SILENT_REQUESTS.add(req);
                    req.o(ctx, tag, mode, Boolean.FALSE);
                } catch (Throwable t) {
                    Log.w(TAG, "native background refresh failed", t);
                }
            }
        }, 800L);
    }

    private static void observe(b req, String raw) {
        if (req == null || isBlank(raw)) return;
        Map<String, String> input = OWN_INPUTS.get(req);
        PersonMessage person = j0.a;
        Context ctx = BaseApplication.u;
        if (ctx == null) {
            try {
                BaseApplication app = BaseApplication.s();
                ctx = app;
            } catch (Throwable ignored) {
            }
        }
        if (ctx == null || person == null || input == null
                || !OwnTimetableRequest.matches(input, person.xxdm, person.userid, person.usertype)) {
            return;
        }
        String action = input.get("action");
        String step = input.get("step");
        String semester = input.get("xnxq");
        if ("xnxq".equals(step)) {
            observeSemesters(ctx, person, input, raw);
            return;
        }
        if (!"getKb".equals(action) || (!"kbdetail_bz".equals(step) && !"kbdetail_bz_1".equals(step))) {
            return;
        }
        String body = normalize(input, raw, person);
        if (isBlank(body) || !body.trim().startsWith("{")) return;
        try {
            JSONObject object = new JSONObject(body);
            if ("kbdetail_bz_1".equals(step)) {
                observeRemarks(ctx, person, input, body);
                return;
            }
            int requested = integer(input.get("week"), 0);
            OwnTimetableStore.Request weekRequest = OwnTimetableStore.request(
                    ctx, person.xxdm, person.userid, person.usertype, semester, requested);
            if (weekRequest == null) return;
            Date now = new Date();
            String displayed = OwnTimetableStore.read(ctx, weekRequest, now);
            OwnTimetableStore.rememberChanged(ctx, weekRequest, displayed, object.toString(), now);
            if (requested == 0) {
                OwnTimetableStore.Request today = OwnTimetableStore.today(
                        ctx, person.xxdm, person.userid, person.usertype, semester, now);
                if (today != null) {
                    OwnTimetableStore.rememberChanged(ctx, today, null, object.toString(), now);
                }
                syncLegacyCaches(ctx, object.toString());
            }
            OwnSemesterPrefetch.afterQuery(ctx, weekRequest, semester, object.toString());
        } catch (JSONException invalid) {
            Log.w(TAG, "timetable response is not JSON");
        }
    }

    private static void observeSemesters(Context ctx, PersonMessage person,
                                         Map<String, String> input, String raw) {
        try {
            String body = normalize(input, raw, person);
            if (isBlank(body)) return;
            Object parsed = body.trim();
            JSONArray rows = null;
            if (parsed.toString().startsWith("{")) {
                JSONObject object = new JSONObject(body);
                rows = object.optJSONArray("xnxq");
                if (rows == null) rows = object.optJSONArray("list");
            } else if (parsed.toString().startsWith("[")) {
                rows = new JSONArray(body);
            }
            if (rows == null || rows.length() == 0) return;
            OwnTimetableStore.Request request = OwnTimetableStore.semesterList(
                    ctx, person.xxdm, person.userid, person.usertype);
            OwnTimetableStore.rememberSemesters(ctx, request, rows);
        } catch (JSONException invalid) {
            Log.w(TAG, "semester response is not JSON");
        }
    }

    private static void observeRemarks(Context ctx, PersonMessage person,
                                       Map<String, String> input, String body) {
        try {
            String semester = input.get("xnxq");
            int requested = integer(input.get("week"), 0);
            OwnTimetableStore.Request week = OwnTimetableStore.request(ctx,
                    person.xxdm, person.userid, person.usertype, semester, requested == 0 ? 0 : requested);
            if (week == null) return;
            Date now = new Date();
            String previous = OwnTimetableStore.read(ctx, week, now);
            JSONObject remarks = new JSONObject(body);
            JSONArray bz = remarks.optJSONArray("bz");
            if (previous == null || bz == null) return;
            JSONObject merged = new JSONObject(previous);
            merged.put("bz", bz);
            OwnTimetableStore.rememberChanged(ctx, week, previous, merged.toString(), now);
        } catch (JSONException invalid) {
            Log.w(TAG, "remarks response is not JSON");
        }
    }

    private static String normalize(Map<String, String> input, String raw, PersonMessage person) {
        if ("0".equals(com.kingosoft.activity_kb_common.ui.activity.wsxk.zx.d.c)
                && "getKb".equals(input.get("action"))) {
            String shortUser = person.userid.substring(person.userid.indexOf('_') + 1);
            return t9.m.f(raw, person.xxdm, shortUser, "TEA".equals(person.usertype));
        }
        return raw;
    }

    private static int integer(String value, int fallback) {
        if (isBlank(value)) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    /** Lqx/TimetableHooks;->refreshOwnTimetableSilently(Lda/b;Landroid/content/Context;Ljava/lang/String;Lda/b$e;)V */
    public static void refreshOwnTimetableSilently(b req, Context ctx, String tag, b.e mode) {
        if (req == null || ctx == null) return;
        PersonMessage person = j0.a;
        Map<String, String> input = OWN_INPUTS.get(req);
        if (person == null || !OwnTimetableRequest.matches(input, person.xxdm, person.userid, person.usertype)) {
            return;
        }
        SILENT_REQUESTS.add(req);
        req.r(ctx, tag, mode, Boolean.FALSE);
    }

    /** 供宿主页面发起静默实时请求：跳过 ACache 读回与 1000ms 去重丢弃，并由 callbackError 接管失败。 */
    public static void sendSilent(b req, Context ctx, String tag, b.e mode) {
        if (req == null || ctx == null) return;
        SILENT_REQUESTS.add(req);
        removeDedupKey(req);
        req.o(ctx, tag, mode, Boolean.FALSE);
    }

    /** Lqx/TimetableHooks;->isSilent(Lda/b;)Z */
    public static boolean isSilent(b req) {
        return req != null && SILENT_REQUESTS.contains(req);
    }

    /** Lqx/TimetableHooks;->markBypassLoginCache(Lda/b;)V */
    public static void markBypassLoginCache(b req) {
        if (req != null) {
            BYPASS_LOGIN_CACHE_REQUESTS.add(req);
        }
    }

    /** Lqx/TimetableHooks;->tryCachedLogin(Lda/b;Landroid/content/Context;Ljava/util/Map;Lda/b$f;)Z */
    @SuppressWarnings("unchecked")
    public static boolean tryCachedLogin(b req, Context ctx, Map params, final b.f cb) {
        try {
            return tryCachedLoginUnsafe(req, ctx, params, cb);
        } catch (Throwable t) {
            Log.w(TAG, "cached login probe failed", t);
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean tryCachedLoginUnsafe(b req, Context ctx, Map params, final b.f cb) {
        if (req == null || ctx == null || params == null || cb == null) return false;
        if (BYPASS_LOGIN_CACHE_REQUESTS.contains(req)) return false;

        Object actionObj = params.get("action");
        String action = actionObj instanceof String ? (String) actionObj : null;
        if (action == null) return false;

        boolean autoStandard = "getLoginInfoNew".equals(action) && "1".equals(params.get("zddl"));
        boolean autoThird = "getThirdLoginInfoNew".equals(action) && !"LoginActivity".equals(ctx.getClass().getSimpleName());
        if (!autoStandard && !autoThird) return false;

        final String cached = new q7.a(ctx).E();
        if (isBlank(cached) || !cached.trim().startsWith("{")) return false;

        ensureHydrated(ctx);
        triggerSilentLoginRefresh(ctx, params);

        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    cb.callback(cached);
                } catch (Throwable t) {
                    Log.w(TAG, "cached login callback failed", t);
                }
            }
        });
        return true;
    }

    @SuppressWarnings("unchecked")
    private static void triggerSilentLoginRefresh(Context ctx, Map params) {
        final Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        if (!i0.c(appCtx)) return;
        long now = SystemClock.elapsedRealtime();
        synchronized (TimetableHooks.class) {
            if (silentLoginInFlight || (lastSilentLoginAt > 0 && now - lastSilentLoginAt < SILENT_LOGIN_INTERVAL_MS)) {
                return;
            }
            silentLoginInFlight = true;
            lastSilentLoginAt = now;
        }
        try {
            PersonMessage person = j0.a;
            if (person == null || isBlank(person.serviceUrl)) {
                synchronized (TimetableHooks.class) {
                    silentLoginInFlight = false;
                }
                return;
            }
            HashMap<String, String> copy = new HashMap<String, String>(params);
            b bg = new b(appCtx, "1");
            markBypassLoginCache(bg);
            SILENT_REQUESTS.add(bg);
            bg.B(person.serviceUrl + "/wap/wapController.jsp");
            bg.y(copy);
            bg.A("POST");
            bg.v(new b.f() {
                @Override
                public void callback(String str) {
                    synchronized (TimetableHooks.class) {
                        silentLoginInFlight = false;
                    }
                    try {
                        if (isBlank(str) || !str.trim().startsWith("{")) return;
                        JSONObject obj = new JSONObject(str);
                        if (!"0".equals(obj.optString("flag"))) return;
                        if (isBlank(obj.optString("token"))) return;
                        // 仅在有效成功登录响应时更新内存/SP 与 TTL，绝不触发销毁
                        if (j0.k(obj, appCtx)) {
                            j0.c(obj);
                            new q7.a(appCtx).P0(str);
                            v9.a.b(appCtx, obj);
                            onCacheConfigUpdated(appCtx);
                        }
                    } catch (Throwable t) {
                        Log.w(TAG, "silent login refresh parse skipped", t);
                    }
                }

                @Override
                public void callbackError(Exception exc) {
                    synchronized (TimetableHooks.class) {
                        silentLoginInFlight = false;
                    }
                }

                @Override
                public boolean validate(String str) {
                    return true;
                }
            });
            bg.q(appCtx, "login", b.e.a);
        } catch (Throwable t) {
            synchronized (TimetableHooks.class) {
                silentLoginInFlight = false;
            }
            Log.w(TAG, "triggerSilentLoginRefresh failed", t);
        }
    }

    /** Lqx/TimetableHooks;->deliverAcacheHit(Lda/b;Landroid/content/Context;Ljava/lang/String;)Z */
    public static boolean deliverAcacheHit(final b req, Context ctx, final String cached) {
        if (req == null || isBlank(cached)) return false;
        if (isSilent(req)) {
            return false;
        }
        removeDedupKey(req);
        final b.f cb = req.r;
        if (cb != null) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                cb.callback(cached);
            } else {
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.callback(cached);
                    }
                });
            }
        }
        return true;
    }

    /** Lqx/TimetableHooks;->shouldHandleOffline(Lda/b;Landroid/content/Context;Lg5/b;Ljava/lang/String;)Z */
    public static boolean shouldHandleOffline(b req, Context ctx, g5.b spinner, String tag) {
        if (ctx == null || i0.c(ctx)) return false;
        if (spinner != null) {
            try {
                spinner.b();
            } catch (Throwable ignored) {
            }
        }
        removeDedupKey(req);
        boolean silent = isSilent(req);
        boolean isLoginScreen = "LoginActivity".equals(ctx.getClass().getSimpleName());
        boolean suppressUi = silent || (!isLoginScreen && hasCachedSession(ctx)
                && ("LogoImageActivity".equals(ctx.getClass().getSimpleName()) || isStartupOrTimetableTag(tag)));
        if (suppressUi) {
            if (req != null && req.r != null) {
                try {
                    req.r.callbackError(new ConnectException("offline"));
                } catch (Throwable t) {
                    Log.w(TAG, "offline callbackError failed", t);
                }
            }
            return true;
        }
        // 非静默、非首页启动的普通断网交互请求：先通知 callbackError 防卡死，再交由原生提示横幅
        if (!silent && !isLoginScreen && req != null && req.r != null) {
            try {
                req.r.callbackError(new ConnectException("offline"));
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /** Lqx/TimetableHooks;->onNetworkError(Lda/b;Landroid/content/Context;Ljava/lang/String;Ljava/lang/Exception;)Z */
    public static boolean onNetworkError(b req, Context ctx, String tag, Exception exc) {
        if (req == null) return false;
        boolean silent = isSilent(req);
        boolean cachedLogoOrStartup = ctx != null && hasCachedSession(ctx)
                && ("LogoImageActivity".equals(ctx.getClass().getSimpleName()) || isStartupOrTimetableTag(tag));
        if (!silent && !cachedLogoOrStartup) {
            return false;
        }
        if (req.r != null) {
            try {
                req.r.callbackError(exc != null ? exc : new ConnectException("network error"));
            } catch (Throwable t) {
                Log.w(TAG, "onNetworkError callbackError failed", t);
            }
        }
        return true;
    }

    private static void removeDedupKey(b req) {
        if (req == null || BaseApplication.O == null) return;
        try {
            BaseApplication.O.remove(req.u());
        } catch (Throwable ignored) {
        }
    }

    private static boolean isStartupOrTimetableTag(String tag) {
        if (tag == null) return false;
        return tag.startsWith("HOME_")
                || tag.startsWith("KB_")
                || "home".equals(tag)
                || "hdb".equals(tag)
                || "login".equals(tag)
                || "meimage".equals(tag)
                || "sysexit".equals(tag);
    }

    // ───────────────────────── 4. 会话与缓存保活守卫 ─────────────────────────

    /** Lqx/TimetableHooks;->shouldSkipRestLogin(Lcom/kingosoft/activity_kb_common/BaseApplication;Landroid/content/Context;)Z */
    public static boolean shouldSkipRestLogin(BaseApplication app, Context ctx) {
        if (ctx == null || !i0.c(ctx)) {
            if (app != null) {
                try {
                    app.H();
                } catch (Throwable ignored) {
                }
            }
            return true;
        }
        return false;
    }

    /** Lqx/TimetableHooks;->shouldAllowSessionWipe(Landroid/content/Context;Z)Z */
    public static boolean shouldAllowSessionWipe(Context ctx, boolean fromError) {
        if (ctx == null) return false;
        if (explicitLogoutPending) return true;
        if (!hasCachedSession(ctx)) return true;
        return false;
    }

    /** BaseApplication.C() 无 Context 参数时的同名守卫。 */
    public static boolean shouldAllowSessionWipe() {
        Context ctx = BaseApplication.u;
        return ctx == null || explicitLogoutPending || !hasCachedSession(ctx);
    }

    /**
     * 开屏自动登录/版本请求失败时，有本地会话就回到原生 Main，不再清登录跳回登录页。
     */
    public static boolean handleStartupError(Context ctx) {
        if (ctx == null) return false;
        boolean cached = hasCachedSession(ctx);
        Log.i(TAG, "startup error class=" + ctx.getClass().getName() + " cached=" + cached);
        if (!cached) return false;
        if (MAIN_CLASS.equals(ctx.getClass().getName())) {
            Log.i(TAG, "startup failure ignored on native Main");
            return true;
        }
        startCachedMainAsync(ctx);
        return true;
    }

    /**
     * 在启动版本回调构造时提前进入原生 Main。回调本身会继续返回，随后被
     * handleStartupError 截断；所有启动跳转都排到下一轮主线程，避免在
     * Android/OkHttp 回调栈中重建 Activity 造成崩溃。
     */
    public static void kickCachedStartup(Context ctx) {
        if (ctx == null || !hasCachedSession(ctx) || isMainActive()) return;
        Log.i(TAG, "cached startup -> native Main");
        startCachedMainAsync(ctx);
    }

    /**
     * 原生启动失败可能在 LoginActivity 构造前直接清三个 SharedPreferences。
     * 构造阶段从私有备份恢复，并把跳转排到 Activity 完成 attach/onCreate 之后。
     */
    public static boolean recoverLoginToMain(Context ctx) {
        if (ctx == null) return false;
        Context app = applicationContext();
        if (app == null) return false;
        boolean restored = SessionBackup.restoreIfNeeded(app);
        if (!restored && !hasCachedSession(app)) return false;
        synchronized (TimetableHooks.class) {
            long now = SystemClock.elapsedRealtime();
            if (loginRecoveryStartedAt == 0 || now - loginRecoveryStartedAt > 4000L) {
                loginRecoveryStartedAt = now;
                loginRecoveryCount = 0;
            }
            if (loginRecoveryCount >= 2) {
                Log.w(TAG, "login recovery loop stopped");
                return false;
            }
            loginRecoveryCount++;
        }
        Log.i(TAG, "login activity suppressed by cached session");
        startCachedMainAsync(ctx);
        return true;
    }

    private static void startCachedMainAsync(final Context ctx) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (isMainActive()) {
                        if (ctx instanceof Activity && !((Activity) ctx).isFinishing()) {
                            ((Activity) ctx).finish();
                        }
                        return;
                    }
                    android.content.Intent intent = new android.content.Intent();
                    intent.setClassName(ctx.getPackageName(), MAIN_CLASS);
                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    if (!(ctx instanceof Activity)) {
                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    }
                    ctx.startActivity(intent);
                    if (ctx instanceof Activity && !((Activity) ctx).isFinishing()) {
                        ((Activity) ctx).finish();
                    }
                    Log.i(TAG, "startup recovery -> cached native Main");
                } catch (Throwable t) {
                    Log.w(TAG, "startup recovery failed", t);
                }
            }
        });
    }

    /**
     * 失败/过期响应可能在任意版本检查成功分支清空登录。只要本地仍有完整
     * 登录 JSON，就只允许显式退出或有效的新登录响应覆盖它。
     */
    public static boolean shouldBlockLoginCacheWrite(String value) {
        if (!isBlank(value)) {
            SessionBackup.noteLoginWrite(value);
            return false;
        }
        if (explicitLogoutPending) return false;
        try {
            Context ctx = BaseApplication.u;
            if (ctx == null) return true;
            String cached = new q7.a(ctx).E();
            boolean block = !isBlank(cached) && cached.trim().startsWith("{");
            if (block) Log.i(TAG, "blocked login cache wipe");
            return block;
        } catch (Throwable t) {
            Log.w(TAG, "login cache write guard failed", t);
            return true;
        }
    }

    /** Lqx/TimetableHooks;->shouldPreserveLoginCache(Landroid/content/Context;)Z */
    public static boolean shouldPreserveLoginCache(Context ctx) {
        return hasCachedSession(ctx);
    }

    /** Lqx/TimetableHooks;->fallbackLoginJson(Landroid/content/Context;)Ljava/lang/String; */
    public static String fallbackLoginJson(Context ctx) {
        if (!hasCachedSession(ctx)) return null;
        String json = new q7.a(ctx).E();
        return isBlank(json) ? null : json;
    }

    /** Lqx/TimetableHooks;->shouldSkipAcacheEviction(Landroid/content/Context;)Z */
    public static boolean shouldSkipAcacheEviction(Context ctx) {
        return ctx == null || hasCachedSession(ctx) || !i0.c(ctx);
    }

    /** Lqx/TimetableHooks;->onCacheConfigUpdated(Landroid/content/Context;)V */
    public static void onCacheConfigUpdated(Context ctx) {
        if (BaseApplication.B0 == null) {
            BaseApplication.B0 = new HashMap<String, Integer>();
        }
        ensureLongTtl("getXtgn&xnxq");
        ensureLongTtl("getKb&xnxq");
        ensureLongTtl("getKb&kbdetail_bz");
        ensureLongTtl("getKb&kbdetail_bz_1");
    }

    private static void ensureLongTtl(String key) {
        Integer cur = BaseApplication.B0.get(key);
        if (cur == null || cur.intValue() <= 1) {
            BaseApplication.B0.put(key, Integer.valueOf(LONG_TTL_SECONDS));
        }
    }

    /** Lqx/TimetableHooks;->onExplicitLogout(Landroid/content/Context;)V */
    public static void onExplicitLogout(Context ctx) {
        explicitLogoutPending = true;
        if (ctx != null) {
            OwnTimetableStore.clearOnLogout(ctx);
            SessionBackup.markExplicitLogout(ctx);
        }
    }

    // ───────────────────────── 5. Home_F / WeekCourseFragment / 快捷入口辅助 ─────────────────────────

    /** Lqx/TimetableHooks;->syncLegacyCaches(Landroid/content/Context;Ljava/lang/String;)V */
    public static void syncLegacyCaches(Context ctx, String scheduleJson) {
        if (ctx == null || isBlank(scheduleJson)) return;
        try {
            t8.c.b(scheduleJson);
        } catch (Throwable ignored) {
        }
        try {
            q7.a prefs = new q7.a(ctx);
            prefs.z0(scheduleJson);
            KeBiaoDetailBean bean = new GsonBuilder()
                    .registerTypeAdapterFactory(new e())
                    .create()
                    .fromJson(scheduleJson, KeBiaoDetailBean.class);
            if (bean != null) {
                l0.c(prefs, bean, ctx);
            }
        } catch (Throwable t) {
            Log.w(TAG, "syncLegacyCaches failed", t);
        }
    }

    /** Lqx/TimetableHooks;->normalizeResolvedSemesters(Lorg/json/JSONArray;)Lorg/json/JSONArray; */
    public static JSONArray normalizeResolvedSemesters(JSONArray raw) {
        if (raw == null || raw.length() == 0) return null;
        try {
            boolean hasActive = false;
            for (int i = 0; i < raw.length(); i++) {
                JSONObject row = raw.optJSONObject(i);
                if (row != null && "1".equals(row.optString("dqxq").trim())) {
                    hasActive = true;
                    break;
                }
            }
            JSONArray out = new JSONArray();
            for (int i = 0; i < raw.length(); i++) {
                JSONObject row = raw.getJSONObject(i);
                String dm = row.opt("dm") == null ? "" : row.opt("dm").toString().trim();
                String mc = row.opt("mc") == null ? "" : row.opt("mc").toString().trim();
                String dqxq = hasActive ? row.optString("dqxq").trim() : (i == 0 ? "1" : "0");
                out.put(new JSONObject().put("dm", dm).put("mc", mc).put("dqxq", "1".equals(dqxq) ? "1" : "0"));
            }
            return out;
        } catch (JSONException invalid) {
            return null;
        }
    }

    /** Lqx/TimetableHooks;->parseSelectItems(Lorg/json/JSONArray;)Ljava/util/List; */
    public static List<SelectItem> parseSelectItems(JSONArray cached) {
        if (cached == null || cached.length() == 0) return null;
        try {
            List<SelectItem> list = new ArrayList<SelectItem>();
            for (int i = 0; i < cached.length(); i++) {
                JSONObject row = cached.getJSONObject(i);
                SelectItem item = new SelectItem(row.getString("dm"), row.getString("mc"));
                item.setDqxq(row.optString("dqxq", "0"));
                list.add(item);
            }
            Collections.sort(list);
            return list;
        } catch (Exception invalid) {
            return null;
        }
    }

    /** Lqx/TimetableHooks;->sameSemesters(Lorg/json/JSONArray;Lorg/json/JSONArray;)Z */
    public static boolean sameSemesters(JSONArray left, JSONArray right) {
        if (left == right) return true;
        if (left == null || right == null || left.length() != right.length()) return false;
        for (int i = 0; i < left.length(); i++) {
            JSONObject l = left.optJSONObject(i);
            JSONObject r = right.optJSONObject(i);
            if (l == null || r == null) return false;
            if (!l.optString("dm").equals(r.optString("dm"))
                    || !l.optString("mc").equals(r.optString("mc"))
                    || !l.optString("dqxq").equals(r.optString("dqxq"))) {
                return false;
            }
        }
        return true;
    }

    /** Lqx/TimetableHooks;->isMainActive()Z */
    public static boolean isMainActive() {
        try {
            BaseApplication app = BaseApplication.s();
            if (app == null) return false;
            List<Activity> activities = app.p();
            if (activities == null) return false;
            for (Activity act : activities) {
                if (act != null && "com.kingosoft.activity_kb_common.ui.activity.frame.Main".equals(act.getClass().getName())
                        && !act.isFinishing() && !act.isDestroyed()) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty() || "null".equalsIgnoreCase(s.trim());
    }
}
