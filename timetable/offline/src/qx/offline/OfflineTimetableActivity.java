package qx.offline;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.StringJoiner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class OfflineTimetableActivity extends Activity {
    private static final int PICK_FILE = 1;
    private static final int INK = 0xff292620;
    private static final int MUTED = 0xff64594c;
    private static final int ACCENT = 0xff9d422a;
    private static final int PAPER = 0xffefe4d4;
    private static final String[] DAYS = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
    private static final ExecutorService FILES = Executors.newSingleThreadExecutor();

    private TimetableStore store;
    private List<JSONObject> weeks = new ArrayList<>();
    private int selected;
    private Button importButton;
    private Button previous;
    private Button next;
    private Button chooser;
    private TextView status;
    private LinearLayout columns;
    private HorizontalScrollView grid;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new TimetableStore(getNoBackupFilesDir());
        buildScreen();
        String savedWeek = state == null ? null : state.getString("week");
        load(null, savedWeek);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (!weeks.isEmpty()) state.putString("week", TimetableStore.key(weeks.get(selected)));
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(dp(20), dp(16), dp(20), dp(24));
        scroll.addView(screen);
        setContentView(scroll);

        TextView title = text("离线课表", 34, INK);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        screen.addView(title);
        importButton = button("导入课表", view -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(pick, PICK_FILE);
        });
        screen.addView(importButton);

        LinearLayout navigation = new LinearLayout(this);
        previous = button("上一周", view -> showWeek(selected - 1));
        chooser = button("选择周次", view -> chooseWeek());
        next = button("下一周", view -> showWeek(selected + 1));
        navigation.addView(previous);
        navigation.addView(chooser, new LinearLayout.LayoutParams(0, -2, 1));
        navigation.addView(next);
        screen.addView(navigation);

        status = text("正在读取本地课表…", 14, MUTED);
        status.setPadding(0, dp(8), 0, dp(12));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        screen.addView(status);

        grid = new HorizontalScrollView(this);
        columns = new LinearLayout(this);
        grid.addView(columns);
        screen.addView(grid);
        navigation.setVisibility(View.GONE);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FILE || result != RESULT_OK || data == null || data.getData() == null) return;
        String current = weeks.isEmpty() ? null : TimetableStore.key(weeks.get(selected));
        load(data.getData(), current);
    }

    private void load(Uri source, String preferred) {
        importButton.setEnabled(false);
        FILES.execute(() -> {
            try {
                List<JSONObject> loaded;
                if (source == null) {
                    loaded = store.read();
                } else {
                    try (InputStream input = getContentResolver().openInputStream(source)) {
                        if (input == null) throw new IOException("无法打开文件");
                        loaded = store.merge(input);
                    }
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    importButton.setEnabled(true);
                    weeks = loaded;
                    weeks.sort(Comparator.comparing((JSONObject week) -> week.optString("semester"))
                            .thenComparingInt(week -> week.optInt("week")));
                    if (weeks.isEmpty()) {
                        status.setText("导入本人课表文件，即可断网查看。");
                    } else {
                        showWeek(initialWeek(preferred));
                    }
                    if (source != null) Toast.makeText(this, "课表已保存", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception invalid) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    importButton.setEnabled(true);
                    if (source == null) {
                        status.setText("无法读取本地课表。");
                    } else {
                        Toast.makeText(this, "导入失败，请检查课表 JSON 文件。", Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private int initialWeek(String preferred) {
        String today = LocalDate.now().toString();
        int current = weeks.size() - 1;
        for (int index = 0; index < weeks.size(); index++) {
            JSONObject week = weeks.get(index);
            if (TimetableStore.key(week).equals(preferred)) return index;
            String start = week.optString("start_date");
            String end = week.optString("end_date");
            if (!start.isEmpty() && start.compareTo(today) <= 0 && end.compareTo(today) >= 0) current = index;
        }
        return current;
    }

    private void chooseWeek() {
        String[] labels = new String[weeks.size()];
        for (int index = 0; index < weeks.size(); index++) labels[index] = weekLabel(weeks.get(index));
        new AlertDialog.Builder(this).setTitle("选择学期和周次")
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    showWeek(index);
                    dialog.dismiss();
                }).setNegativeButton("取消", null).show();
    }

    private void showWeek(int index) {
        if (index < 0 || index >= weeks.size()) return;
        selected = index;
        JSONObject week = weeks.get(index);
        ((View) chooser.getParent()).setVisibility(View.VISIBLE);
        chooser.setText("第 " + week.optInt("week") + " 周");
        previous.setEnabled(index > 0);
        next.setEnabled(index + 1 < weeks.size());
        String start = week.optString("start_date");
        String end = week.optString("end_date");
        String dates = start.isEmpty() || end.isEmpty() ? "" : " · " + start + " 至 " + end;
        status.setText(weekLabel(week) + dates);

        columns.removeAllViews();
        JSONObject days = week.optJSONObject("days");
        for (int day = 0; day < DAYS.length; day++) {
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setPadding(dp(10), dp(8), dp(10), dp(12));
            TextView label = text(DAYS[day], 16, ACCENT);
            if (Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
            column.addView(label);
            JSONArray courses = days.optJSONArray(Integer.toString(day + 1));
            if (courses.length() == 0) column.addView(text("无课", 14, MUTED));
            for (int position = 0; position < courses.length(); position++) {
                addCourse(column, courses.optJSONObject(position));
            }
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(128), -1);
            size.setMarginEnd(dp(4));
            columns.addView(column, size);
        }
        grid.scrollTo(0, 0);
    }

    private void addCourse(LinearLayout column, JSONObject course) {
        JSONArray periods = course.optJSONArray("periods");
        StringJoiner numbers = new StringJoiner("、", "第 ", " 节");
        for (int i = 0; i < periods.length(); i++) numbers.add(periods.optString(i));
        String name = course.optString("name");
        StringJoiner details = new StringJoiner("\n").add(numbers.toString());
        for (String field : new String[] {"room", "teacher"}) {
            String value = course.optString(field);
            if (!value.isEmpty()) details.add(value);
        }
        Button card = button(name + "\n" + details, view -> {
            String note = course.optString("note");
            new AlertDialog.Builder(this).setTitle(name)
                    .setMessage(details + (note.isEmpty() ? "" : "\n" + note))
                    .setPositiveButton("关闭", null).show();
        });
        card.setTextColor(INK);
        card.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PAPER));
        card.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        column.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    private static String weekLabel(JSONObject week) {
        return week.optString("semester") + " · 第 " + week.optInt("week") + " 周";
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private Button button(String label, View.OnClickListener action) {
        Button view = new Button(this);
        view.setAllCaps(false);
        view.setText(label);
        view.setOnClickListener(action);
        return view;
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }
}
