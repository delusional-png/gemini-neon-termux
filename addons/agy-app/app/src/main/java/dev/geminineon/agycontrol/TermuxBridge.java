package dev.geminineon.agycontrol;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Zero-daemon bridge to Termux using com.termux.RUN_COMMAND + PendingIntent result callback.
 * Works for any user's Termux setup without hardcoded paths or domains.
 */
public final class TermuxBridge {
    private static final String TERMUX_PKG = "com.termux";
    private static final String TERMUX_SERVICE = "com.termux.app.RunCommandService";
    private static final String ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND";
    private static final String TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash";
    private static final String TERMUX_HOME = "/data/data/com.termux/files/home";

    public static final String EXTRA_TAG = "agy_tag";
    public static final String EXTRA_REFRESH_AFTER = "agy_refresh_after";
    public static final String EXTRA_COPY_PROMPT = "agy_copy_prompt";

    private static final AtomicInteger REQ_CODE = new AtomicInteger(1000);

    private TermuxBridge() {}

    public static boolean isTermuxInstalled(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(TERMUX_PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static String shQuote(String s) {
        if (s == null) return "''";
        return "'" + s.replace("'", "'\"'\"'") + "'";
    }

    public static void runBash(Context ctx, String tag, String script, boolean refreshAfter, boolean copyPrompt) {
        Intent resultIntent = new Intent(ctx, TermuxResultReceiver.class);
        resultIntent.setAction("dev.geminineon.agycontrol.TERMUX_RESULT." + REQ_CODE.incrementAndGet());
        resultIntent.putExtra(EXTRA_TAG, tag);
        resultIntent.putExtra(EXTRA_REFRESH_AFTER, refreshAfter);
        resultIntent.putExtra(EXTRA_COPY_PROMPT, copyPrompt);

        int flags = PendingIntent.FLAG_ONE_SHOT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }
        PendingIntent pi = PendingIntent.getBroadcast(ctx, REQ_CODE.incrementAndGet(), resultIntent, flags);

        Intent intent = new Intent();
        intent.setClassName(TERMUX_PKG, TERMUX_SERVICE);
        intent.setAction(ACTION_RUN_COMMAND);
        intent.putExtra("com.termux.RUN_COMMAND_PATH", TERMUX_BASH);
        intent.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-lc", script});
        intent.putExtra("com.termux.RUN_COMMAND_WORKDIR", TERMUX_HOME);
        intent.putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
        intent.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pi);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (Exception e) {
            Intent err = new Intent(TermuxResultReceiver.ACTION_UI_UPDATE);
            err.setPackage(ctx.getPackageName());
            err.putExtra("tag", tag);
            err.putExtra("output", "Termux RUN_COMMAND failed: " + e.getMessage()
                    + "\nEnsure allow-external-apps=true in ~/.termux/termux.properties.");
            ctx.sendBroadcast(err);
        }
    }

    public static void requestSnapshot(Context ctx) {
        String script =
                "if command -v agy-status >/dev/null 2>&1; then "
                        + "echo AGY_INSTALLED=1; agy-status || true; "
                        + "else echo AGY_INSTALLED=0; fi; "
                        + "if command -v agy-ctl >/dev/null 2>&1; then "
                        + "echo MESH_INSTALLED=1; echo '===AGY_MESH_JSON==='; agy-ctl status --json 2>/dev/null || true; "
                        + "else echo MESH_INSTALLED=0; fi";
        runBash(ctx, "snapshot", script, false, false);
    }

    public static void runMcpAction(Context ctx, String action) {
        String cmd;
        switch (action) {
            case "start":
            case "resume":
            case "refresh":
                cmd = "agy-start";
                break;
            case "pause":
                cmd = "agy-stop --tunnel-only";
                break;
            case "restart":
                cmd = "agy-start --restart";
                break;
            case "stop":
                cmd = "agy-stop";
                break;
            case "native":
                cmd = "agy-start --native";
                break;
            case "proot":
                cmd = "agy-start --proot";
                break;
            case "revoke":
                cmd = "agy-stop --revoke";
                break;
            default:
                return;
        }
        runBash(ctx, "action:" + action, cmd, true, false);
    }
}
