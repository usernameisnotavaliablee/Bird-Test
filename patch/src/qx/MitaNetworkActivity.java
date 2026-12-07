package qx;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * 独立页外壳：只在原版觅Ta 查找页打不开时兜底。
 * 正常入口是 MitaNew2Activity（原版搜索页）里内嵌的 MitaNetworkPanel。
 */
public class MitaNetworkActivity extends Activity {

    public static void open(Context ctx) {
        if (ctx == null) return;
        Intent intent = new Intent(ctx, MitaNetworkActivity.class);
        if (!(ctx instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        ctx.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(new MitaNetworkPanel(this));
    }
}
