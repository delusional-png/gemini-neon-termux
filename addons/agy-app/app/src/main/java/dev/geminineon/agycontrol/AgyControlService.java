package dev.geminineon.agycontrol;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Lightweight ForegroundService (~5 MB) keeping a live control notification in the
 * Android shade with progress bar + Pause/Resume, Refresh, and Stop action buttons.
 */
public final class AgyControlService extends Service {
    public static final String CHANNEL_ID = "agy_control_live";
    public static final int NOTIF_ID = 8791;

    public static final String ACTION_START_MONITOR = "dev.geminineon.agycontrol.START_MONITOR";
    public static final String ACTION_UPDATE_NOTIF = "dev.geminineon.agycontrol.UPDATE_NOTIF";
    public static final String ACTION_TOGGLE_PAUSE = "dev.geminineon.agycontrol.TOGGLE_PAUSE";
    public static final String ACTION_REFRESH = "dev.geminineon.agycontrol.REFRESH";
    public static final String ACTION_STOP_MCP = "dev.geminineon.agycontrol.STOP_MCP";

    private static volatile boolean running = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            TermuxBridge.requestSnapshot(AgyControlService.this);
            handler.postDelayed(this, 30_000L);
        }
    };

    public static boolean isRunning() {
        return running;
    }

    public static void ensureStarted(Context ctx) {
        Intent i = new Intent(ctx, AgyControlService.class);
        i.setAction(ACTION_START_MONITOR);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(i);
        } else {
            ctx.startService(i);
        }
    }

    public static void refreshNotificationIfRunning(Context ctx) {
        if (!running) return;
        Intent i = new Intent(ctx, AgyControlService.class);
        i.setAction(ACTION_UPDATE_NOTIF);
        ctx.startService(i);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        running = true;
        startForeground(NOTIF_ID, buildNotification(AgyState.get()));
        handler.postDelayed(pollTask, 30_000L);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START_MONITOR;
        if (ACTION_TOGGLE_PAUSE.equals(action)) {
            String cur = AgyState.get().state;
            TermuxBridge.runMcpAction(this, "ONLINE".equals(cur) ? "pause" : "resume");
        } else if (ACTION_REFRESH.equals(action)) {
            TermuxBridge.runMcpAction(this, "refresh");
        } else if (ACTION_STOP_MCP.equals(action)) {
            TermuxBridge.runMcpAction(this, "stop");
            running = false;
            handler.removeCallbacks(pollTask);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        } else if (ACTION_START_MONITOR.equals(action)) {
            TermuxBridge.requestSnapshot(this);
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIF_ID, buildNotification(AgyState.get()));
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(pollTask);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "AGY MCP Live Control",
                    NotificationManager.IMPORTANCE_LOW
            );
            ch.setDescription("Live Termux MCP status, task progress, and quick Pause/Refresh/Stop buttons");
            ch.setShowBadge(false);
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(AgyState st) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String title = "AGY MCP · " + st.state + " (" + st.runtimeMode + ")";
        StringBuilder body = new StringBuilder();
        if (st.buildLocked) {
            body.append("Build active: ").append(st.buildLockLabel);
        } else if (!st.projects.isEmpty()) {
            int done = st.doneTasks();
            int total = st.totalTasks();
            body.append(st.projects.size()).append(" repo(s) · ")
                    .append(st.totalWorkers()).append(" worker(s)");
            if (total > 0) body.append(" · ").append(done).append("/").append(total).append(" tasks");
        } else {
            body.append("MCP: ").append(st.mcpLine);
        }

        StringBuilder expanded = new StringBuilder(body);
        expanded.append("\nTunnel: ").append(st.ngrokLine);
        if (!st.projects.isEmpty()) {
            AgyState.Project p = st.projects.get(0);
            if (!p.latestHandoff.isEmpty()) {
                String firstLine = p.latestHandoff.split("\n")[0];
                expanded.append("\nLast handoff: ").append(firstLine);
            }
        }

        Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        b.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body.toString())
                .setStyle(new Notification.BigTextStyle().bigText(expanded.toString()))
                .setContentIntent(openPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true);

        if (st.buildLocked) {
            b.setProgress(0, 0, true);
        } else if (st.totalTasks() > 0) {
            b.setProgress(st.totalTasks(), st.doneTasks(), false);
        }

        String pauseLabel = "ONLINE".equals(st.state) ? "Pause" : "Resume";
        b.addAction(new Notification.Action.Builder(null, pauseLabel, servicePi(ACTION_TOGGLE_PAUSE, 1)).build());
        b.addAction(new Notification.Action.Builder(null, "Refresh", servicePi(ACTION_REFRESH, 2)).build());
        b.addAction(new Notification.Action.Builder(null, "Stop", servicePi(ACTION_STOP_MCP, 3)).build());

        return b.build();
    }

    private PendingIntent servicePi(String action, int req) {
        Intent i = new Intent(this, AgyControlService.class);
        i.setAction(action);
        return PendingIntent.getService(
                this, req, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
