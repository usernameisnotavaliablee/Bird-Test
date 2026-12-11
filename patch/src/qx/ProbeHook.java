package qx;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 在「人已经查到」的页面上挂一个「榨干Ta」按钮 → 打开 {@link ProbeActivity} 弹窗。
 *
 * 命中页面（都在 new_kebiao 包下）：
 *   TdkbActivity          Ta的课表（收藏/取消收藏所在页）
 *   TaWeekCourseActivity  他人周课表
 *   ClassmateInfoActivity 同学信息页
 *   TeaInfoActivity       教师信息页
 *   GrxxActivity          扫码落地身份页
 *
 * 实现走 ActivityLifecycleCallbacks，不改任何官方 smali/布局——按钮是运行时加在
 * android.R.id.content 上的浮层；目标身份从宿主 Intent 的 extras 里取（就是页面自己收到的那些）。
 */
public class ProbeHook implements Application.ActivityLifecycleCallbacks {

    private static final String TAG = "qx";
    private static final String PKG = "com.kingosoft.activity_kb_common.ui.activity.new_wdjx.new_kebiao.";
    private static final Set<String> HOSTS = new HashSet<String>(Arrays.asList(
            "TdkbActivity", "TaWeekCourseActivity", "ClassmateInfoActivity",
            "TeaInfoActivity", "GrxxActivity", "CourseDetailActivity"));
    private static final String VIEW_TAG = "qx_probe_btn";
    private static final String NETWORK_VIEW_TAG = "qx_mita_network_btn";

    /** 宿主 Intent 里可能承载目标身份的键（不同入口命名不一致，全试一遍）。 */
    private static final String[] K_NAME = {"Name", "name", "xm"};
    private static final String[] K_XB = {"XB", "xb"};
    private static final String[] K_BJMC = {"BJMC", "bjmc"};
    private static final String[] K_JID = {"JID", "mJid", "jid"};
    private static final String[] K_UUID = {"otheruuid", "uuid", "mUuid", "JIDimagePath"};
    private static final String[] K_TYPE = {"usertype", "userType", "sf", "type"};

    public static void install(Context ctx) {
        try {
            Application app = (Application) ctx.getApplicationContext();
            app.registerActivityLifecycleCallbacks(new ProbeHook());
            Log.i(TAG, "ProbeHook installed");
        } catch (Throwable t) {
            Log.e(TAG, "ProbeHook install failed", t);
        }
    }

