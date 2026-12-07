package qx;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.kingosoft.activity_kb_common.bean.PersonMessage;
import com.kingosoft.activity_kb_common.ui.activity.wsxk.zx.d;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import da.b;
import qx.mita.CourseNetwork;
import qx.mita.MitaNetworkView;
import t9.g;
import t9.i0;
import t9.j0;
import t9.m;

/**
 * 喜鹊儿宿主内的「觅Ta · 同班关系网」页面：
 *   1. 从本人已缓存课表（OwnTimetableStore）或本人 getKb&step=kbdetail_bz 取得本人教学班（skbj）。
 *   2. 对本人教学班逐门请求 getKb&step=skbjmc，立刻绑定 MitaNetworkView 展示第 1 层同班同学。
 *   3. 滑块选择更深层或点击「扩展下一层」时，仅对开启觅Ta（getSettings&step=getMITA state=="1"）
 *      且未拉黑（judgeBlackList flag=="0"）的同学，按限速与上限拉取其教学班及名单，增量刷新关系网。
 *   4. 点击任一同学直接打开 TaWeekCourseActivity（t9.g.a），并保留「原版觅Ta」跳转按钮。
 */
public class MitaNetworkPanel extends LinearLayout {
    private final Activity host;
    private static final String TAG = "qx";
    private static final long LAYER1_STEP_DELAY_MS = 280L;
    private static final long LAYER2_STEP_DELAY_MS = 480L;
    private static final long REQUEST_TIMEOUT_MS = 20000L;
    private static final int MAX_EXPANSION_DEPTH = 3;
    private static final int MAX_PEOPLE_CHECKED_PER_RUN = 20;
    private static final int MAX_TOTAL_COURSES = 48;

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView summaryView;
    private EditText searchBox;
    private Button collapseButton;
    private int expandedHeight;
    private Button refreshButton;
    private Button expandButton;
    private MitaNetworkView networkView;

    private final Set<String> ownCourseIds = new LinkedHashSet<String>();
    private final Map<String, String> courseNames = new HashMap<String, String>();
    private final Map<String, List<CourseNetwork.Person>> sharedByCourse =
            new LinkedHashMap<String, List<CourseNetwork.Person>>();
    private final Map<String, PersonMeta> personMeta = new HashMap<String, PersonMeta>();
    private final Set<String> checkedPeople = new HashSet<String>();

    private String boundUserId = "";
    private String selfId = "";
    private String schoolCode = "";
    private String serviceBase = "";
    private String userType = "STU";
    private String activeSemester = "";
    private int loadedDepth = 0;
    private int pendingDepthTarget = 0;
    private int authorizedExpandedTotal = 0;
    private int skippedPrivacyTotal = 0;
    private int failedRosterCount = 0;
    private boolean loading = false;
    private boolean destroyed = false;
    private int activeToken = 0;

    private static final class PersonMeta {
        final String id;
        final String xm;
        final String bjmc;
        final String xb;

        PersonMeta(String id, String xm, String bjmc, String xb) {
            this.id = id;
            this.xm = xm;
            this.bjmc = bjmc;
            this.xb = xb;
        }
    }

    /** 直接嵌进宿主页面（原版觅Ta 查找页底部）。构造即拉数，脱离窗口即释放。 */
    public MitaNetworkPanel(Activity host) {
        super(host);
        this.host = host;
        setOrientation(VERTICAL);
        setBackgroundColor(Color.WHITE);
        buildUi();
        startLayer1Load();
    }

    @Override
    protected void onDetachedFromWindow() {
        release();
        super.onDetachedFromWindow();
    }

