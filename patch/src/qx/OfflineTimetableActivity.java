package qx;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.kingosoft.activity_kb_common.bean.PersonMessage;
import com.kingosoft.activity_kb_common.ui.activity.wsxk.zx.d;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import da.b;
import t9.i0;
import t9.j0;
import t9.m;

/**
 * App 内离线课表快捷页。
 *
 * 页面只读取 {@link OwnTimetableStore} 已确认的本人课表。正常登录后的原首页/周课表
 * 仍是缓存来源；此页不伪造登录态，也不读取服务端返回之外的账号数据。
 */
public final class OfflineTimetableActivity extends Activity {
    private static final String TAG = "qx";
    private static final String[] DAY_NAMES = {
            "周一", "周二", "周三", "周四", "周五", "周六", "周日"
    };
    private static final String PACKAGE_NAME = "com.kingosoft.activity_kb_common";
    private static final String MAIN_CLASS = PACKAGE_NAME + ".ui.activity.frame.Main";
    private static final String LOGIN_CLASS = PACKAGE_NAME + ".LoginActivity";

    private final List<Term> terms = new ArrayList<Term>();
    private Spinner semesterSpinner;
    private ArrayAdapter<Term> semesterAdapter;
    private TextView weekLabel;
    private TextView statusView;
    private Button previousButton;
    private Button nextButton;
    private Button refreshButton;
    private LinearLayout content;

