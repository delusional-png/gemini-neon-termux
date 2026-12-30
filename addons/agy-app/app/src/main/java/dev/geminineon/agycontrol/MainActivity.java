package dev.geminineon.agycontrol;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Compact, zero-dependency dark UI for any Termux + gemini-neon-termux user.
 * Covers MCP lifecycle (Pause/Refresh/Restart/Stop) + every agy-mesh command.
 */
public final class MainActivity extends Activity {
    private static final int TAB_CONTROL = 0;
    private static final int TAB_WORKERS = 1;
    private static final int TAB_BRAIN = 2;
    private static final int TAB_TOOLS = 3;

    private static final int C_BG = 0xFF0D1117;
    private static final int C_SURFACE = 0xFF161B22;
    private static final int C_ALT = 0xFF21262D;
    private static final int C_BORDER = 0xFF30363D;
    private static final int C_TEXT = 0xFFE6EDF3;
    private static final int C_MUTED = 0xFF8B949E;
    private static final int C_ACCENT = 0xFF2F81F7;
    private static final int C_ONLINE = 0xFF3FB950;
    private static final int C_PAUSED = 0xFFD29922;
    private static final int C_OFFLINE = 0xFFF85149;

    private int activeTab = TAB_CONTROL;
    private String selectedProject = "";

    private LinearLayout contentContainer;
    private TextView headerBadge;
    private TextView consoleView;
    private final Button[] tabButtons = new Button[4];

