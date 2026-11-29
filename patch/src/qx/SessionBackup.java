package qx;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Iterator;
import java.util.Map;

/**
 * 应用私有目录中的会话兜底。只用于抵抗启动版本检查/断网回调对
 * AllTopic、personMessage 和登录缓存的自销毁；显式退出会留下持久标记并删除备份。
 */
public final class SessionBackup {
    private static final String TAG = "qx";
    private static final String BACKUP = "qx-session-backup.json";
    private static final String LOGOUT = "qx-explicit-logout-v1";
    private static final String[] PREF_FILES = {
            "AllTopic",
            "android.PREFERENCE_FILE_KEY",
            "personMessage",
            "login_setting",
    };

    private SessionBackup() {
    }

    /** Lqx/SessionBackup;->noteLoginWrite(Ljava/lang/String;)V */
    public static synchronized void noteLoginWrite(String value) {
        Context ctx = TimetableHooks.applicationContext();
        if (ctx == null) return;
        try {
            if (!blank(value)) {
                new File(ctx.getNoBackupFilesDir(), LOGOUT).delete();
            }
        } catch (Throwable t) {
            Log.w(TAG, "session logout marker update failed", t);
        }
    }

    /** 存在完整登录态时刷新备份；显式退出后不再写入。 */
    public static synchronized void capture(Context ctx) {
        if (ctx == null || explicitLogout(ctx)) return;
        try {
            SharedPreferences topic = ctx.getSharedPreferences("AllTopic", 0);
            SharedPreferences login = ctx.getSharedPreferences("android.PREFERENCE_FILE_KEY", 0);
            SharedPreferences person = ctx.getSharedPreferences("personMessage", 0);
            if (!"1".equals(topic.getString("topic", ""))) return;
            String raw = login.getString("android.LOGIN.chack", "");
            if (blank(raw) || !raw.trim().startsWith("{")) return;
            if (blank(person.getString("userid", ""))) return;

            JSONObject root = new JSONObject();
            for (String name : PREF_FILES) {
                JSONObject values = new JSONObject();
                SharedPreferences prefs = ctx.getSharedPreferences(name, 0);
                for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                    Object value = entry.getValue();
                    if (value instanceof String || value instanceof Number
                            || value instanceof Boolean) {
                        values.put(entry.getKey(), value);
                    }
                }
                root.put(name, values);
            }
            write(ctx, root.toString());
        } catch (Throwable t) {
            Log.w(TAG, "session backup failed", t);
        }
    }

    /**
     * 当前会话仍有效时返回 true；若启动流程已经清空，则从私有备份同步恢复后再判定。
     */
    public static synchronized boolean restoreIfNeeded(Context ctx) {
        if (ctx == null || explicitLogout(ctx)) return false;
        try {
            SharedPreferences topic = ctx.getSharedPreferences("AllTopic", 0);
            String current = ctx.getSharedPreferences(
                    "android.PREFERENCE_FILE_KEY", 0)
                    .getString("android.LOGIN.chack", "");
            if ("1".equals(topic.getString("topic", ""))
                    && !blank(current) && current.trim().startsWith("{")) {
                capture(ctx);
                TimetableHooks.ensureHydrated(ctx);
                return true;
            }

            File backup = backupFile(ctx);
            if (!backup.isFile()) return false;
            JSONObject root = new JSONObject(read(backup));
            for (String name : PREF_FILES) {
                JSONObject values = root.optJSONObject(name);
                if (values == null) continue;
                SharedPreferences.Editor editor = ctx.getSharedPreferences(name, 0).edit();
                editor.clear();
                Iterator<String> keys = values.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    Object value = values.opt(key);
                    if (value instanceof String) editor.putString(key, (String) value);
                    else if (value instanceof Integer) editor.putInt(key, (Integer) value);
                    else if (value instanceof Long) editor.putLong(key, (Long) value);
                    else if (value instanceof Float) editor.putFloat(key, (Float) value);
                    else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
                }
                editor.commit();
            }
            TimetableHooks.ensureHydrated(ctx);
            String restored = ctx.getSharedPreferences(
                    "android.PREFERENCE_FILE_KEY", 0)
                    .getString("android.LOGIN.chack", "");
            boolean ok = "1".equals(ctx.getSharedPreferences("AllTopic", 0)
                    .getString("topic", ""))
                    && !blank(restored) && restored.trim().startsWith("{");
            if (ok) Log.i(TAG, "restored cached session after native wipe");
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "session restore failed", t);
            return false;
        }
    }

    /** 显式退出是唯一允许永久销毁会话备份的路径。 */
    public static synchronized void markExplicitLogout(Context ctx) {
        if (ctx == null) return;
        try {
            atomicWrite(ctx, LOGOUT, new byte[]{1});
            backupFile(ctx).delete();
        } catch (Throwable t) {
            Log.w(TAG, "session logout mark failed", t);
        }
    }

    private static boolean explicitLogout(Context ctx) {
        try {
            return new File(ctx.getNoBackupFilesDir(), LOGOUT).isFile();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static File backupFile(Context ctx) {
        return new File(ctx.getNoBackupFilesDir(), BACKUP);
    }

    private static void write(Context ctx, String value) throws Exception {
        atomicWrite(ctx, BACKUP, value.getBytes("UTF-8"));
    }

    private static void atomicWrite(Context ctx, String name, byte[] value) throws Exception {
        AtomicFile file = new AtomicFile(new File(ctx.getNoBackupFilesDir(), name));
        FileOutputStream output = file.startWrite();
        try {
            output.write(value);
            file.finishWrite(output);
        } catch (Exception failed) {
            file.failWrite(output);
            throw failed;
        }
    }

    private static String read(File file) throws Exception {
        AtomicFile atomic = new AtomicFile(file);
        InputStream input = atomic.openRead();
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (bytes.size() + count > 512 * 1024) {
                    throw new IllegalStateException("session backup oversized");
                }
                bytes.write(buffer, 0, count);
            }
            return bytes.toString("UTF-8");
        } finally {
            input.close();
        }
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty() || "null".equalsIgnoreCase(value.trim());
    }
}
