package qx.mita;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Embeddable content for the authorized 觅 TA screen. Use from the main thread. */
public final class MitaNetworkView extends LinearLayout {
    public interface OnPersonClickListener {
        void onPersonClick(CourseNetwork.Connection connection);
    }

    public interface OnDepthSelectedListener {
        void onDepthSelected(int depth);
    }

    /** Host-side row filter: 姓名/性别/专业 等条件由宿主决定，组件只负责列表。 */
    public interface RowFilter {
        boolean accept(CourseNetwork.Connection connection);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final TextView depthLabel;
    private final SeekBar slider;
    private final TextView status;
    private final ListView list;
    private final List<CourseNetwork.Connection> rows = new ArrayList<>();
    private final List<CourseNetwork.Connection> visible = new ArrayList<>();
    private String filter = "";
    private RowFilter rowFilter;
    private final ConnectionsAdapter adapter = new ConnectionsAdapter();
    private ExecutorService worker;
    private CourseNetwork network;
    private OnPersonClickListener personClickListener;
    private OnDepthSelectedListener depthSelectedListener;
    private int depth = 1;
    /** Fixed stop count. The host owns the traversal budget; discovery never widens the slider. */
    private int maxDepth = 3;
    private int nextDepth;
    private boolean dragging;
    private boolean inFlight;

    public MitaNetworkView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        int inset = Math.round(16 * getResources().getDisplayMetrics().density);
        depthLabel = new TextView(context);
        depthLabel.setTextColor(Color.parseColor("#1E2430"));
        depthLabel.setTextSize(13f);
        depthLabel.setPadding(inset, inset / 2, inset, 0);
        addView(depthLabel);

        slider = new SeekBar(context);
        slider.setId(View.generateViewId());
        depthLabel.setLabelFor(slider.getId());
        addView(slider, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    int selection = selectionFor(progress);
                    if (dragging) {
                        describeDepth(selection);
                    } else {
                        selectDepth(selection);
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                dragging = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                if (dragging) {
                    dragging = false;
                    selectDepth(selectionFor(seekBar.getProgress()));
                }
            }
        });

