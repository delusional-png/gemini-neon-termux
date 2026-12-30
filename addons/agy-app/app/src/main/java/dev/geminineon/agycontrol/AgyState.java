package dev.geminineon.agycontrol;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable-ish snapshot of live Termux MCP + agy-mesh state parsed from
 * TermuxBridge.buildSnapshotScript().
 */
public final class AgyState {
    public String state = "OFFLINE"; // ONLINE, PAUSED, OFFLINE
    public String runtimeMode = "proot";
    public String mcpLine = "OFFLINE";
    public String ngrokLine = "OFFLINE";
    public String watchdogLine = "STOPPED";
    public String mcpUrl = "";
    public String passphrase = "";
    public boolean agyInstalled = false;
    public boolean meshInstalled = false;
    public boolean opencodeAvailable = false;
    public boolean handoffMode = false;
    public boolean meshMode = false;
    public boolean buildLocked = false;
    public String buildLockLabel = "FREE";
    public String lastOutput = "";
    public long updatedAtMs = 0L;

    public final List<Project> projects = new ArrayList<>();

    public static final class Project {
        public String name = "";
        public String repo = "";
        public String defaultBranch = "main";
        public String branch = "";
        public int dirty = 0;
        public int tasksTotal = 0;
        public int tasksDone = 0;
        public String latestHandoff = "";
        public final List<TaskItem> tasks = new ArrayList<>();
        public final List<Worker> workers = new ArrayList<>();
    }

    public static final class TaskItem {
        public String id = "";
        public String status = "todo";
        public String owner = "";
        public String worktree = "main";
        public String title = "";
        public String updated = "";
    }

    public static final class Worker {
        public String name = "";
        public String path = "";
        public String branch = "";
        public String base = "main";
        public int dirty = 0;
    }

    private static volatile AgyState current = new AgyState();

    public static AgyState get() {
        return current;
    }

    public static void set(AgyState next) {
        current = next;
    }

    public int totalTasks() {
        int total = 0;
        for (Project p : projects) total += p.tasksTotal;
        return total;
    }

    public int doneTasks() {
        int done = 0;
        for (Project p : projects) done += p.tasksDone;
        return done;
    }

    public int totalWorkers() {
        int count = 0;
        for (Project p : projects) count += p.workers.size();
        return count;
    }

    public static AgyState parseSnapshot(String rawStdout) {
        AgyState st = new AgyState();
        st.updatedAtMs = System.currentTimeMillis();
        if (rawStdout == null) return st;

        String statusPart = rawStdout;
        String meshPart = "";
        int markerIdx = rawStdout.indexOf("===AGY_MESH_JSON===");
        if (markerIdx >= 0) {
            statusPart = rawStdout.substring(0, markerIdx);
            meshPart = rawStdout.substring(markerIdx + "===AGY_MESH_JSON===".length()).trim();
        }

        for (String line : statusPart.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.equals("AGY_INSTALLED=1")) {
                st.agyInstalled = true;
            } else if (trimmed.equals("MESH_INSTALLED=1")) {
                st.meshInstalled = true;
            } else if (trimmed.startsWith("Runtime Mode")) {
                String v = afterColon(trimmed);
                st.runtimeMode = v.startsWith("native") ? "native" : "proot";
            } else if (trimmed.startsWith("MCP Server (port")) {
                st.mcpLine = afterColon(trimmed);
            } else if (trimmed.startsWith("ngrok Tunnel")) {
                st.ngrokLine = afterColon(trimmed);
            } else if (trimmed.startsWith("Auto-Reconnect Watchdog")) {
                st.watchdogLine = afterColon(trimmed);
            } else if (trimmed.startsWith("MCP Server URL")) {
                st.mcpUrl = afterColon(trimmed);
            } else if (trimmed.startsWith("Passphrase")) {
                st.passphrase = afterColon(trimmed);
            } else if (trimmed.startsWith("Handoff Mode")) {
                st.handoffMode = afterColon(trimmed).startsWith("ON");
            } else if (trimmed.startsWith("Mesh Mode")) {
                st.meshMode = afterColon(trimmed).startsWith("ON");
            }
        }

        boolean mcpUp = st.mcpLine.startsWith("ONLINE");
        boolean ngrokUp = st.ngrokLine.startsWith("ONLINE");
        if (mcpUp && ngrokUp) {
            st.state = "ONLINE";
        } else if (mcpUp) {
            st.state = "PAUSED";
        } else {
            st.state = "OFFLINE";
        }

        if (!meshPart.isEmpty() && meshPart.startsWith("{")) {
            try {
                JSONObject root = new JSONObject(meshPart);
                st.opencodeAvailable = root.optBoolean("opencode_available", false);
                JSONObject bl = root.optJSONObject("build_lock");
                if (bl != null) {
                    st.buildLocked = bl.optBoolean("locked", false);
                    st.buildLockLabel = bl.optString("label", "FREE");
                }
                JSONArray projs = root.optJSONArray("projects");
                if (projs != null) {
                    for (int i = 0; i < projs.length(); i++) {
                        JSONObject pj = projs.optJSONObject(i);
                        if (pj == null) continue;
                        Project p = new Project();
                        p.name = pj.optString("name", "");
                        p.repo = pj.optString("repo", "");
                        p.defaultBranch = pj.optString("default_branch", "main");
                        p.branch = pj.optString("branch", "");
                        p.dirty = pj.optInt("dirty", 0);
                        p.tasksTotal = pj.optInt("tasks_total", 0);
                        p.tasksDone = pj.optInt("tasks_done", 0);
                        p.latestHandoff = pj.optString("latest_handoff", "");

                        JSONArray tArr = pj.optJSONArray("tasks");
                        if (tArr != null) {
                            for (int j = 0; j < tArr.length(); j++) {
                                JSONObject tj = tArr.optJSONObject(j);
                                if (tj == null) continue;
                                TaskItem ti = new TaskItem();
                                ti.id = tj.optString("id", "");
                                ti.status = tj.optString("status", "todo");
                                ti.owner = tj.optString("owner", "");
                                ti.worktree = tj.optString("worktree", "main");
                                ti.title = tj.optString("title", "");
                                ti.updated = tj.optString("updated", "");
                                p.tasks.add(ti);
                            }
                        }

                        JSONArray wArr = pj.optJSONArray("workers");
                        if (wArr != null) {
                            for (int j = 0; j < wArr.length(); j++) {
                                JSONObject wj = wArr.optJSONObject(j);
                                if (wj == null) continue;
                                Worker w = new Worker();
                                w.name = wj.optString("name", "");
                                w.path = wj.optString("path", "");
                                w.branch = wj.optString("branch", "");
                                w.base = wj.optString("base", p.defaultBranch);
                                w.dirty = wj.optInt("dirty", 0);
                                p.workers.add(w);
                            }
                        }
                        st.projects.add(p);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return st;
    }

    private static String afterColon(String line) {
        int idx = line.indexOf(':');
        return idx >= 0 ? line.substring(idx + 1).trim() : "";
    }
}
