package com.bt7274.selftest;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;

/** 以独立普通 App UID（com.bt7274.selftest）验证外部调用全部拒绝。 */
public class ProbeActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StringBuilder log = new StringBuilder();
        log.append("uid=").append(Process.myUid()).append(";pkg=").append(getPackageName()).append("\n");
        Uri uri = Uri.parse("content://com.bt7274.config");
        String[] methods = new String[]{"link", "bool", "resolve", "report"};
        String[] args = new String[]{null, "antiRecall", "https://www.coolapk.com/feed/1",
                "{\"kind\":\"heartbeat\",\"ts\":" + System.currentTimeMillis() + ",\"proc\":\"com.tencent.tim:evil\",\"pid\":99999,\"moduleVersion\":\"5.2.0\",\"timVersionName\":\"4.1.0\",\"timVersionCode\":4050}"};
        for (int i = 0; i < methods.length; i++) {
            try {
                Bundle b = getContentResolver().call(uri, methods[i], args[i], null);
                log.append(methods[i]).append("=UNEXPECTED_OK:").append(b).append("\n");
            } catch (Throwable t) {
                log.append(methods[i]).append("=").append(t.getClass().getSimpleName()).append(":").append(t.getMessage()).append("\n");
            }
        }
        Log.i("BT7274Round2Probe", log.toString());
        finish();
    }
}