        status = new TextView(context);
        status.setTextColor(Color.parseColor("#6B7280"));
        status.setTextSize(12f);
        status.setPadding(inset, 0, inset, inset / 2);
        addView(status);
        list = new ListView(context);
        list.setBackgroundColor(Color.WHITE);
        list.setCacheColorHint(Color.WHITE);
        list.setDivider(new android.graphics.drawable.ColorDrawable(Color.parseColor("#ECEDF1")));
        list.setDividerHeight(1);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (personClickListener != null && position >= 0 && position < adapter.getCount()) {
                    personClickListener.onPersonClick(adapter.getItem(position));
                }
            }
        });
        addView(list, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        clear();
    }

    public void setOnPersonClickListener(OnPersonClickListener listener) {
        this.personClickListener = listener;
    }

    public void setOnDepthSelectedListener(OnDepthSelectedListener listener) {
        this.depthSelectedListener = listener;
    }

    public int getSelectedDepth() {
        return depth;
    }

    /** 本层列表的本地筛选（姓名/班级）。空串表示不过滤。 */
    public void setFilter(String text) {
        filter = text == null ? "" : text.trim().toLowerCase();
        renderRows();
    }

    /** 宿主条件筛选（姓名/性别/专业…）。null 表示不过滤。 */
    public void setRowFilter(RowFilter value) {
        rowFilter = value;
        renderRows();
    }

    /** 列表当前首个可见行，扩展后 rebind 用来别把手滑到的位置丢回顶部。 */
    public int getFirstVisiblePosition() {
        return list.getFirstVisiblePosition();
    }

    public void restoreScrollTo(int position) {
        if (position > 0 && position < adapter.getCount()) {
            list.setSelection(position);
        }
    }

    /** 本地可视化自检：直接塞几行数据，不跑遍历。 */
    public void showRowsForTest(List<CourseNetwork.Connection> connections) {
        rows.clear();
        if (connections != null) rows.addAll(connections);
        renderRows();
    }

    /** Set how many layers the slider offers. Host owns the budget (requests per layer). */
    public void setMaxDepth(int value) {
        maxDepth = Math.max(1, value);
        depth = Math.min(depth, maxDepth);
        syncSlider();
    }

    /** Supply the signed-in viewer's own courses and a viewer-scoped immutable share snapshot. */
    public void bind(String selfId, Collection<String> ownCourseIds,
                     Map<String, ? extends List<CourseNetwork.Person>> sharedByCourse) {
        bind(selfId, ownCourseIds, sharedByCourse, 1);
    }

    /** Bind a snapshot while preserving or restoring a requested depth selection. */
    public void bind(String selfId, Collection<String> ownCourseIds,
                     Map<String, ? extends List<CourseNetwork.Person>> sharedByCourse,
                     int initialDepth) {
        clear();
        int targetDepth = initialDepth == CourseNetwork.ALL_DEPTHS
                ? maxDepth
                : Math.max(1, Math.min(maxDepth, initialDepth));
        ExecutorService source = Executors.newSingleThreadExecutor();
        worker = source;
        depth = targetDepth;
        nextDepth = 1;
        inFlight = true;
        slider.setEnabled(true);
        syncSlider();
        renderRows();

        runWorker(source, () -> {
            CourseNetwork cursor = new CourseNetwork(selfId, ownCourseIds, sharedByCourse);
            postBatch(source, cursor, cursor.advance(targetDepth));
        });
    }

    /** Invoke immediately when the viewer, term or sharing permissions change. */
    public void clear() {
        if (worker != null) {
            worker.shutdownNow();
            worker = null;
        }
        main.removeCallbacksAndMessages(null);
        network = null;
        rows.clear();
        depth = 1;
        nextDepth = 0;
        dragging = false;
        inFlight = false;
        slider.setEnabled(false);
        syncSlider();
        renderRows();
        list.setSelection(0);
    }

    @Override
    protected void onDetachedFromWindow() {
        clear();
        super.onDetachedFromWindow();
    }

    private int selectionFor(int progress) {
        return Math.max(1, Math.min(maxDepth, progress + 1));
    }

    private void selectDepth(int selection) {
        depth = selection;
        syncSlider();
        renderRows();
        schedule();
        if (depthSelectedListener != null) {
            depthSelectedListener.onDepthSelected(selection);
        }
    }

    private void syncSlider() {
        if (!dragging) {
            int selected = Math.max(1, Math.min(maxDepth, depth));
            slider.setMax(maxDepth - 1);
            slider.setProgress(selected - 1);
            describeDepth(selected);
        }
    }

    private void describeDepth(int selection) {
        String label = "关系深度 " + Math.max(1, Math.min(maxDepth, selection)) + " 步";
        depthLabel.setText(label);
        slider.setContentDescription(label);
    }

    private void schedule() {
        if (inFlight || network == null || nextDepth > depth) {
            return;
        }
        ExecutorService source = worker;
        CourseNetwork cursor = network;
        int target = depth;
        inFlight = true;
        runWorker(source, () -> postBatch(source, cursor, cursor.advance(target)));
    }

    private void runWorker(ExecutorService source, Runnable task) {
        source.execute(() -> {
            try {
                task.run();
            } catch (CancellationException ignored) {
                // The host replaced or closed this view.
            } catch (RuntimeException exception) {
                main.post(() -> showError(source));
            }
        });
    }

    private void postBatch(ExecutorService source, CourseNetwork cursor, CourseNetwork.Batch batch) {
        main.post(() -> {
            if (worker != source) {
                return;
            }
            inFlight = false;
            rows.addAll(batch.rows);
            nextDepth = batch.nextDepth;
            network = nextDepth == 0 ? null : cursor;
            syncSlider();
            renderRows();
            if (network == null) {
                source.shutdown();
                worker = null;
            } else if (nextDepth <= depth) {
                main.postDelayed(this::schedule, 16);
            }
        });
    }

    private void showError(ExecutorService source) {
        if (worker == source) {
            clear();
            status.setText("同班关系暂时无法加载");
        }
    }

    private void renderRows() {
        // Connections arrive in breadth-first order: keep the prefix within the selected depth.
        int inDepth = 0;
        visible.clear();
        for (CourseNetwork.Connection connection : rows) {
            if (connection.depth > depth) {
                break;
            }
            inDepth++;
            if (!filter.isEmpty() && !connection.person.name.toLowerCase().contains(filter)) {
                continue;
            }
            if (rowFilter != null && !rowFilter.accept(connection)) {
                continue;
            }
            visible.add(connection);
        }
        adapter.notifyDataSetChanged();
        if (worker == null && rows.isEmpty()) {
            status.setText("暂无同班关系数据");
        } else if (nextDepth != 0 && nextDepth <= depth) {
            status.setText("正在查找…");
        } else if (inDepth == 0) {
            status.setText("暂无可见同学");
        } else if (visible.isEmpty()) {
            status.setText("当前条件没有匹配 · 共 " + inDepth + " 位同学，换个条件即可");
        } else if (visible.size() == inDepth) {
            status.setText(inDepth + " 位同学");
        } else {
            status.setText("匹配 " + visible.size() + " / " + inDepth + " 位同学");
        }
    }

    private final class ConnectionsAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return visible.size();
        }

        @Override
        public CourseNetwork.Connection getItem(int position) {
            return visible.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            View item = recycled;
            if (item == null) {
                item = LayoutInflater.from(parent.getContext())
                        .inflate(android.R.layout.simple_list_item_2, parent, false);
            }
            CourseNetwork.Connection connection = getItem(position);
            TextView name = item.findViewById(android.R.id.text1);
            TextView relation = item.findViewById(android.R.id.text2);
            // 每次都设：复用视图与新建视图的默认色都来自宿主主题（白底白字）
            int pad = Math.round(12 * item.getResources().getDisplayMetrics().density);
            item.setPadding(pad, pad, pad, pad);
            name.setTextColor(Color.parseColor("#1E2430"));
            name.setTextSize(16f);
            relation.setTextColor(Color.parseColor("#6B7280"));
            relation.setTextSize(12f);
            name.setText(connection.person.name);
            relation.setText(connection.via == null
                    ? "第 1 步 · 同班同学"
                    : "第 " + connection.depth + " 步 · 经 " + connection.via.name);
            return item;
        }
    }
}