    public void release() {
        destroyed = true;
        activeToken++;
        main.removeCallbacksAndMessages(null);
        clearSessionData();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(Color.parseColor("#F5F6FA"));
        int pad = dp(12);
        header.setPadding(pad, dp(10), pad, dp(10));

        TextView title = new TextView(host);
        title.setText("觅Ta · 同班关系网");
        title.setTextSize(17f);
        title.setTextColor(Color.parseColor("#1E2430"));
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        refreshButton = makeHeaderButton("刷新");
        refreshButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startLayer1Load();
            }
        });
        header.addView(refreshButton);

        expandButton = makeHeaderButton("扩展层");
        expandButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int desired = Math.max(2, Math.min(MAX_EXPANSION_DEPTH, loadedDepth + 1));
                maybeExpandToDepth(desired);
            }
        });
        header.addView(expandButton);

        collapseButton = makeHeaderButton("收起");
        collapseButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleCollapsed();
            }
        });
        header.addView(collapseButton);

        root.addView(header);

        summaryView = new TextView(host);
        summaryView.setTextSize(12f);
        summaryView.setTextColor(Color.parseColor("#4A5568"));
        summaryView.setBackgroundColor(Color.parseColor("#FAFAFC"));
        summaryView.setPadding(pad, dp(6), pad, dp(6));
        summaryView.setText("正在读取当前登录态与本人课表…");
        root.addView(summaryView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        networkView = new MitaNetworkView(host);
        networkView.setMaxDepth(MAX_EXPANSION_DEPTH);
        searchBox = new EditText(host);
        searchBox.setSingleLine(true);
        searchBox.setHint("筛同学：姓名或班级");
        searchBox.setTextSize(13f);
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                networkView.setFilter(s == null ? "" : s.toString());
            }
        });
        root.addView(searchBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        networkView.setOnPersonClickListener(new MitaNetworkView.OnPersonClickListener() {
            @Override
            public void onPersonClick(CourseNetwork.Connection connection) {
                openPersonTimetable(connection);
            }
        });
        networkView.setOnDepthSelectedListener(new MitaNetworkView.OnDepthSelectedListener() {
            @Override
            public void onDepthSelected(int depth) {
                int target = Math.min(MAX_EXPANSION_DEPTH, Math.max(1, depth));
                pendingDepthTarget = target;
                if (target > loadedDepth && loadedDepth >= 1) {
                    maybeExpandToDepth(target);
                }
            }
        });
        root.addView(networkView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        addView(root, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (h > dp(60)) {
            expandedHeight = h;
        }
    }

    /** 收起只留标题栏，方便回到原版页面上半部的查找条件。 */
    private void toggleCollapsed() {
        ViewGroup.LayoutParams lp = getLayoutParams();
        if (lp == null) return;
        boolean collapsed = lp.height <= dp(60);
        lp.height = collapsed
                ? (expandedHeight > 0 ? expandedHeight : dp(360))
                : dp(46);
        setLayoutParams(lp);
        collapseButton.setText(collapsed ? "收起" : "展开");
    }

    private Button makeHeaderButton(String label) {
        Button btn = new Button(host);
        btn.setText(label);
        btn.setTextSize(12f);
        btn.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(4);
        btn.setLayoutParams(lp);
        return btn;
    }

    private void openPersonTimetable(CourseNetwork.Connection connection) {
        if (connection == null || connection.person == null) return;
        if (!sessionStillMatches()) {
            Toast.makeText(host, "登录账号已变化，请刷新", Toast.LENGTH_SHORT).show();
            return;
        }
        PersonMeta meta = personMeta.get(connection.person.id);
        String xm = meta != null && !isBlank(meta.xm) ? meta.xm : connection.person.name;
        String bjmc = meta != null ? meta.bjmc : "";
        String xb = meta != null ? meta.xb : "";
        String fullJid = schoolCode + "_" + connection.person.id;
        try {
            g.a(host, xm, fullJid, bjmc, xb, "STU");
        } catch (Throwable t) {
            Log.w(TAG, "open TaWeekCourseActivity failed", t);
            Toast.makeText(host, "无法打开课表: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void clearSessionData() {
        ownCourseIds.clear();
        courseNames.clear();
        sharedByCourse.clear();
        personMeta.clear();
        checkedPeople.clear();
        loadedDepth = 0;
        pendingDepthTarget = 0;
        authorizedExpandedTotal = 0;
        skippedPrivacyTotal = 0;
        failedRosterCount = 0;
        loading = false;
        if (networkView != null) {
            networkView.clear();
        }
    }

    private void setBusy(boolean busy) {
        loading = busy;
        if (refreshButton != null) {
            refreshButton.setEnabled(true);
        }
        if (expandButton != null) {
            expandButton.setEnabled(!busy && loadedDepth >= 1 && loadedDepth < MAX_EXPANSION_DEPTH);
        }
    }

    private void startLayer1Load() {
        final int token = ++activeToken;
        main.removeCallbacksAndMessages(null);
        clearSessionData();
        setBusy(true);

        TimetableHooks.ensureHydrated(host);
        PersonMessage person = j0.a;
        if (person == null || isBlank(person.serviceUrl) || isBlank(person.userid) || isBlank(person.xxdm)) {
            setBusy(false);
            summaryView.setText("未登录或缺少服务器配置，请先登录喜鹊儿后再试");
            return;
        }

        boundUserId = person.userid;
        schoolCode = person.xxdm.trim();
        selfId = shortId(person.userid, schoolCode);
        userType = isBlank(person.usertype) ? "STU" : person.usertype.trim();
        serviceBase = trimTrailingSlash(person.serviceUrl.trim());
        activeSemester = OwnTimetableStore.resolveCurrentSemester(host, schoolCode, boundUserId, userType);

        if (isBlank(activeSemester)) {
            if (!i0.c(host)) {
                setBusy(false);
                summaryView.setText("当前离线且无本地学期缓存，请联网后点「刷新」");
                return;
            }
            summaryView.setText("正在获取当前学期…");
            fetchActiveSemester(token);
            return;
        }
        loadOwnCoursesAndLayer1(token);
    }

    private boolean isTokenActive(int token) {
        return !destroyed && token == activeToken && sessionStillMatches();
    }

    private boolean sessionStillMatches() {
        PersonMessage current = j0.a;
        return current != null && !isBlank(boundUserId) && boundUserId.equals(current.userid);
    }

    private void fetchActiveSemester(final int token) {
        HashMap<String, String> params = new HashMap<String, String>();
        params.put("userId", boundUserId);
        params.put("usertype", userType);
        params.put("action", "getKb");
        params.put("step", "xnxq");
        sendRequest(serviceBase + "/wap/wapController.jsp", "GET", params, "QX_MITA_XNXQ", new b.f() {
            @Override
            public void callback(final String raw) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isTokenActive(token)) return;
                        String resolved = parseActiveSemester(raw);
                        if (isBlank(resolved)) {
                            setBusy(false);
                            summaryView.setText("未能获取当前学期（请先在首页或周课表刷新一次）");
                            return;
                        }
                        activeSemester = resolved;
                        loadOwnCoursesAndLayer1(token);
                    }
                });
            }

            @Override
            public void callbackError(final Exception exc) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isTokenActive(token)) return;
                        setBusy(false);
                        summaryView.setText("获取学期失败: " + errorText(exc));
                    }
                });
            }

            @Override
            public boolean validate(String raw) {
                return true;
            }
        });
    }

    private String parseActiveSemester(String raw) {
        if (isBlank(raw)) return "";
        try {
            JSONArray arr = new JSONObject(raw).optJSONArray("xnxq");
            if (arr == null || arr.length() == 0) return "";
            String fallback = "";
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                String dm = item.optString("dm").trim();
                if (isBlank(dm)) continue;
                if (isBlank(fallback)) fallback = dm;
                if ("1".equals(item.optString("dqxq").trim())) {
                    return dm;
                }
            }
            return fallback;
        } catch (JSONException ignored) {
            return "";
        }
    }

    private void loadOwnCoursesAndLayer1(final int token) {
        collectCachedOwnCourses();
        if (!ownCourseIds.isEmpty()) {
            beginLayer1Rosters(token);
            return;
        }
        if (!i0.c(host)) {
            setBusy(false);
            summaryView.setText("无本地本人课表缓存且当前离线，请联网后在首页打开课表或点「刷新」");
            return;
        }
        summaryView.setText("学期 " + activeSemester + "：正在拉取本人课表以提取教学班…");
        HashMap<String, String> params = buildScheduleParams(selfId, userType, activeSemester);
        sendRequest(serviceBase + "/wap/wapController.jsp", "GET", params, "QX_MITA_OWN_KB", new b.f() {
            @Override
            public void callback(final String raw) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isTokenActive(token)) return;
                        String normalized = normalizeScheduleResponse(raw, selfId, "TEA".equals(userType));
                        extractCoursesFromScheduleJson(normalized, ownCourseIds, true);
                        if (ownCourseIds.isEmpty()) {
                            setBusy(false);
                            summaryView.setText("学期 " + activeSemester + " 暂未查到本人教学班（请确认当前学期有课）");
                            return;
                        }
                        beginLayer1Rosters(token);
                    }
                });
            }

            @Override
            public void callbackError(final Exception exc) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isTokenActive(token)) return;
                        setBusy(false);
                        summaryView.setText("本人课表请求失败: " + errorText(exc));
                    }
                });
            }

            @Override
            public boolean validate(String raw) {
                return true;
            }
        });
    }

    private void collectCachedOwnCourses() {
        Date now = new Date();
        Set<Integer> cachedWeeks = OwnTimetableStore.listCachedWeeks(
                host, schoolCode, boundUserId, userType, activeSemester);
        for (Integer week : cachedWeeks) {
            if (week == null) continue;
            OwnTimetableStore.Request slot = OwnTimetableStore.request(
                    host, schoolCode, boundUserId, userType, activeSemester, week.intValue());
            String json = OwnTimetableStore.read(host, slot, now);
            extractCoursesFromScheduleJson(json, ownCourseIds, true);
        }
        OwnTimetableStore.Request weekZero = OwnTimetableStore.request(
                host, schoolCode, boundUserId, userType, activeSemester, 0);
        extractCoursesFromScheduleJson(OwnTimetableStore.read(host, weekZero, now), ownCourseIds, true);
        OwnTimetableStore.Request today = OwnTimetableStore.today(
                host, schoolCode, boundUserId, userType, activeSemester, now);
        extractCoursesFromScheduleJson(OwnTimetableStore.read(host, today, now), ownCourseIds, true);
    }

    private void extractCoursesFromScheduleJson(String json, Collection<String> targetCourseIds, boolean recordNames) {
        if (isBlank(json) || !json.trim().startsWith("{")) return;
        try {
            JSONObject obj = new JSONObject(json);
            for (int day = 1; day <= 7; day++) {
                JSONArray arr = obj.optJSONArray("week" + day);
                if (arr == null) continue;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject course = arr.optJSONObject(i);
                    if (course == null) continue;
                    String skbj = course.optString("skbj").trim();
                    if (isBlank(skbj)) continue;
                    targetCourseIds.add(skbj);
                    if (recordNames && !courseNames.containsKey(skbj)) {
                        String kcmc = course.optString("kcmc").trim();
                        if (!isBlank(kcmc)) {
                            courseNames.put(skbj, kcmc);
                        }
                    }
                }
            }
        } catch (JSONException ignored) {
        }
    }

    private void beginLayer1Rosters(final int token) {
        if (!i0.c(host)) {
            setBusy(false);
            summaryView.setText("已识别本人 " + ownCourseIds.size() + " 门教学班，但当前离线，无法拉取同班名单");
            return;
        }
        final List<String> pending = new ArrayList<String>(ownCourseIds);
        fetchRosterQueue(token, pending, 0, true, new Runnable() {
            @Override
            public void run() {
                if (!isTokenActive(token)) return;
                loadedDepth = 1;
                setBusy(false);
                rebindNetworkView(Math.max(1, networkView.getSelectedDepth()));
                updateLayer1Summary();
                int desired = networkView.getSelectedDepth();
                int target = desired == CourseNetwork.ALL_DEPTHS
                        ? MAX_EXPANSION_DEPTH
                        : Math.min(MAX_EXPANSION_DEPTH, desired);
                if (target > 1) {
                    maybeExpandToDepth(target);
                }
            }
        });
    }

    private void updateLayer1Summary() {
        int visible = countReachableUpTo(1);
        String suffix = failedRosterCount > 0 ? "（" + failedRosterCount + " 门失败）" : "";
        summaryView.setText("学期 " + activeSemester + " · 本人 " + ownCourseIds.size()
                + " 门课 · 一层同班 " + visible + " 人" + suffix + " · 点同学看课表，点「扩展层」查授权二层");
    }

    private void fetchRosterQueue(final int token, final List<String> courseQueue, final int index,
                                  final boolean isLayer1, final Runnable onDone) {
        if (!isTokenActive(token)) return;
        if (index >= courseQueue.size()) {
            onDone.run();
            return;
        }
        final String skbj = courseQueue.get(index);
        if (sharedByCourse.containsKey(skbj) || (!isLayer1 && sharedByCourse.size() >= MAX_TOTAL_COURSES)) {
            fetchRosterQueue(token, courseQueue, index + 1, isLayer1, onDone);
            return;
        }
        String label = courseNames.containsKey(skbj) ? courseNames.get(skbj) : skbj;
        summaryView.setText((isLayer1 ? "正在加载同班名单 " : "正在加载二层课程名单 ")
                + (index + 1) + "/" + courseQueue.size() + "：" + label);

        HashMap<String, String> params = buildRosterParams(skbj);
        sendRequest(serviceBase + "/wap/wapController.jsp", "GET", params,
                "QX_MITA_SKBJ_" + skbj, new b.f() {
                    @Override
                    public void callback(final String raw) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isTokenActive(token)) return;
                                List<CourseNetwork.Person> parsed = parseRosterResponse(raw);
                                sharedByCourse.put(skbj, parsed);
                                main.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        fetchRosterQueue(token, courseQueue, index + 1, isLayer1, onDone);
                                    }
                                }, isLayer1 ? LAYER1_STEP_DELAY_MS : LAYER2_STEP_DELAY_MS);
                            }
                        });
                    }

                    @Override
                    public void callbackError(Exception exc) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isTokenActive(token)) return;
                                failedRosterCount++;
                                sharedByCourse.put(skbj, Collections.<CourseNetwork.Person>emptyList());
                                main.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        fetchRosterQueue(token, courseQueue, index + 1, isLayer1, onDone);
                                    }
                                }, isLayer1 ? LAYER1_STEP_DELAY_MS : LAYER2_STEP_DELAY_MS);
                            }
                        });
                    }

                    @Override
                    public boolean validate(String raw) {
                        return true;
                    }
                });
    }

    private List<CourseNetwork.Person> parseRosterResponse(String raw) {
        if (isBlank(raw)) return Collections.emptyList();
        String text = raw;
        try {
            JSONObject probe = new JSONObject(raw);
            if ("0".equals(d.c) && probe.has("classmatesList")) {
                text = m.b(raw, "yhxh", schoolCode);
            }
        } catch (Exception ignored) {
        }
        JSONArray arr = extractRosterArray(text);
        if (arr == null || arr.length() == 0) {
            return Collections.emptyList();
        }
        List<CourseNetwork.Person> members = new ArrayList<CourseNetwork.Person>(arr.length());
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item == null) continue;
            String rawId = firstNonBlank(item, "yhxh", "xh", "uuid", "userid");
            String id = shortId(rawId, schoolCode);
            if (isBlank(id)) continue;
            String xm = firstNonBlank(item, "xm", "name");
            if (isBlank(xm)) xm = id;
            String bjmc = firstNonBlank(item, "bjmc", "ssbj");
            String xb = firstNonBlank(item, "xb");
            if (!personMeta.containsKey(id)) {
                personMeta.put(id, new PersonMeta(id, xm, bjmc, xb));
            }
            String display = isBlank(bjmc) ? xm : (xm + "（" + bjmc + "）");
            members.add(new CourseNetwork.Person(id, display));
        }
        return members;
    }

    private static JSONArray extractRosterArray(String text) {
        if (isBlank(text)) return null;
        try {
            JSONObject obj = new JSONObject(text);
            JSONArray direct = obj.optJSONArray("resultSet");
            if (direct != null) return direct;
            String encoded = obj.optString("resultSet", "");
            if (!isBlank(encoded) && encoded.trim().startsWith("[")) {
                return new JSONArray(encoded);
            }
            JSONArray legacy = obj.optJSONArray("classmatesList");
            if (legacy != null) return legacy;
            String legacyStr = obj.optString("classmatesList", "");
            if (!isBlank(legacyStr) && legacyStr.trim().startsWith("[")) {
                return new JSONArray(legacyStr);
            }
        } catch (JSONException ignored) {
        }
        return null;
    }

    private void maybeExpandToDepth(int targetDepth) {
        if (loading || loadedDepth < 1 || loadedDepth >= MAX_EXPANSION_DEPTH) {
            return;
        }
        if (!i0.c(host)) {
            Toast.makeText(host, "当前离线，无法扩展授权二层关系", Toast.LENGTH_SHORT).show();
            return;
        }
        if (sharedByCourse.size() >= MAX_TOTAL_COURSES) {
            summaryView.setText("已达本页课程数上限（" + MAX_TOTAL_COURSES + " 门），保留当前授权快照");
            return;
        }
        // One hop per run: the next layer only exists once this hop's rosters arrive.
        pendingDepthTarget = Math.min(MAX_EXPANSION_DEPTH, Math.max(1, targetDepth));
        final int step = loadedDepth + 1;
        List<CourseNetwork.Person> frontier = collectFrontierPeople(loadedDepth);
        if (frontier.isEmpty()) {
            loadedDepth = Math.max(loadedDepth, step);
            setBusy(false);
            summaryView.setText("第 " + loadedDepth + " 层暂无可继续扩展的同班同学");
            continuePendingExpansion();
            return;
        }
        final List<CourseNetwork.Person> capped = frontier.size() > MAX_PEOPLE_CHECKED_PER_RUN
                ? new ArrayList<CourseNetwork.Person>(frontier.subList(0, MAX_PEOPLE_CHECKED_PER_RUN))
                : frontier;
        final int token = activeToken;
        setBusy(true);
        final ArrayDeque<String> discoveredCourses = new ArrayDeque<String>();
        expandCandidateQueue(token, capped, 0, discoveredCourses, step);
    }

    private void continuePendingExpansion() {
        final int target = pendingDepthTarget;
        if (loading || target <= loadedDepth || loadedDepth >= MAX_EXPANSION_DEPTH) {
            return;
        }
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!destroyed && target == pendingDepthTarget) {
                    maybeExpandToDepth(target);
                }
            }
        }, LAYER2_STEP_DELAY_MS);
    }

    private List<CourseNetwork.Person> collectFrontierPeople(int frontierDepth) {
        List<CourseNetwork.Person> candidates = new ArrayList<CourseNetwork.Person>();
        if (ownCourseIds.isEmpty() || sharedByCourse.isEmpty()) return candidates;
        CourseNetwork cursor = new CourseNetwork(selfId, ownCourseIds, snapshotCopy());
        CourseNetwork.Batch batch;
        do {
            batch = cursor.advance(frontierDepth);
            for (CourseNetwork.Connection conn : batch.rows) {
                if (conn.depth == frontierDepth && !checkedPeople.contains(conn.person.id)) {
                    candidates.add(conn.person);
                }
            }
        } while (batch.nextDepth != 0 && batch.nextDepth <= frontierDepth);
        return candidates;
    }

    private int countReachableUpTo(int maxDepth) {
        if (ownCourseIds.isEmpty() || sharedByCourse.isEmpty()) return 0;
        CourseNetwork cursor = new CourseNetwork(selfId, ownCourseIds, snapshotCopy());
        int count = 0;
        CourseNetwork.Batch batch;
        do {
            batch = cursor.advance(maxDepth);
            count += batch.rows.size();
        } while (batch.nextDepth != 0 && batch.nextDepth <= maxDepth);
        return count;
    }

    private void expandCandidateQueue(final int token, final List<CourseNetwork.Person> candidates,
                                      final int index, final ArrayDeque<String> discoveredCourses,
                                      final int targetDepth) {
        if (!isTokenActive(token)) return;
        if (index >= candidates.size() || sharedByCourse.size() + discoveredCourses.size() >= MAX_TOTAL_COURSES) {
            List<String> newCourses = new ArrayList<String>(discoveredCourses);
            fetchRosterQueue(token, newCourses, 0, false, new Runnable() {
                @Override
                public void run() {
                    if (!isTokenActive(token)) return;
                    loadedDepth = Math.max(loadedDepth, targetDepth);
                    setBusy(false);
                    rebindNetworkView(networkView.getSelectedDepth());
                    int totalPeople = countReachableUpTo(loadedDepth);
                    summaryView.setText("第 " + loadedDepth + " 层完成 · 授权展开 "
                            + authorizedExpandedTotal + " 人，跳过未开觅Ta/受限 "
                            + skippedPrivacyTotal + " 人 · 当前可见 " + totalPeople + " 人");
                    continuePendingExpansion();
                }
            });
            return;
        }
        final CourseNetwork.Person candidate = candidates.get(index);
        checkedPeople.add(candidate.id);
        summaryView.setText("核验觅Ta 共享权限 " + (index + 1) + "/" + candidates.size()
                + "：" + candidate.name);

        checkMitaOptIn(token, candidate, new Runnable() {
            @Override
            public void run() {
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        expandCandidateQueue(token, candidates, index + 1, discoveredCourses, targetDepth);
                    }
                }, LAYER2_STEP_DELAY_MS);
            }
        }, discoveredCourses);
    }

    private void checkMitaOptIn(final int token, final CourseNetwork.Person candidate,
                                final Runnable nextCandidate, final ArrayDeque<String> discoveredCourses) {
        HashMap<String, String> params = new HashMap<String, String>();
        params.put("action", "getSettings");
        params.put("step", "getMITA");
        params.put("userId", schoolCode + "_" + candidate.id);
        params.put("usertype", "STU");
        sendRequest(serviceBase + "/wap/wapController.jsp", "POST", params,
                "QX_MITA_OPT_" + candidate.id, new b.f() {
                    @Override
                    public void callback(final String raw) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isTokenActive(token)) return;
                                boolean optedIn = false;
                                try {
                                    optedIn = "1".equals(new JSONObject(raw).optString("state").trim());
                                } catch (Exception ignored) {
                                }
                                if (!optedIn) {
                                    skippedPrivacyTotal++;
                                    nextCandidate.run();
                                    return;
                                }
                                checkBlacklistThenFetchCourses(token, candidate, nextCandidate, discoveredCourses);
                            }
                        });
                    }

                    @Override
                    public void callbackError(Exception exc) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isTokenActive(token)) return;
                                skippedPrivacyTotal++;
                                nextCandidate.run();
                            }
                        });
                    }

                    @Override
                    public boolean validate(String raw) {
                        return true;
                    }
                });
    }

    private void checkBlacklistThenFetchCourses(final int token, final CourseNetwork.Person candidate,
                                                final Runnable nextCandidate,
                                                final ArrayDeque<String> discoveredCourses) {
        HashMap<String, String> params = new HashMap<String, String>();
        params.put("action", "judgeBlackList");
        params.put("userId", boundUserId);
        params.put("usertype", userType);
        params.put("touserId", schoolCode + "_" + candidate.id);
        params.put("tousertype", "STU");
        sendRequest(serviceBase + "/wap/wapController.jsp", "GET", params,
                "QX_MITA_BLK_" + candidate.id, new b.f() {
                    @Override
                    public void callback(final String raw) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isTokenActive(token)) return;
                                boolean allowed = false;
                                try {
                                    String flag = new JSONObject(raw).optString("flag").trim();
                                    allowed = "0".equals(flag) || isBlank(flag);
                                } catch (Exception ignored) {
                                }
                                if (!allowed) {
                                    skippedPrivacyTotal++;
                                    nextCandidate.run();
                                    return;
                                }
                                fetchAuthorizedPersonCourses(token, candidate, nextCandidate, discoveredCourses);
                            }
                        });
                    }

                    @Override
                    public void callbackError(Exception exc) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isTokenActive(token)) return;
                                skippedPrivacyTotal++;
                                nextCandidate.run();
                            }
                        });
                    }

                    @Override
                    public boolean validate(String raw) {
                        return true;
                    }
                });
    }

    private void fetchAuthorizedPersonCourses(final int token, final CourseNetwork.Person candidate,
                                              final Runnable nextCandidate,
                                              final ArrayDeque<String> discoveredCourses) {
        HashMap<String, String> params = buildScheduleParams(candidate.id, "STU", activeSemester);
        sendRequest(serviceBase + "/wap/wapController.jsp", "GET", params,
                "QX_MITA_KB_" + candidate.id, new b.f() {
                    @Override
                    public void callback(final String raw) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isTokenActive(token)) return;
                                String normalized = normalizeScheduleResponse(raw, candidate.id, false);
                                List<String> extracted = new ArrayList<String>();
                                extractCoursesFromScheduleJson(normalized, extracted, true);
                                if (!extracted.isEmpty()) {
                                    authorizedExpandedTotal++;
                                    for (String skbj : extracted) {
                                        if (!sharedByCourse.containsKey(skbj)
                                                && !discoveredCourses.contains(skbj)
                                                && sharedByCourse.size() + discoveredCourses.size() < MAX_TOTAL_COURSES) {
                                            discoveredCourses.add(skbj);
                                        }
                                    }
                                }
                                nextCandidate.run();
                            }
                        });
                    }

                    @Override
                    public void callbackError(Exception exc) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isTokenActive(token)) return;
                                nextCandidate.run();
                            }
                        });
                    }

                    @Override
                    public boolean validate(String raw) {
                        return true;
                    }
                });
    }

    private HashMap<String, String> buildScheduleParams(String shortStudentId, String role, String semester) {
        HashMap<String, String> params = new HashMap<String, String>();
        params.put("action", "getKb");
        params.put("step", "kbdetail_bz");
        params.put("bjdm", "");
        params.put("jsdm", "");
        params.put("xnxq", semester);
        params.put("week", "");
        params.put("usertype", role);
        if ("0".equals(d.c)) {
            params.put("userid", shortStudentId);
        } else {
            params.put("userId", schoolCode + "_" + shortStudentId);
            params.put("channel", "jrkb");
        }
        return params;
    }

    private HashMap<String, String> buildRosterParams(String skbj) {
        String xn = activeSemester.length() >= 4 ? activeSemester.substring(0, 4) : activeSemester;
        String xq = activeSemester.length() > 4 ? activeSemester.substring(4) : "";
        HashMap<String, String> params = new HashMap<String, String>();
        params.put("userId", boundUserId);
        params.put("usertype", userType);
        params.put("action", "getKb");
        params.put("step", "skbjmc");
        params.put("skbj", skbj);
        params.put("xnxq", activeSemester);
        params.put("xn", xn);
        params.put("xq", xq);
        return params;
    }

    private String normalizeScheduleResponse(String raw, String shortStudentId, boolean isTeacher) {
        if (isBlank(raw)) return "";
        if ("0".equals(d.c)) {
            try {
                return m.f(raw, schoolCode, shortStudentId, isTeacher);
            } catch (Throwable ignored) {
            }
        }
        return raw;
    }

    private void sendRequest(String url, String method, Map<String, String> params,
                             String tag, final b.f callback) {
        final int requestToken = activeToken;
        final boolean[] settled = new boolean[]{false};
        final Runnable watchdog = new Runnable() {
            @Override
            public void run() {
                if (!settled[0] && isTokenActive(requestToken)) {
                    settled[0] = true;
                    callback.callbackError(new Exception("请求超时"));
                }
            }
        };
        main.postDelayed(watchdog, REQUEST_TIMEOUT_MS);
        try {
            b req = new b(host, "1");
            req.B(url);
            req.y(params);
            req.A(method);
            req.v(new b.f() {
                @Override
                public void callback(final String str) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            main.removeCallbacks(watchdog);
                            if (!settled[0]) {
                                settled[0] = true;
                                callback.callback(str);
                            }
                        }
                    });
                }

                @Override
                public void callbackError(final Exception exc) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            main.removeCallbacks(watchdog);
                            if (!settled[0]) {
                                settled[0] = true;
                                callback.callbackError(exc);
                            }
                        }
                    });
                }

                @Override
                public boolean validate(String str) {
                    return callback.validate(str);
                }
            });
            TimetableHooks.sendSilent(req, host, tag, b.e.a);
        } catch (final Throwable t) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    main.removeCallbacks(watchdog);
                    if (!settled[0]) {
                        settled[0] = true;
                        callback.callbackError(new Exception(t));
                    }
                }
            });
        }
    }

    private Map<String, List<CourseNetwork.Person>> snapshotCopy() {
        Map<String, List<CourseNetwork.Person>> copy = new LinkedHashMap<String, List<CourseNetwork.Person>>();
        for (Map.Entry<String, List<CourseNetwork.Person>> entry : sharedByCourse.entrySet()) {
            copy.put(entry.getKey(), Collections.unmodifiableList(new ArrayList<CourseNetwork.Person>(entry.getValue())));
        }
        return Collections.unmodifiableMap(copy);
    }

    private void rebindNetworkView(int preferredDepth) {
        networkView.bind(selfId, new ArrayList<String>(ownCourseIds), snapshotCopy(), preferredDepth);
    }

    private static String shortId(String raw, String school) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (!isBlank(school) && trimmed.startsWith(school + "_")) {
            return trimmed.substring(school.length() + 1);
        }
        int underscore = trimmed.indexOf('_');
        return underscore >= 0 ? trimmed.substring(underscore + 1) : trimmed;
    }

    private static String firstNonBlank(JSONObject obj, String... keys) {
        for (String key : keys) {
            String value = obj.optString(key, "").trim();
            if (!isBlank(value)) return value;
        }
        return "";
    }

    private static String trimTrailingSlash(String s) {
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String errorText(Exception exc) {
        return exc == null || isBlank(exc.getMessage()) ? "网络或解析异常" : exc.getMessage();
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty() || "null".equalsIgnoreCase(s.trim());
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }
}