    private final BroadcastReceiver uiReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String tag = intent.getStringExtra("tag");
            String out = intent.getStringExtra("output");
            if (out != null && !"snapshot".equals(tag) && consoleView != null) {
                consoleView.setText(out.isEmpty() ? "(done)" : out);
            }
            renderActiveTab();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildShell();
        requestNotifPermIfNeeded();
        AgyControlService.ensureStarted(this);
        TermuxBridge.requestSnapshot(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter(TermuxResultReceiver.ACTION_UI_UPDATE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(uiReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(uiReceiver, f);
        }
        TermuxBridge.requestSnapshot(this);
        renderActiveTab();
    }

    @Override
    protected void onPause() {
        try {
            unregisterReceiver(uiReceiver);
        } catch (Exception ignored) {
        }
        super.onPause();
    }

    private void requestNotifPermIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }
    }

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);

        // Header bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(12));
        header.setBackgroundColor(C_SURFACE);

        TextView title = new TextView(this);
        title.setText("AGY Control");
        title.setTextColor(C_TEXT);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(title, tlp);

        headerBadge = new TextView(this);
        headerBadge.setText("CHECKING");
        headerBadge.setTextSize(12);
        headerBadge.setTypeface(Typeface.DEFAULT_BOLD);
        headerBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        header.addView(headerBadge);

        root.addView(header);

        // Scrollable tab content
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        contentContainer.setPadding(dp(14), dp(12), dp(14), dp(18));
        scroll.addView(contentContainer);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Compact console output strip
        consoleView = new TextView(this);
        consoleView.setBackgroundColor(0xFF0A0D12);
        consoleView.setTextColor(C_MUTED);
        consoleView.setTypeface(Typeface.MONOSPACE);
        consoleView.setTextSize(11);
        consoleView.setMaxLines(4);
        consoleView.setPadding(dp(12), dp(6), dp(12), dp(6));
        consoleView.setText("Ready. Tap Refresh to sync Termux status.");
        consoleView.setOnClickListener(v -> showTextDialog("Last Output", consoleView.getText().toString()));
        root.addView(consoleView);

        // Bottom 4-tab bar
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(C_SURFACE);
        nav.setPadding(dp(6), dp(6), dp(6), dp(8));
        String[] labels = {"Control", "Workers", "Brain", "Tools"};
        for (int i = 0; i < 4; i++) {
            final int tabIdx = i;
            Button b = new Button(this);
            b.setText(labels[i]);
            b.setAllCaps(false);
            b.setTextSize(13);
            b.setOnClickListener(v -> {
                activeTab = tabIdx;
                renderActiveTab();
            });
            tabButtons[i] = b;
            nav.addView(b, new LinearLayout.LayoutParams(0, dp(42), 1f));
        }
        root.addView(nav);
        setContentView(root);
    }

    private void renderActiveTab() {
        AgyState st = AgyState.get();
        updateBadge(st.state);

        if (selectedProject.isEmpty() && !st.projects.isEmpty()) {
            selectedProject = st.projects.get(0).name;
        }

        for (int i = 0; i < 4; i++) {
            Button b = tabButtons[i];
            boolean sel = (i == activeTab);
            b.setTextColor(sel ? C_TEXT : C_MUTED);
            b.setBackground(rounded(sel ? C_ALT : Color.TRANSPARENT, sel ? C_BORDER : Color.TRANSPARENT, 8));
        }

        contentContainer.removeAllViews();
        if (!TermuxBridge.isTermuxInstalled(this)) {
            LinearLayout warn = card();
            warn.addView(label("Termux Not Found", 15, C_OFFLINE, true));
            warn.addView(label("Install Termux (GitHub/F-Droid build) and gemini-neon-termux first.", 13, C_MUTED, false));
            contentContainer.addView(warn);
            return;
        }

        switch (activeTab) {
            case TAB_CONTROL:
                renderControlTab(st);
                break;
            case TAB_WORKERS:
                renderWorkersTab(st);
                break;
            case TAB_BRAIN:
                renderBrainTab(st);
                break;
            case TAB_TOOLS:
                renderToolsTab(st);
                break;
        }
    }

    private void renderControlTab(AgyState st) {
        if (!st.agyInstalled || !st.meshInstalled) {
            LinearLayout setup = card();
            setup.addView(label("Setup Check", 15, C_TEXT, true));
            if (!st.agyInstalled) {
                setup.addView(label("Ensure allow-external-apps=true in ~/.termux/termux.properties and gemini-neon-termux is installed.", 12, C_MUTED, false));
            }
            LinearLayout row = row();
            if (!st.meshInstalled) {
                row.addView(btn("Install agy-mesh", C_ACCENT, v ->
                        TermuxBridge.runBash(this, "install-mesh",
                                "cd ~/gemini-neon-termux/addons/agy-mesh && chmod +x install.sh && ./install.sh", true, false)),
                        weightLp(1f));
            }
            row.addView(btn("Battery Settings", C_ALT, v -> openBatterySettings()), weightLp(1f));
            setup.addView(row);
            contentContainer.addView(setup);
        }

        LinearLayout statusCard = card();
        statusCard.addView(label("Live Bridge Status", 15, C_TEXT, true));
        statusCard.addView(label("Mode: " + st.runtimeMode + "   |   Watchdog: " + st.watchdogLine, 12, C_MUTED, false));
        statusCard.addView(label("MCP: " + st.mcpLine, 13, C_TEXT, false));
        statusCard.addView(label("Tunnel: " + st.ngrokLine, 13, C_TEXT, false));

        LinearLayout r1 = row();
        String pauseTxt = "ONLINE".equals(st.state) ? "Pause" : "Resume";
        int pauseColor = "ONLINE".equals(st.state) ? C_PAUSED : C_ONLINE;
        r1.addView(btn(pauseTxt, pauseColor, v -> {
            AgyControlService.ensureStarted(this);
            TermuxBridge.runMcpAction(this, "ONLINE".equals(st.state) ? "pause" : "resume");
        }), weightLp(1f));
        r1.addView(btn("Refresh", C_ACCENT, v -> TermuxBridge.runMcpAction(this, "refresh")), weightLp(1f));
        statusCard.addView(r1);

        LinearLayout r2 = row();
        r2.addView(btn("Restart", C_ALT, v -> TermuxBridge.runMcpAction(this, "restart")), weightLp(1f));
        r2.addView(btn("Stop", C_OFFLINE, v -> TermuxBridge.runMcpAction(this, "stop")), weightLp(1f));
        statusCard.addView(r2);
        contentContainer.addView(statusCard);

        LinearLayout connCard = card();
        connCard.addView(label("Connection & Runtime", 15, C_TEXT, true));
        LinearLayout r3 = row();
        r3.addView(btn("Copy MCP URL", C_ALT, v -> copyText("MCP URL", st.mcpUrl)), weightLp(1f));
        r3.addView(btn("Copy Passphrase", C_ALT, v -> copyText("Passphrase", st.passphrase)), weightLp(1f));
        connCard.addView(r3);

        LinearLayout r4 = row();
        String targetMode = "native".equals(st.runtimeMode) ? "proot" : "native";
        r4.addView(btn("Switch to " + targetMode, C_ALT, v -> TermuxBridge.runMcpAction(this, targetMode)), weightLp(1f));
        r4.addView(btn("Revoke & Rotate", C_ALT, v -> confirm("Revoke OAuth & Rotate Passphrase?",
                "All connected Gemini clients will need to re-authorize with the new passphrase.",
                () -> TermuxBridge.runMcpAction(this, "revoke"))), weightLp(1f));
        connCard.addView(r4);
        contentContainer.addView(connCard);

        LinearLayout logsCard = card();
        logsCard.addView(label("Quick Logs", 15, C_TEXT, true));
        LinearLayout r5 = row();
        r5.addView(btn("MCP Log (25L)", C_ALT, v ->
                TermuxBridge.runBash(this, "mcp-log", "tail -n 25 ~/agy_mcp.log", false, false)), weightLp(1f));
        r5.addView(btn("ngrok Log (25L)", C_ALT, v ->
                TermuxBridge.runBash(this, "ngrok-log", "tail -n 25 ~/ngrok.log", false, false)), weightLp(1f));
        logsCard.addView(r5);
        contentContainer.addView(logsCard);
    }

    private void renderWorkersTab(AgyState st) {
        LinearLayout top = card();
        top.addView(label("Projects & Isolated Worktrees", 15, C_TEXT, true));
        LinearLayout r = row();
        r.addView(btn("+ Init Repo", C_ACCENT, v -> showInitRepoDialog()), weightLp(1f));
        r.addView(btn("+ Spawn Worker", C_ONLINE, v -> showSpawnWorkerDialog()), weightLp(1f));
        top.addView(r);
        contentContainer.addView(top);

        if (st.projects.isEmpty()) {
            LinearLayout empty = card();
            empty.addView(label("No registered projects yet.", 13, C_MUTED, false));
            empty.addView(label("Tap '+ Init Repo' to register a git repo (e.g. ~/my-repo).", 12, C_MUTED, false));
            contentContainer.addView(empty);
            return;
        }

        renderProjectSelector(st);

        AgyState.Project cur = currentProject(st);
        if (cur == null) return;

        LinearLayout mainCard = card();
        mainCard.addView(label(cur.name + "  [" + cur.branch + "]", 15, C_TEXT, true));
        mainCard.addView(label(cur.repo + "  ·  dirty: " + cur.dirty, 12, C_MUTED, false));
        LinearLayout mr = row();
        mr.addView(btn("Guard Main", C_ALT, v ->
                TermuxBridge.runBash(this, "guard", "agy-ctl guard " + TermuxBridge.shQuote(cur.repo), false, false)), weightLp(1f));
        mr.addView(btn("Copy Commander Prompt", C_ALT, v -> copyText("Commander Prompt",
                "@Agy At Home Run `agy-ctl brief " + cur.name + "` first. You are Commander (Account A) on `" + cur.repo + "`.")), weightLp(1f));
        mainCard.addView(mr);
        contentContainer.addView(mainCard);

        for (AgyState.Worker w : cur.workers) {
            LinearLayout wc = card();
            wc.addView(label("Worker: " + w.name + "  [" + w.branch + "]", 14, C_TEXT, true));
            wc.addView(label(w.path + "  ·  dirty: " + w.dirty, 12, C_MUTED, false));
            LinearLayout wr1 = row();
            wr1.addView(btn("Copy Prompt", C_ACCENT, v -> copyText("Worker Prompt",
                    "@Agy At Home Run `agy-ctl brief " + cur.name + "` first. You are Worker `" + w.name
                            + "`. ONLY read/edit inside `" + w.path + "` (branch `" + w.branch
                            + "`). Wrap builds with `agy-ctl build " + cur.name + " --worker " + w.name + " -- <cmd>`.")), weightLp(1f));
            wr1.addView(btn("Guard", C_ALT, v ->
                    TermuxBridge.runBash(this, "guard", "agy-ctl guard " + TermuxBridge.shQuote(w.path), false, false)), weightLp(1f));
            wc.addView(wr1);

            LinearLayout wr2 = row();
            wr2.addView(btn("Merge (--no-ff)", C_ONLINE, v -> confirm("Merge worker '" + w.name + "'?",
                    "Runs secret guard, merges into default branch with --no-ff, and removes worktree.",
                    () -> TermuxBridge.runBash(this, "merge",
                            "agy-ctl merge " + TermuxBridge.shQuote(cur.name) + " " + TermuxBridge.shQuote(w.name), true, false))), weightLp(1f));
            wr2.addView(btn("Clean", C_OFFLINE, v -> confirm("Discard worker '" + w.name + "'?",
                    "Removes worktree without merging.",
                    () -> TermuxBridge.runBash(this, "clean",
                            "agy-ctl clean " + TermuxBridge.shQuote(cur.name) + " " + TermuxBridge.shQuote(w.name) + " --delete-branch --force", true, false))), weightLp(1f));
            wc.addView(wr2);
            contentContainer.addView(wc);
        }
    }

    private void renderBrainTab(AgyState st) {
        if (st.projects.isEmpty()) {
            LinearLayout empty = card();
            empty.addView(label("Register a project in the Workers tab to use Shared Brain.", 13, C_MUTED, false));
            contentContainer.addView(empty);
            return;
        }
        renderProjectSelector(st);
        AgyState.Project cur = currentProject(st);
        if (cur == null) return;

        LinearLayout actions = card();
        actions.addView(label("Shared Memory (" + cur.name + ")", 15, C_TEXT, true));
        LinearLayout r1 = row();
        r1.addView(btn("View Brief", C_ACCENT, v ->
                TermuxBridge.runBash(this, "brief", "agy-ctl brief " + TermuxBridge.shQuote(cur.name), false, false)), weightLp(1f));
        r1.addView(btn("Copy Relay Prompt", C_ALT, v -> copyText("Relay Prompt",
                "@Agy At Home Run `agy-ctl brief " + cur.name + "` and continue from the latest HANDOFF entry.")), weightLp(1f));
        actions.addView(r1);

        LinearLayout r2 = row();
        r2.addView(btn("+ Task", C_ALT, v -> showAddTaskDialog(cur.name)), weightLp(1f));
        r2.addView(btn("+ Handoff", C_ALT, v -> showHandoffDialog(cur.name)), weightLp(1f));
        r2.addView(btn("+ Note", C_ALT, v -> showRememberDialog(cur.name)), weightLp(1f));
        r2.addView(btn("+ Decide", C_ALT, v -> showDecideDialog(cur.name)), weightLp(1f));
        actions.addView(r2);
        contentContainer.addView(actions);

        LinearLayout board = card();
        board.addView(label("BOARD (" + cur.tasksDone + "/" + cur.tasksTotal + " done — tap to cycle status)", 14, C_TEXT, true));
        if (cur.tasks.isEmpty()) {
            board.addView(label("No tasks yet.", 12, C_MUTED, false));
        } else {
            for (AgyState.TaskItem t : cur.tasks) {
                Button tb = btn("[" + t.status.toUpperCase() + "] " + t.id + " · " + t.title + " (" + t.owner + ")",
                        "done".equals(t.status) ? 0xFF1A3A25 : C_ALT,
                        v -> {
                            String next = nextStatus(t.status);
                            TermuxBridge.runBash(this, "task-set",
                                    "agy-ctl task-set " + TermuxBridge.shQuote(cur.name)
                                            + " --id " + TermuxBridge.shQuote(t.id)
                                            + " --status " + TermuxBridge.shQuote(next),
                                    true, false);
                        });
                board.addView(tb, fullLp());
            }
        }
        contentContainer.addView(board);

        if (!cur.latestHandoff.isEmpty()) {
            LinearLayout hc = card();
            hc.addView(label("Latest Handoff", 14, C_TEXT, true));
            hc.addView(label(cur.latestHandoff, 12, C_MUTED, false));
            contentContainer.addView(hc);
        }
    }

    private void renderToolsTab(AgyState st) {
        LinearLayout buildCard = card();
        buildCard.addView(label("RAM-Safe Build Queue", 15, C_TEXT, true));
        buildCard.addView(label("Lock: " + st.buildLockLabel, 13, st.buildLocked ? C_PAUSED : C_ONLINE, true));
        AgyState.Project cur = currentProject(st);
        LinearLayout br = row();
        br.addView(btn("Run Queued Build", C_ACCENT, v -> {
            if (cur == null) {
                toast("Init a project first");
                return;
            }
            showBuildDialog(cur.name);
        }), weightLp(1f));
        if (st.opencodeAvailable && cur != null && !cur.workers.isEmpty()) {
            br.addView(btn("Dispatch CLI Worker", C_ALT, v -> showDispatchDialog(cur)), weightLp(1f));
        }
        buildCard.addView(br);
        contentContainer.addView(buildCard);

        LinearLayout diag = card();
        diag.addView(label("Diagnostics & Add-on", 15, C_TEXT, true));
        LinearLayout dr = row();
        dr.addView(btn("Run Doctor", C_ALT, v ->
                TermuxBridge.runBash(this, "doctor", "agy-ctl doctor", false, false)), weightLp(1f));
        dr.addView(btn("Battery Settings", C_ALT, v -> openBatterySettings()), weightLp(1f));
        diag.addView(dr);
        contentContainer.addView(diag);
    }

    private void renderProjectSelector(AgyState st) {
        LinearLayout sel = row();
        for (AgyState.Project p : st.projects) {
            boolean active = p.name.equals(selectedProject);
            sel.addView(btn(p.name, active ? C_ACCENT : C_ALT, v -> {
                selectedProject = p.name;
                renderActiveTab();
            }), weightLp(1f));
        }
        contentContainer.addView(sel);
    }

    private AgyState.Project currentProject(AgyState st) {
        for (AgyState.Project p : st.projects) {
            if (p.name.equals(selectedProject)) return p;
        }
        return st.projects.isEmpty() ? null : st.projects.get(0);
    }

    private String nextStatus(String s) {
        if ("todo".equals(s)) return "doing";
        if ("doing".equals(s)) return "review";
        if ("review".equals(s)) return "done";
        return "todo";
    }

    // --- Dialogs ---

    private void showInitRepoDialog() {
        EditText input = inputBox("~/your-repo");
        new AlertDialog.Builder(this)
                .setTitle("Register Git Repo")
                .setView(input)
                .setPositiveButton("Init", (d, w) -> {
                    String path = input.getText().toString().trim();
                    if (!path.isEmpty()) {
                        TermuxBridge.runBash(this, "init", "agy-ctl init " + TermuxBridge.shQuote(path), true, false);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showSpawnWorkerDialog() {
        AgyState.Project cur = currentProject(AgyState.get());
        if (cur == null) {
            toast("Init a project first");
            return;
        }
        LinearLayout box = dialogBox();
        EditText wName = inputBox("Worker name (e.g. acc2)");
        EditText task = inputBox("Optional task title");
        box.addView(wName);
        box.addView(task);
        new AlertDialog.Builder(this)
                .setTitle("Spawn Worker (" + cur.name + ")")
                .setView(box)
                .setPositiveButton("Spawn & Copy Prompt", (d, w) -> {
                    String wn = wName.getText().toString().trim();
                    String tk = task.getText().toString().trim();
                    if (wn.isEmpty()) return;
                    String cmd = "agy-ctl spawn " + TermuxBridge.shQuote(cur.name) + " " + TermuxBridge.shQuote(wn);
                    if (!tk.isEmpty()) cmd += " --task " + TermuxBridge.shQuote(tk);
                    TermuxBridge.runBash(this, "spawn", cmd, true, true);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAddTaskDialog(String project) {
        LinearLayout box = dialogBox();
        EditText owner = inputBox("Owner (e.g. A or acc2)");
        EditText title = inputBox("Task title");
        box.addView(owner);
        box.addView(title);
        new AlertDialog.Builder(this)
                .setTitle("Add Task")
                .setView(box)
                .setPositiveButton("Add", (d, w) -> {
                    String o = owner.getText().toString().trim();
                    String t = title.getText().toString().trim();
                    if (o.isEmpty() || t.isEmpty()) return;
                    TermuxBridge.runBash(this, "task-add",
                            "agy-ctl task-add " + TermuxBridge.shQuote(project)
                                    + " --owner " + TermuxBridge.shQuote(o)
                                    + " --title " + TermuxBridge.shQuote(t),
                            true, false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showHandoffDialog(String project) {
        LinearLayout box = dialogBox();
        EditText acc = inputBox("Account (e.g. A)");
        EditText task = inputBox("Task ID (e.g. T1)");
        EditText summary = inputBox("Summary of work done");
        EditText next = inputBox("Next step");
        CheckBox syncHome = new CheckBox(this);
        syncHome.setText("Mirror to ~/HANDOFF.md");
        box.addView(acc);
        box.addView(task);
        box.addView(summary);
        box.addView(next);
        box.addView(syncHome);
        new AlertDialog.Builder(this)
                .setTitle("Log Handoff")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String cmd = "agy-ctl handoff " + TermuxBridge.shQuote(project)
                            + " --account " + TermuxBridge.shQuote(acc.getText().toString().trim())
                            + " --task " + TermuxBridge.shQuote(task.getText().toString().trim())
                            + " --summary " + TermuxBridge.shQuote(summary.getText().toString().trim());
                    String n = next.getText().toString().trim();
                    if (!n.isEmpty()) cmd += " --next " + TermuxBridge.shQuote(n);
                    if (syncHome.isChecked()) cmd += " --sync-home";
                    TermuxBridge.runBash(this, "handoff", cmd, true, false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showRememberDialog(String project) {
        EditText note = inputBox("Permanent project fact to pin");
        new AlertDialog.Builder(this)
                .setTitle("Pin Memory Note")
                .setView(note)
                .setPositiveButton("Pin", (d, w) -> {
                    String n = note.getText().toString().trim();
                    if (!n.isEmpty()) {
                        TermuxBridge.runBash(this, "remember",
                                "agy-ctl remember " + TermuxBridge.shQuote(project) + " --note " + TermuxBridge.shQuote(n),
                                true, false);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showDecideDialog(String project) {
        LinearLayout box = dialogBox();
        EditText acc = inputBox("Account (e.g. A)");
        EditText title = inputBox("Decision title");
        EditText why = inputBox("Why / trade-off");
        box.addView(acc);
        box.addView(title);
        box.addView(why);
        new AlertDialog.Builder(this)
                .setTitle("Record Decision")
                .setView(box)
                .setPositiveButton("Record", (d, w) -> TermuxBridge.runBash(this, "decide",
                        "agy-ctl decide " + TermuxBridge.shQuote(project)
                                + " --account " + TermuxBridge.shQuote(acc.getText().toString().trim())
                                + " --title " + TermuxBridge.shQuote(title.getText().toString().trim())
                                + " --why " + TermuxBridge.shQuote(why.getText().toString().trim()),
                        true, false))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showBuildDialog(String project) {
        LinearLayout box = dialogBox();
        EditText worker = inputBox("Worker name (blank = main repo)");
        EditText cmd = inputBox("Build command (e.g. pytest or ./gradlew assembleDebug)");
        CheckBox nowait = new CheckBox(this);
        nowait.setText("Fail fast if lock is busy (--nowait)");
        box.addView(worker);
        box.addView(cmd);
        box.addView(nowait);
        new AlertDialog.Builder(this)
                .setTitle("Run Queued Build (" + project + ")")
                .setView(box)
                .setPositiveButton("Run", (d, w) -> {
                    String c = cmd.getText().toString().trim();
                    if (c.isEmpty()) return;
                    StringBuilder sb = new StringBuilder("agy-ctl build ").append(TermuxBridge.shQuote(project));
                    String wn = worker.getText().toString().trim();
                    if (!wn.isEmpty()) sb.append(" --worker ").append(TermuxBridge.shQuote(wn));
                    if (nowait.isChecked()) sb.append(" --nowait");
                    sb.append(" -- bash -lc ").append(TermuxBridge.shQuote(c));
                    TermuxBridge.runBash(this, "build", sb.toString(), true, false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showDispatchDialog(AgyState.Project proj) {
        LinearLayout box = dialogBox();
        EditText worker = inputBox("Worker name (default: " + proj.workers.get(0).name + ")");
        EditText prompt = inputBox("Task prompt for opencode CLI worker");
        box.addView(worker);
        box.addView(prompt);
        new AlertDialog.Builder(this)
                .setTitle("Dispatch CLI Worker")
                .setView(box)
                .setPositiveButton("Dispatch", (d, w) -> {
                    String wn = worker.getText().toString().trim();
                    if (wn.isEmpty()) wn = proj.workers.get(0).name;
                    String pr = prompt.getText().toString().trim();
                    if (pr.isEmpty()) return;
                    TermuxBridge.runBash(this, "dispatch",
                            "agy-ctl dispatch " + TermuxBridge.shQuote(proj.name) + " " + TermuxBridge.shQuote(wn)
                                    + " --prompt " + TermuxBridge.shQuote(pr),
                            true, false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // --- UI Helpers ---

    private void updateBadge(String state) {
        headerBadge.setText(state);
        int bg = "ONLINE".equals(state) ? C_ONLINE : ("PAUSED".equals(state) ? C_PAUSED : C_OFFLINE);
        headerBadge.setTextColor(C_BG);
        headerBadge.setBackground(rounded(bg, bg, 12));
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(rounded(C_SURFACE, C_BORDER, 12));
        l.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        l.setLayoutParams(lp);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        l.setLayoutParams(lp);
        return l;
    }

    private TextView label(String text, int sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(2), 0, dp(2));
        return tv;
    }

    private Button btn(String text, int bgColor, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(bgColor == C_PAUSED || bgColor == C_ONLINE ? C_BG : C_TEXT);
        b.setBackground(rounded(bgColor, C_BORDER, 8));
        b.setOnClickListener(onClick);
        return b;
    }

    private LinearLayout.LayoutParams weightLp(float w) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), w);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        return lp;
    }

    private LinearLayout.LayoutParams fullLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        return lp;
    }

    private GradientDrawable rounded(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setStroke(dp(1), stroke);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private LinearLayout dialogBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(10), dp(18), dp(6));
        return box;
    }

    private EditText inputBox(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        return et;
    }

    private void copyText(String label, String text) {
        if (text == null || text.isEmpty()) {
            toast(label + " is empty");
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            toast(label + " copied");
        }
    }

    private void openBatterySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:com.termux"));
            startActivity(i);
        } catch (Exception e) {
            toast("Open Android Settings -> Apps -> Termux -> Battery");
        }
    }

    private void confirm(String title, String msg, Runnable yes) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton("Confirm", (d, w) -> yes.run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showTextDialog(String title, String text) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(text)
                .setPositiveButton("Copy", (d, w) -> copyText(title, text))
                .setNegativeButton("Close", null)
                .show();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