    private String selectedSemester = "";
    private int selectedWeek = 1;
    private int maxWeeks = 25;
    private int requestedWeek;
    private boolean loading;
    private boolean bindingTerms;
    private long requestStartedAt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(37, 99, 86));
        setContentView(buildLayout());
        content.post(new Runnable() {
            @Override
            public void run() {
                loadFromCache(true);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (content != null && !loading && !TextUtils.isEmpty(selectedSemester)) {
            loadWeek(selectedWeek, false);
        }
    }

    private View buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(247, 244, 238));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(16), dp(20), dp(12));
        header.setBackgroundColor(Color.rgb(37, 99, 86));

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView title = text("离线课表", 24, Color.WHITE, Typeface.BOLD);
        heading.addView(title);
        TextView subtitle = text("本地缓存 · 无需等待开屏", 12,
                Color.rgb(218, 238, 231), Typeface.NORMAL);
        heading.addView(subtitle);
        header.addView(heading);

        Button fullApp = compactButton("进入完整喜鹊儿");
        fullApp.setTextColor(Color.WHITE);
        fullApp.setBackgroundColor(Color.rgb(54, 125, 110));
        fullApp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                enterFullApp();
            }
        });
        header.addView(fullApp);
        root.addView(header);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(16), dp(12), dp(16), dp(8));

        semesterSpinner = new Spinner(this);
        semesterSpinner.setMinimumHeight(dp(44));
        semesterAdapter = new ArrayAdapter<Term>(this,
                android.R.layout.simple_spinner_item, terms);
        semesterAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        semesterSpinner.setAdapter(semesterAdapter);
        LinearLayout.LayoutParams spinnerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        semesterSpinner.setLayoutParams(spinnerParams);
        semesterSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (bindingTerms || position < 0 || position >= terms.size()) return;
                Term term = terms.get(position);
                if (!term.id.equals(selectedSemester)) {
                    loadSemester(term.id, 0);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        controls.addView(semesterSpinner);

        LinearLayout weekBar = new LinearLayout(this);
        weekBar.setOrientation(LinearLayout.HORIZONTAL);
        weekBar.setGravity(Gravity.CENTER_VERTICAL);
        weekBar.setPadding(0, dp(8), 0, 0);

        previousButton = compactButton("‹");
        previousButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        previousButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                changeWeek(-1);
            }
        });
        weekBar.addView(previousButton);

        weekLabel = text("", 16, Color.rgb(40, 48, 45), Typeface.BOLD);
        weekLabel.setGravity(Gravity.CENTER);
        weekLabel.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        weekBar.addView(weekLabel);

        nextButton = compactButton("›");
        nextButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        nextButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                changeWeek(1);
            }
        });
        weekBar.addView(nextButton);
        controls.addView(weekBar);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(8), 0, 0);

        refreshButton = compactButton("刷新本周");
        refreshButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                refreshSelectedWeek();
            }
        });
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        refreshButton.setLayoutParams(refreshParams);
        actions.addView(refreshButton);

        Button fullText = compactButton("完整首页");
        fullText.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fullText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                enterFullApp();
            }
        });
        actions.addView(fullText);
        controls.addView(actions);

        statusView = text("正在读取本地缓存…", 12, Color.rgb(93, 101, 96), Typeface.NORMAL);
        statusView.setPadding(0, dp(8), 0, 0);
        controls.addView(statusView);
        root.addView(controls);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scroll.setLayoutParams(scrollParams);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(4), dp(14), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll);
        return root;
    }

    private void loadFromCache(boolean rebuildTerms) {
        PersonMessage person = currentPerson();
        if (person == null) {
            showNoSession();
            return;
        }
        if (rebuildTerms) rebuildTerms(person);
        if (terms.isEmpty()) {
            if (TextUtils.isEmpty(selectedSemester)) selectedSemester = safe(person.xnxq);
            if (TextUtils.isEmpty(selectedSemester)) {
                showEmpty("尚未同步学期列表", "请先进入完整喜鹊儿并正常查询一次课表。");
                return;
            }
            terms.add(new Term(selectedSemester, selectedSemester, true));
            bindingTerms = true;
            semesterAdapter.notifyDataSetChanged();
            semesterSpinner.setSelection(0, false);
            bindingTerms = false;
        }
        loadSemester(selectedSemester, 0);
    }

    private void rebuildTerms(PersonMessage person) {
        String previous = selectedSemester;
        JSONArray cached = OwnTimetableStore.listAvailableSemesters(
                this, person.xxdm, person.userid, person.usertype);
        ArrayList<Term> parsed = new ArrayList<Term>();
        if (cached != null) {
            for (int i = 0; i < cached.length(); i++) {
                JSONObject row = cached.optJSONObject(i);
                if (row == null) continue;
                String id = safe(row.optString("dm"));
                String label = safe(row.optString("mc"));
                if (TextUtils.isEmpty(id)) continue;
                if (TextUtils.isEmpty(label)) label = id;
                parsed.add(new Term(id, label, "1".equals(row.optString("dqxq"))));
            }
        }
        String active = OwnTimetableStore.resolveCurrentSemester(
                this, person.xxdm, person.userid, person.usertype);
        if (TextUtils.isEmpty(active)) active = safe(person.xnxq);
        boolean present = false;
        for (Term term : parsed) {
            if (term.id.equals(active)) present = true;
        }
        if (!TextUtils.isEmpty(active) && !present) {
            parsed.add(0, new Term(active, active, true));
        }
        if (parsed.isEmpty()) return;

        bindingTerms = true;
        terms.clear();
        terms.addAll(parsed);
        if (TextUtils.isEmpty(previous)) previous = active;
        int selected = 0;
        for (int i = 0; i < terms.size(); i++) {
            Term term = terms.get(i);
            if (!TextUtils.isEmpty(previous) && term.id.equals(previous)) {
                selected = i;
                break;
            }
            if (TextUtils.isEmpty(previous) && term.active) selected = i;
        }
        semesterAdapter.notifyDataSetChanged();
        semesterSpinner.setSelection(selected, false);
        selectedSemester = terms.get(selected).id;
        bindingTerms = false;
    }

    private void loadSemester(String semester, int requested) {
        PersonMessage person = currentPerson();
        if (person == null) {
            showNoSession();
            return;
        }
        selectedSemester = safe(semester);
        if (TextUtils.isEmpty(selectedSemester)) {
            showEmpty("尚未同步学期列表", "请先进入完整喜鹊儿并正常查询一次课表。");
            return;
        }
        maxWeeks = OwnTimetableStore.readMaxWeeks(
                this, person.xxdm, person.userid, person.usertype, selectedSemester);
        if (maxWeeks < 1) maxWeeks = 25;

        int week = requested;
        if (week <= 0) {
            OwnTimetableStore.Request current = OwnTimetableStore.request(
                    this, person.xxdm, person.userid, person.usertype, selectedSemester, 0);
            String body = OwnTimetableStore.read(this, current, new Date());
            int cachedWeek = parseWeek(body);
            if (cachedWeek > 0) {
                week = cachedWeek;
            } else {
                java.util.Set<Integer> weeks = OwnTimetableStore.listCachedWeeks(
                        this, person.xxdm, person.userid, person.usertype, selectedSemester);
                week = weeks.isEmpty() ? 1 : weeks.iterator().next();
            }
        }
        selectedWeek = Math.max(1, Math.min(week, maxWeeks));
        loadWeek(selectedWeek, false);
    }

    private void loadWeek(int week, boolean userAction) {
        PersonMessage person = currentPerson();
        if (person == null) {
            showNoSession();
            return;
        }
        if (week < 1 || week > maxWeeks) return;
        selectedWeek = week;
        updateWeekControls();
        OwnTimetableStore.Request request = OwnTimetableStore.request(
                this, person.xxdm, person.userid, person.usertype, selectedSemester, week);
        String body = OwnTimetableStore.read(this, request, new Date());
        if (body == null) {
            String title = "第 " + week + " 周尚未缓存";
            showEmpty(title, "可点「刷新本周」联网获取；其余已缓存周次仍可离线查看。");
            if (userAction) {
                Toast.makeText(this, title, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        renderSchedule(body);
    }

    private void renderSchedule(String body) {
        JSONObject schedule;
        try {
            schedule = new JSONObject(body);
        } catch (Exception invalid) {
            showEmpty("课表缓存无法解析", "可在完整喜鹊儿中重新查询后覆盖本周缓存。");
            return;
        }
        int week = safeInt(schedule.optString("zc"), selectedWeek);
        int semesterWeeks = safeInt(schedule.optString("maxzc"), maxWeeks);
        int maxPeriods = Math.max(1, safeInt(schedule.optString("maxjc"), 1));
        if (semesterWeeks >= week && semesterWeeks <= 60) maxWeeks = semesterWeeks;
        selectedWeek = week > 0 ? week : selectedWeek;
        updateWeekControls();

        content.removeAllViews();
        String range = safe(schedule.optString("qssj"));
        String rangeEnd = safe(schedule.optString("jssj"));
        if (!TextUtils.isEmpty(range) || !TextUtils.isEmpty(rangeEnd)) {
            TextView period = text("第 " + selectedWeek + " 周  " + range
                    + (TextUtils.isEmpty(rangeEnd) ? "" : " — " + rangeEnd),
                    13, Color.rgb(76, 86, 81), Typeface.NORMAL);
            period.setPadding(dp(4), dp(6), dp(4), dp(8));
            content.addView(period);
        }

        for (int day = 1; day <= 7; day++) {
            JSONArray courses = schedule.optJSONArray("week" + day);
            addDayCard(day, courses, maxPeriods);
        }
        PersonMessage person = currentPerson();
        if (person == null) {
            showNoSession();
            return;
        }
        long updatedAt = OwnTimetableStore.readUpdatedAtMs(
                this, OwnTimetableStore.request(this, person.xxdm, person.userid,
                        person.usertype, selectedSemester, selectedWeek), new Date());
        String time = updatedAt > 0
                ? new SimpleDateFormat("MM-dd HH:mm", Locale.ROOT).format(new Date(updatedAt))
                : "本地缓存";
        statusView.setText("本地数据 · " + time + " · 共 " + maxWeeks + " 周");
        statusView.setTextColor(Color.rgb(70, 112, 98));
    }

    private void addDayCard(int day, JSONArray source, int maxPeriods) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackgroundColor(Color.WHITE);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(0, dp(5), 0, dp(5));
        card.setLayoutParams(cardParams);

        TextView heading = text(DAY_NAMES[day - 1], 17, Color.rgb(37, 99, 86), Typeface.BOLD);
        card.addView(heading);

        ArrayList<JSONObject> courses = new ArrayList<JSONObject>();
        if (source != null) {
            for (int i = 0; i < source.length(); i++) {
                JSONObject course = source.optJSONObject(i);
                if (course != null) courses.add(course);
            }
        }
        Collections.sort(courses, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject left, JSONObject right) {
                int leftPeriod = firstPeriod(left);
                int rightPeriod = firstPeriod(right);
                if (leftPeriod != rightPeriod) return leftPeriod < rightPeriod ? -1 : 1;
                return safe(left.optString("kcmc")).compareTo(safe(right.optString("kcmc")));
            }
        });

        if (courses.isEmpty()) {
            TextView free = text("无课", 14, Color.rgb(142, 150, 145), Typeface.NORMAL);
            free.setPadding(0, dp(8), 0, dp(2));
            card.addView(free);
        } else {
            for (JSONObject course : courses) {
                card.addView(courseRow(course, maxPeriods));
            }
        }
        content.addView(card);
    }

    private View courseRow(final JSONObject course, int maxPeriods) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(10), dp(9), dp(10), dp(9));
        row.setBackgroundColor(Color.rgb(239, 247, 243));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(5), 0, 0);
        row.setLayoutParams(params);
        row.setClickable(true);

        String name = safe(course.optString("kcmc"));
        if (TextUtils.isEmpty(name)) name = "未命名课程";
        row.addView(text(name, 15, Color.rgb(34, 46, 41), Typeface.BOLD));

        ArrayList<String> meta = new ArrayList<String>();
        String periods = periodText(course);
        if (!TextUtils.isEmpty(periods)) {
            meta.add("第 " + periods + " 节" + (maxPeriods > 0 ? " / 共 " + maxPeriods + " 节" : ""));
        }
        addIfPresent(meta, safe(course.optString("rkjs")));
        addIfPresent(meta, safe(course.optString("skdd")));
        addIfPresent(meta, safe(course.optString("skbj")));
        if (!meta.isEmpty()) {
            row.addView(text(TextUtils.join(" · ", meta), 12,
                    Color.rgb(81, 102, 93), Typeface.NORMAL));
        }
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showCourseDetails(course);
            }
        });
        return row;
    }

    private void showCourseDetails(JSONObject course) {
        StringBuilder body = new StringBuilder();
        appendLine(body, "课程", safe(course.optString("kcmc")));
        appendLine(body, "教师", safe(course.optString("rkjs")));
        appendLine(body, "地点", safe(course.optString("skdd")));
        appendLine(body, "节次", periodText(course));
        appendLine(body, "教学班", safe(course.optString("skbj")));
        appendLine(body, "课程编号", safe(course.optString("kcid")));
        Iterator<String> keys = course.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if ("kcmc".equals(key) || "rkjs".equals(key) || "skdd".equals(key)
                    || "jcdm".equals(key) || "jcxx".equals(key) || "skbj".equals(key)
                    || "kcid".equals(key)) {
                continue;
            }
            Object value = course.opt(key);
            if (value == null || value == JSONObject.NULL) continue;
            String text = String.valueOf(value).trim();
            if (!text.isEmpty() && !"{}".equals(text) && !"[]".equals(text)) {
                appendLine(body, key, text);
            }
        }
        if (body.length() == 0) body.append("缓存中没有更多课程字段。");
        new AlertDialog.Builder(this)
                .setTitle("课程详情")
                .setMessage(body.toString().trim())
                .setPositiveButton("关闭", null)
                .show();
    }

    private void refreshSelectedWeek() {
        final PersonMessage person = currentPerson();
        if (person == null) {
            showNoSession();
            return;
        }
        if (loading) return;
        if (!i0.c(this)) {
            Toast.makeText(this, "当前无网络，已显示本地缓存", Toast.LENGTH_SHORT).show();
            return;
        }
        if (TextUtils.isEmpty(person.serviceUrl) || TextUtils.isEmpty(person.userid)) {
            Toast.makeText(this, "登录会话未就绪，请先进入完整喜鹊儿", Toast.LENGTH_SHORT).show();
            return;
        }
        final OwnTimetableStore.Request slot = OwnTimetableStore.request(
                this, person.xxdm, person.userid, person.usertype, selectedSemester, selectedWeek);
        if (slot == null) {
            Toast.makeText(this, "学期或周次无效", Toast.LENGTH_SHORT).show();
            return;
        }

        loading = true;
        requestStartedAt = System.currentTimeMillis();
        requestedWeek = selectedWeek;
        refreshButton.setEnabled(false);
        refreshButton.setText("刷新中…");
        statusView.setText("正在使用喜鹊儿原请求链刷新第 " + selectedWeek + " 周…");
        statusView.setTextColor(Color.rgb(145, 105, 33));

        final boolean direct = "0".equals(d.c);
        final boolean teacher = "TEA".equals(person.usertype);
        final String shortUser = person.userid.substring(person.userid.indexOf('_') + 1);
        HashMap<String, String> input = new HashMap<String, String>();
        input.put("action", "getKb");
        input.put("step", "kbdetail_bz");
        input.put("bjdm", "");
        input.put("jsdm", "");
        input.put("xnxq", selectedSemester);
        input.put("week", Integer.toString(selectedWeek));
        input.put("usertype", person.usertype);
        if (direct) {
            input.put("userid", shortUser);
        } else {
            input.put("userId", person.userid);
            input.put("channel", "jrkb");
        }

        try {
            final b request = new b(this, "1");
            request.B(person.serviceUrl + "/wap/wapController.jsp");
            request.y(input);
            request.A("GET");
            request.v(new b.f() {
                @Override
                public void callback(String raw) {
                    onRefreshResponse(slot, person, raw, direct, teacher, shortUser);
                }

                @Override
                public void callbackError(Exception error) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            finishRefresh(false, "刷新失败；本地缓存保持不变");
                        }
                    });
                }

                @Override
                public boolean validate(String raw) {
                    return raw != null && raw.trim().startsWith("{");
                }
            });
            TimetableHooks.recordOwnInput(request, input);
            TimetableHooks.refreshOwnTimetableSilently(request, this, "OFFLINE_KB", b.e.a);
        } catch (Throwable failed) {
            finishRefresh(false, "请求链不可用；本地缓存保持不变");
        }
    }

    private void onRefreshResponse(final OwnTimetableStore.Request slot, final PersonMessage person,
                                   String raw, final boolean direct, final boolean teacher,
                                   final String shortUser) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                String response = raw;
                try {
                    if (direct) {
                        response = m.f(raw, person.xxdm, shortUser, teacher);
                    }
                    JSONObject object = new JSONObject(response);
                    if (direct && !object.has("bz")) object.put("bz", new JSONArray());
                    response = object.toString();
                    if (!OwnTimetableStore.isCurrent(OfflineTimetableActivity.this, slot)) {
                        finishRefresh(false, "账号或登录状态已变化，忽略旧响应");
                        return;
                    }
                    String displayed = OwnTimetableStore.read(
                            OfflineTimetableActivity.this, slot, new Date());
                    boolean changed = OwnTimetableStore.rememberChanged(
                            OfflineTimetableActivity.this, slot, displayed, response, new Date());
                    if (changed || OwnTimetableStore.read(
                            OfflineTimetableActivity.this, slot, new Date()) != null) {
                        OwnSemesterPrefetch.afterQuery(
                                OfflineTimetableActivity.this, slot, selectedSemester, response);
                        loadWeek(requestedWeek, false);
                        finishRefresh(true, changed ? "第 " + requestedWeek + " 周已更新"
                                : "已是最新，页面使用本地缓存");
                    } else {
                        finishRefresh(false, "响应未通过课表校验；本地缓存保持不变");
                    }
                } catch (Throwable invalid) {
                    finishRefresh(false, "刷新响应无法解析；本地缓存保持不变");
                }
            }
        });
    }

    private void finishRefresh(boolean success, String message) {
        loading = false;
        refreshButton.setEnabled(true);
        refreshButton.setText("刷新本周");
        long elapsed = Math.max(0, System.currentTimeMillis() - requestStartedAt);
        statusView.setText(message + " · " + elapsed + "ms");
        statusView.setTextColor(success ? Color.rgb(48, 126, 91) : Color.rgb(158, 83, 58));
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void changeWeek(int delta) {
        int target = selectedWeek + delta;
        if (target < 1 || target > maxWeeks) {
            Toast.makeText(this, "已到周次边界", Toast.LENGTH_SHORT).show();
            return;
        }
        loadWeek(target, true);
    }

    private void updateWeekControls() {
        weekLabel.setText("第 " + selectedWeek + " 周 / 共 " + maxWeeks + " 周");
        previousButton.setEnabled(selectedWeek > 1);
        nextButton.setEnabled(selectedWeek < maxWeeks);
    }

    private void showNoSession() {
        content.removeAllViews();
        weekLabel.setText("未登录");
        statusView.setText("没有可用的本地登录会话");
        statusView.setTextColor(Color.rgb(158, 83, 58));
        showEmpty("需要先登录一次喜鹊儿", "正常登录并查询课表后，这个快捷页才能在断网时直接读取缓存。");
    }

    private void showEmpty(String titleText, String detail) {
        content.removeAllViews();
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(22), dp(28), dp(22), dp(28));
        panel.setBackgroundColor(Color.WHITE);
        TextView title = text(titleText, 18, Color.rgb(37, 99, 86), Typeface.BOLD);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.addView(title);
        TextView message = text(detail, 14, Color.rgb(97, 105, 100), Typeface.NORMAL);
        message.setGravity(Gravity.CENTER_HORIZONTAL);
        message.setPadding(0, dp(10), 0, 0);
        panel.addView(message);
        Button open = compactButton("打开完整喜鹊儿");
        open.setGravity(Gravity.CENTER);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                enterFullApp();
            }
        });
        LinearLayout.LayoutParams openParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        openParams.gravity = Gravity.CENTER_HORIZONTAL;
        openParams.setMargins(0, dp(18), 0, 0);
        panel.addView(open, openParams);
        content.addView(panel);
    }

    private void enterFullApp() {
        PersonMessage person = currentPerson();
        String target = person == null ? LOGIN_CLASS : MAIN_CLASS;
        try {
            Intent intent = new Intent();
            intent.setClassName(PACKAGE_NAME, target);
            startActivity(intent);
        } catch (Throwable unavailable) {
            try {
                Intent launch = getPackageManager().getLaunchIntentForPackage(PACKAGE_NAME);
                if (launch != null) {
                    startActivity(launch);
                    return;
                }
            } catch (Throwable ignored) {
            }
            Toast.makeText(this, "无法打开完整喜鹊儿", Toast.LENGTH_SHORT).show();
        }
    }

    private PersonMessage currentPerson() {
        TimetableHooks.ensureHydrated(this);
        PersonMessage person = j0.a;
        if (person == null || TextUtils.isEmpty(person.userid)
                || TextUtils.isEmpty(person.xxdm) || TextUtils.isEmpty(person.usertype)) {
            return null;
        }
        String topic = getSharedPreferences("AllTopic", 0).getString("topic", "null");
        String loginJson = new q7.a(this).E();
        return "1".equals(topic) && !TextUtils.isEmpty(loginJson) ? person : null;
    }

    private static void appendLine(StringBuilder body, String label, String value) {
        if (TextUtils.isEmpty(value)) return;
        body.append(label).append("：").append(value).append('\n');
    }

    private static void addIfPresent(List<String> values, String value) {
        if (!TextUtils.isEmpty(value)) values.add(value);
    }

    private static int parseWeek(String body) {
        if (body == null) return 0;
        try {
            return safeInt(new JSONObject(body).optString("zc"), 0);
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static int firstPeriod(JSONObject course) {
        String value = safe(course.optString("jcdm"));
        if (TextUtils.isEmpty(value)) value = safe(course.optString("jcxx"));
        int result = 999;
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch >= '0' && ch <= '9') {
                digits.append(ch);
            } else if (digits.length() > 0) {
                break;
            }
        }
        if (digits.length() > 0) {
            try {
                result = Integer.parseInt(digits.toString());
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }

    private static String periodText(JSONObject course) {
        String dm = safe(course.optString("jcdm"));
        if (!TextUtils.isEmpty(dm)) return dm;
        return safe(course.optString("jcxx"));
    }

    private static int safeInt(String value, int fallback) {
        try {
            return Integer.parseInt(value == null ? "" : value.trim());
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    private static String safe(String value) {
        if (value == null) return "";
        String trimmed = value.trim();
        return "null".equalsIgnoreCase(trimmed) ? "" : trimmed;
    }

    private TextView text(String value, int sp, int color, int style) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.DEFAULT, style);
        view.setLineSpacing(0, 1.15f);
        return view;
    }

    private Button compactButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        button.setMinHeight(0);
        button.setMinimumHeight(dp(40));
        button.setPadding(dp(12), dp(6), dp(12), dp(6));
        return button;
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }

    private static final class Term {
        final String id;
        final String label;
        final boolean active;

        Term(String id, String label, boolean active) {
            this.id = id;
            this.label = label;
            this.active = active;
        }

        @Override
        public String toString() {
            return label + (active ? "（当前）" : "");
        }
    }
}
