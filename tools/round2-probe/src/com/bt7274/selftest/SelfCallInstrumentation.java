package com.bt7274.selftest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;

import java.util.Arrays;

/** 以 BT7274 自身 UID（instrumentation target=com.bt7274）验证 provider 的 own-UID 路径。 */
public class SelfCallInstrumentation extends Instrumentation {
    private static final String URI = "content://com.bt7274.config";

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        StringBuilder log = new StringBuilder();
        try {
            Context ctx = getTargetContext();
            log.append("uid=").append(Process.myUid()).append(";pkg=").append(ctx.getPackageName()).append("\n");
            Uri uri = Uri.parse(URI);

            Bundle link = ctx.getContentResolver().call(uri, "link", null, null);
            log.append("link.rules=").append(link == null ? "null" : link.getString("linkOpenRules")).append("\n");

            Bundle resolve = ctx.getContentResolver().call(uri, "resolve", "https://www.coolapk.com/feed/1", null);
            log.append("resolve.valid=").append(resolve == null ? "null" : resolve.getString("mode") + ";pkg=" + resolve.getString("pkg")).append("\n");

            Bundle badResolve = ctx.getContentResolver().call(uri, "resolve", "ftp://example.com/a", null);
            log.append("resolve.invalid=").append(badResolve == null ? "null" : badResolve.getString("mode") + ";error=" + badResolve.getString("error")).append("\n");

            Bundle boolResult = ctx.getContentResolver().call(uri, "bool", "antiRecall", null);
            log.append("bool=").append(boolResult == null ? "null" : "status=" + boolResult.getString("status") + ";ok=" + boolResult.getBoolean("ok") + ";reason=" + boolResult.getString("reason") + ";hasKey=" + boolResult.containsKey("antiRecall")).append("\n");

            Bundle invalid = ctx.getContentResolver().call(uri, "report", "{not-json", null);
            log.append("report.invalidJson=").append(invalid == null ? "null" : "status=" + invalid.getString("status") + ";ok=" + invalid.getBoolean("ok") + ";reason=" + invalid.getString("reason")).append("\n");

            char[] pad = new char[40000];
            Arrays.fill(pad, 'a');
            String huge = "{\"kind\":\"hook\",\"ts\":" + System.currentTimeMillis()
                    + ",\"moduleId\":\"identity\",\"hookTag\":\"mod:identity\",\"proc\":\"com.tencent.tim\",\"status\":\"INSTALLED\",\"message\":\"" + new String(pad) + "\"}";
            Bundle oversize = ctx.getContentResolver().call(uri, "report", huge, null);
            log.append("report.oversize=").append(oversize == null ? "null" : "status=" + oversize.getString("status") + ";ok=" + oversize.getBoolean("ok") + ";reason=" + oversize.getString("reason")).append("\n");

            Bundle unknown = ctx.getContentResolver().call(uri, "telemetryDump", null, null);
            log.append("unknownMethod=").append(unknown == null ? "null" : "status=" + unknown.getString("status") + ";ok=" + unknown.getBoolean("ok") + ";reason=" + unknown.getString("reason")).append("\n");
        } catch (Throwable t) {
            log.append("EX=").append(t.getClass().getName()).append(":").append(t.getMessage()).append("\n");
        }
        Log.i("BT7274Round2Self", log.toString());
        Bundle result = new Bundle();
        result.putString("report", log.toString());
        finish(Activity.RESULT_OK, result);
    }
}
