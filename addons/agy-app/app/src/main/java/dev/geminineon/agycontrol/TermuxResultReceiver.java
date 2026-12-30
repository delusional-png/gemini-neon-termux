package dev.geminineon.agycontrol;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Receives stdout/stderr/exitCode from Termux's RUN_COMMAND PendingIntent,
 * updates AgyState, refreshes the persistent notification, and notifies MainActivity.
 */
public final class TermuxResultReceiver extends BroadcastReceiver {
    public static final String ACTION_UI_UPDATE = "dev.geminineon.agycontrol.UI_UPDATE";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String tag = intent.getStringExtra(TermuxBridge.EXTRA_TAG);
        boolean refreshAfter = intent.getBooleanExtra(TermuxBridge.EXTRA_REFRESH_AFTER, false);
        boolean copyPrompt = intent.getBooleanExtra(TermuxBridge.EXTRA_COPY_PROMPT, false);

        Bundle result = intent.getBundleExtra("result");
        String stdout = result != null ? result.getString("stdout", "") : "";
        String stderr = result != null ? result.getString("stderr", "") : "";
        int exitCode = result != null ? result.getInt("exitCode", -1) : -1;

        String combined = stdout.trim();
        if (!stderr.trim().isEmpty()) {
            combined = combined.isEmpty() ? stderr.trim() : (combined + "\n" + stderr.trim());
        }

        if ("snapshot".equals(tag)) {
            AgyState st = AgyState.parseSnapshot(stdout);
            st.lastOutput = AgyState.get().lastOutput;
            AgyState.set(st);
            AgyControlService.refreshNotificationIfRunning(context);
            AgyTileService.requestSync(context);
        } else {
            AgyState cur = AgyState.get();
            cur.lastOutput = "[" + tag + " | exit " + exitCode + "]\n" + combined;

            if (copyPrompt && stdout.contains("@Agy At Home")) {
                int idx = stdout.indexOf("@Agy At Home");
                String prompt = stdout.substring(idx).trim();
                ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && !prompt.isEmpty()) {
                    cm.setPrimaryClip(ClipData.newPlainText("AGY Prompt", prompt));
                    Toast.makeText(context, "Worker prompt copied to clipboard", Toast.LENGTH_SHORT).show();
                }
            }
        }

        Intent ui = new Intent(ACTION_UI_UPDATE);
        ui.setPackage(context.getPackageName());
        ui.putExtra("tag", tag != null ? tag : "");
        ui.putExtra("output", combined);
        ui.putExtra("exitCode", exitCode);
        context.sendBroadcast(ui);

        if (refreshAfter) {
            TermuxBridge.requestSnapshot(context);
        }
    }
}