    @Override
    public void onActivityResumed(Activity a) {
        try {
            if (a == null) {
                return;
            }
            if ((PKG + "MitaNew2Activity").equals(a.getClass().getName())) {
                attachMitaNetworkPanel(a);
                return;
            }
            if (a.getIntent() == null) {
                return;
            }
            if (!isHost(a)) {
                return;
            }
            ViewGroup content = (ViewGroup) a.findViewById(android.R.id.content);
            if (content == null || content.findViewWithTag(VIEW_TAG) != null) {
                return;
            }
            TextView btn = new TextView(a);
            btn.setTag(VIEW_TAG);
            btn.setText("榨干Ta");
            btn.setTextSize(12f);
            btn.setTextColor(Color.WHITE);
            btn.setGravity(Gravity.CENTER);
            btn.setBackgroundColor(Color.parseColor("#CC7B2FBE"));
            int px = dp(a, 10);
            btn.setPadding(px, px / 2, px, px / 2);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.TOP | Gravity.END;
            lp.topMargin = dp(a, 56);
            lp.rightMargin = dp(a, 10);
            btn.setLayoutParams(lp);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Activity host = (Activity) v.getContext();
                    Log.i(TAG, "probe: open from " + host.getClass().getName());
                    ProbeActivity.open(host, buildPayload(host));
                }
            });
            content.addView(btn);
            Log.i(TAG, "probe button injected into " + a.getClass().getSimpleName());
        } catch (Throwable t) {
            Log.e(TAG, "inject failed", t);
        }
    }

    /**
     * 原版觅Ta 查找页：不另开界面，直接在页面下半部挂同班关系网（层数滑块 + 筛选 + 结果）。
     * 原版服务器查找自 2026-11-20 起返回 200 空包，这里用「按 uuid 取人」链路把查找救回来。
     */
    private static void attachMitaNetworkPanel(Activity a) {
        ViewGroup content = (ViewGroup) a.findViewById(android.R.id.content);
        if (content == null || content.findViewWithTag(NETWORK_VIEW_TAG) != null) {
            return;
        }
        MitaNetworkPanel panel;
        try {
            panel = new MitaNetworkPanel(a);
            panel.setTag(NETWORK_VIEW_TAG);
        } catch (Throwable t) {
            Log.e(TAG, "mita panel create failed", t);
            return;
        }
        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                a.getResources().getDisplayMetrics().heightPixels * 45 / 100);
        lp.gravity = Gravity.BOTTOM;
        // 挂到原版根 FrameLayout 的 picker_rel **之前**：年级滚轮是同一父容器的兄弟节点，
        // 挂在 content 里会被面板压住，滚轮和「确定」都点不到。
        ViewGroup container = content;
        try {
            View hostRoot = findById(a, "activity_mita_new2");
            if (hostRoot != null && hostRoot.getParent() instanceof FrameLayout) {
                container = (ViewGroup) hostRoot.getParent();
                container.addView(panel, 1, lp);
            } else {
                content.addView(panel, lp);
            }
        } catch (Throwable t) {
            Log.e(TAG, "mita panel embed failed", t);
            return;
        }
        // 条件监听先挂：它挂了也不影响后面的按钮接管，反之亦然
        try {
            panel.watchOriginalConditions();
        } catch (Throwable t) {
            Log.e(TAG, "mita conditions watch failed", t);
        }
        try {
            hookOriginalSearchButton(a, panel);
        } catch (Throwable t) {
            Log.e(TAG, "mita search hook failed", t);
        }
        // 三键导航条会压在面板最后一行上：给面板补一层底部内边距，让列表停在导航条上方
        int navBar = navBarHeight(a);
        if (navBar > 0) {
            panel.setPadding(0, 0, 0, navBar);
        }
        fitPanelToForm(a, container, panel, lp);
        if (a.getIntent() != null && a.getIntent().getBooleanExtra("qx_reader_probe", false)) {
            panel.postDelayed(new Runnable() {
                @Override
                public void run() {
                    panel.runReaderProbe();
                }
            }, 900);
        }
        Log.i(TAG, "mita panel embedded into " + a.getClass().getSimpleName());
    }

    /**
     * 面板高度：不能盖住原版「查 找」那一行。整屏 45% 在小屏/分屏上会把按钮压掉，
     * 所以按「内容区下方剩余空间」取小值；键盘弹出导致空间不足时先自动收起到标题栏。
     */
    private static int navBarHeight(Activity a) {
        try {
            int id = a.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            return id == 0 ? 0 : a.getResources().getDimensionPixelSize(id);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static void fitPanelToForm(final Activity a, final ViewGroup content,
                                       final MitaNetworkPanel panel,
                                       final FrameLayout.LayoutParams lp) {
        try {
            content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b,
                                           int ol, int ot, int or, int ob) {
                    applyPanelHeight(a, content, panel, lp);
                }
            });
            content.post(new Runnable() {
                @Override
                public void run() {
                    applyPanelHeight(a, content, panel, lp);
                }
            });
        } catch (Throwable t) {
            Log.e(TAG, "mita panel fit failed", t);
        }
    }

    private static void applyPanelHeight(Activity a, ViewGroup content,
                                         MitaNetworkPanel panel, FrameLayout.LayoutParams lp) {
        int contentHeight = content.getHeight();
        if (contentHeight <= 0) return;
        if (autoCollapsed == panel && !panel.isCollapsed()) {
            autoCollapsed = null;
        }
        if (panel.isCollapsed()) {
            // 用户自己收起的不管；键盘弹出时收起的，等空间够了再展开
            if (autoCollapsed == panel) {
                int room = availableBelowForm(a, content);
                if (room >= dp(a, 220)) {
                    autoCollapsed = null;
                    panel.setCollapsed(false);
                }
            }
            return;
        }
        int room = availableBelowForm(a, content);
        int cap = contentHeight * 45 / 100;
        int height;
        if (room >= dp(a, 200)) {
            height = Math.min(cap, room);
        } else if (room >= dp(a, 120)) {
            height = room;
        } else {
            autoCollapsed = panel;
            panel.setCollapsed(true);
            return;
        }
        if (lp.height != height) {
            lp.height = height;
            panel.setLayoutParams(lp);
        }
    }

    /** 原版「查 找」按钮底边以下还剩多少像素；找不到按钮时退回整屏 45%。 */
    private static int availableBelowForm(Activity a, ViewGroup content) {
        View btn = findById(a, "activity_mita_text_cz");
        if (btn == null) {
            return a.getResources().getDisplayMetrics().heightPixels * 45 / 100;
        }
        int[] origin = new int[2];
        int[] target = new int[2];
        content.getLocationOnScreen(origin);
        btn.getLocationOnScreen(target);
        int bottom = target[1] - origin[1] + btn.getHeight();
        return content.getHeight() - bottom - dp(a, 8);
    }

    private static View findById(Activity a, String idName) {
        try {
            int id = a.getResources().getIdentifier(idName, "id", a.getPackageName());
            return id == 0 ? null : a.findViewById(id);
        } catch (Throwable t) {
            return null;
        }
    }

    private static MitaNetworkPanel autoCollapsed;

    /** 原版「查 找」(activity_mita_text_cz) 改走关系网；原接口自 2026-11-20 起返 200 空包体。 */
    private static long lastSearchFire;

    private static void hookOriginalSearchButton(Activity a, final MitaNetworkPanel panel) {
        try {
            int id = a.getResources().getIdentifier(
                    "activity_mita_text_cz", "id", a.getPackageName());
            if (id == 0) {
                Log.w(TAG, "mita search button id not found");
                return;
            }
            View btn = a.findViewById(id);
            if (btn == null) {
                return;
            }
            final Runnable fire = new Runnable() {
                @Override
                public void run() {
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastSearchFire < 400) {
                        return;
                    }
                    lastSearchFire = now;
                    Log.i(TAG, "mita original search -> network");
                    panel.applyOriginalQuery();
                }
            };
            final View.OnClickListener click = new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    fire.run();
                }
            };
            // 宿主可能在 2s 后再设回自己的监听，触摸兜一层。
            // 注意：disabled 的 View 根本不会咨询 OnTouchListener，所以这里只对「能点的按钮」有效；
            // 接管期间直接吞掉事件，避免原版监听再发一轮返回 200 空包的旧请求。
            final View.OnTouchListener touch = new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent e) {
                    if (!v.isEnabled()) return false;
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            v.setPressed(true);
                            return true;
                        case MotionEvent.ACTION_UP:
                            v.setPressed(false);
                            fire.run();
                            return true;
                        case MotionEvent.ACTION_CANCEL:
                            v.setPressed(false);
                            return true;
                        default:
                            return true;
                    }
                }
            };
            Runnable rehook = new Runnable() {
                @Override
                public void run() {
                    btn.setOnClickListener(click);
                    btn.setOnTouchListener(touch);
                }
            };
            rehook.run();
            // 宿主页面数据就绪后可能重设监听，隔两拍再压一次
            btn.postDelayed(rehook, 600);
            btn.postDelayed(rehook, 2000);
            // 原版「查 找」在条件不足时是 enabled=false，点不动；姓名框的回车键当第二条入口
            hookNameEditorAction(a, fire);
            // 自检：`am start --ez qx_selftest true` 时代点一次「查 找」，验证监听是否还在
            if (a.getIntent() != null && a.getIntent().getBooleanExtra("qx_selftest", false)) {
                btn.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        btn.performClick();
                    }
                }, 1200);
            }
            Log.i(TAG, "mita original search hooked");
        } catch (Throwable t) {
            Log.e(TAG, "mita search hook failed", t);
        }
    }

    /** 姓名框（Mita_edit）按键盘动作键同样触发关系网查找。 */
    private static void hookNameEditorAction(Activity a, final Runnable fire) {
        try {
            int id = a.getResources().getIdentifier(
                    "activity_mita_edit_xm", "id", a.getPackageName());
            if (id == 0) return;
            View v = a.findViewById(id);
            if (!(v instanceof EditText)) return;
            EditText name = (EditText) v;
            name.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            name.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override
                public boolean onEditorAction(TextView tv, int actionId, KeyEvent event) {
                    boolean enter = event != null
                            && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                            && event.getAction() == KeyEvent.ACTION_DOWN;
                    if (actionId == EditorInfo.IME_ACTION_SEARCH || enter) {
                        fire.run();
                        return true;
                    }
                    return false;
                }
            });
        } catch (Throwable t) {
            Log.e(TAG, "mita name editor hook failed", t);
        }
    }

    private static boolean isHost(Activity a) {
        String cn = a.getClass().getName();
        if (!cn.startsWith(PKG)) {
            return false;
        }
        return HOSTS.contains(cn.substring(PKG.length()));
    }

    /** 把宿主页面收到的目标身份原样搬给弹窗。 */
    private static Intent buildPayload(Activity host) {
        Intent src = host.getIntent();
        Intent out = new Intent();
        out.putExtra("qx_host", host.getClass().getSimpleName());
        out.putExtra("qx_name", first(src, K_NAME));
        out.putExtra("qx_xb", first(src, K_XB));
        out.putExtra("qx_bjmc", first(src, K_BJMC));
        out.putExtra("qx_jid", first(src, K_JID));
        out.putExtra("qx_uuid", first(src, K_UUID));
        String type = first(src, K_TYPE);
        if (TextUtils.isEmpty(type)) {
            // 教师页没带身份时：有工号(gh) 或 页面是 TeaInfoActivity → 按教师试
            boolean tea = !TextUtils.isEmpty(src.getStringExtra("gh"))
                    || "TeaInfoActivity".equals(out.getStringExtra("qx_host"));
            type = tea ? "TEA" : "STU";
        }
        out.putExtra("qx_type", type);
        // 原始 extras 全量留档，弹窗里可对照
        Bundle b = src.getExtras();
        if (b != null) {
            StringBuilder sb = new StringBuilder();
            for (String k : b.keySet()) {
                Object v = b.get(k);
                sb.append(k).append('=').append(v).append('\n');
            }
            out.putExtra("qx_raw", sb.toString());
        }

        // 课程详情页：把当前课程的教学班号/学期带过去，供 getKb&step=skbjmc 探测。
        Object course = src.getParcelableExtra("course");
        out.putExtra("qx_skbj", call(course, "getSkbj"));
        out.putExtra("qx_kcmc", call(course, "getKcmc"));
        out.putExtra("qx_xnxq", src.getStringExtra("xnxq"));
        return out;
    }

    private static String call(Object o, String method) {
        if (o == null) {
            return "";
        }
        try {
            Object v = o.getClass().getMethod(method).invoke(o);
            return v == null ? "" : v.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String first(Intent src, String[] keys) {
        for (String k : keys) {
            String v = src.getStringExtra(k);
            if (!TextUtils.isEmpty(v)) {
                return v;
            }
        }
        return "";
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics());
    }

    // 其余生命周期回调留空
    @Override
    public void onActivityCreated(Activity a, Bundle b) {
    }

    @Override
    public void onActivityStarted(Activity a) {
    }

    @Override
    public void onActivityPaused(Activity a) {
    }

    @Override
    public void onActivityStopped(Activity a) {
    }

    @Override
    public void onActivitySaveInstanceState(Activity a, Bundle b) {
    }

    @Override
    public void onActivityDestroyed(Activity a) {
    }
}
