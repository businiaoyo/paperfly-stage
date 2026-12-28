package cn.paperfly.workbench;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.TrafficStats;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;

/**
 * Windows 11 Task Manager style panel with Processes / Performance / Details tabs.
 * Process sampling and force-stop are delegated to the privileged service process;
 * this class never executes shell commands in the host app process.
 */
final class DesktopTaskManagerPanel {
    private static final int HISTORY = 36;
    private static final int DETAIL_LIMIT = 120;

    interface Bridge {
        /** Called on a worker thread; returns the privileged service snapshot. */
        Bundle snapshot();
        /** Called on a worker thread; returns true when the package was force-stopped. */
        boolean forceStop(String packageName, int userId);
    }

    private final Context context;
    private final Bridge bridge;
    private final ExecutorService worker;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, String> labels = new HashMap<>();
    private final PackageManager packageManager;

    private final LinearLayout tabBar;
    private final LinearLayout content;
    private final TextView endAction;
    private final String selfPackage;

    private int tab = 0; // 0 processes, 1 performance, 2 details
    private int detailSort = 1; // 0 name, 1 cpu, 2 memory, 3 pid
    private boolean running;
    private String selectedApp;
    private int selectedUserId = -1;
    private int selectedPid = -1;

    private final float[] cpuHistory = new float[HISTORY];
    private final float[] memHistory = new float[HISTORY];
    private final float[] netHistory = new float[HISTORY];
    private final float[] diskHistory = new float[HISTORY];
    private int historyCount;
    private long lastTrafficRx = -1, lastTrafficTx = -1;
    private long lastDiskRead = -1, lastDiskWrite = -1;
    private long lastSampleTime;
    private float currentRxKbps, currentTxKbps, currentReadKbps, currentWriteKbps;

    private List<DesktopTaskManager.ProcessEntry> entries = Collections.emptyList();
    private List<DesktopTaskManager.AppGroup> groups = Collections.emptyList();
    private DesktopTaskManager.CpuStats cpu = new DesktopTaskManager.CpuStats(0, 0);
    private DesktopTaskManager.MemoryStats memory = new DesktopTaskManager.MemoryStats(0, 0, 0);
    private String statusText = "正在读取进程…";
    private boolean privileged;

    DesktopTaskManagerPanel(Context context, Bridge bridge, ExecutorService worker, String selfPackage) {
        this.context = context;
        this.bridge = bridge;
        this.worker = worker;
        this.selfPackage = selfPackage;
        this.packageManager = context.getPackageManager();
        this.tabBar = new LinearLayout(context);
        this.content = new LinearLayout(context);

        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);
        tabBar.setPadding(WorkbenchUi.dp(context, 8), 0, WorkbenchUi.dp(context, 8), WorkbenchUi.dp(context, 6));
        tabBar.setBackground(WorkbenchUi.shape(context, WorkbenchUi.GROUP, 10));
        String[] tabs = {"进程", "性能", "详细信息"};
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            TextView button = tabButton(tabs[i], i == tab);
            button.setOnClickListener(v -> {
                tab = index;
                updateTabs();
                render();
            });
            tabBar.addView(button, new LinearLayout.LayoutParams(0, WorkbenchUi.dp(context, 34), 1));
        }
        endAction = WorkbenchUi.text(context, "结束任务", 12, WorkbenchUi.DANGER);
        endAction.setGravity(Gravity.CENTER);
        endAction.setPadding(WorkbenchUi.dp(context, 10), WorkbenchUi.dp(context, 6),
                WorkbenchUi.dp(context, 10), WorkbenchUi.dp(context, 6));
        endAction.setBackground(WorkbenchUi.touch(context, WorkbenchUi.DANGER_SURFACE, 8));
        endAction.setVisibility(View.GONE);
        endAction.setOnClickListener(v -> terminateSelected());
        LinearLayout.LayoutParams endLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, WorkbenchUi.dp(context, 34));
        endLp.leftMargin = WorkbenchUi.dp(context, 8);
        tabBar.addView(endAction, endLp);

        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, WorkbenchUi.dp(context, 8), 0, 0);
    }

    LinearLayout tabBar() { return tabBar; }
    LinearLayout content() { return content; }

    void start() {
        running = true;
        refresh();
    }

    void stop() { running = false; }

    void refresh() {
        if (!running) return;
        worker.execute(() -> {
            Bundle snapshot;
            try {
                snapshot = bridge.snapshot();
            } catch (Exception error) {
                snapshot = null;
            }
            final Bundle result = snapshot;
            main.post(() -> {
                if (!running || !content.isAttachedToWindow()) {
                    running = false;
                    return;
                }
                apply(result);
                main.postDelayed(this::refresh, 2500);
            });
        });
    }

    private void apply(Bundle snapshot) {
        if (snapshot == null || !snapshot.getBoolean("ok", false)) {
            statusText = "无法读取全机进程，请确认已激活工作台";
            privileged = false;
            entries = Collections.emptyList();
            groups = Collections.emptyList();
            render();
            return;
        }
        String output = snapshot.getString("top", "");
        privileged = snapshot.getInt("samplerUid", -1) == 2000
                || snapshot.getInt("samplerUid", -1) == 0;
        entries = DesktopTaskManager.parseTop(output);
        groups = DesktopTaskManager.appGroups(entries, selfPackage);
        cpu = DesktopTaskManager.parseCpu(output);
        memory = DesktopTaskManager.parseMemory(output);
        long now = System.currentTimeMillis();
        long rx = TrafficStats.getTotalRxBytes();
        long tx = TrafficStats.getTotalTxBytes();
        long[] disk = DesktopTaskManager.diskCounters(snapshot.getString("diskstats", ""));
        if (lastSampleTime > 0 && now > lastSampleTime) {
            float seconds = (now - lastSampleTime) / 1000f;
            if (rx >= 0 && lastTrafficRx >= 0) currentRxKbps = Math.max(0f, (rx - lastTrafficRx) / 1024f / seconds);
            if (tx >= 0 && lastTrafficTx >= 0) currentTxKbps = Math.max(0f, (tx - lastTrafficTx) / 1024f / seconds);
            if (disk[0] >= lastDiskRead && disk[1] >= lastDiskWrite) {
                currentReadKbps = (disk[0] - lastDiskRead) / 1024f / seconds;
                currentWriteKbps = (disk[1] - lastDiskWrite) / 1024f / seconds;
            }
        }
        lastSampleTime = now;
        lastTrafficRx = rx;
        lastTrafficTx = tx;
        lastDiskRead = disk[0];
        lastDiskWrite = disk[1];
        pushHistory(cpu.usage, memory.usedPercent(),
                (currentRxKbps + currentTxKbps) / 1024f, currentReadKbps / 1024f);
        statusText = entries.size() + " 个进程 · CPU " + String.format(Locale.US, "%.1f%%", cpu.usage)
                + " · 内存 " + memory.usedLabel() + " / " + memory.totalLabel()
                + (privileged ? "" : "（仅本应用进程）");
        render();
    }

    private void pushHistory(float c, float m, float n, float d) {
        if (historyCount >= HISTORY) {
            System.arraycopy(cpuHistory, 1, cpuHistory, 0, HISTORY - 1);
            System.arraycopy(memHistory, 1, memHistory, 0, HISTORY - 1);
            System.arraycopy(netHistory, 1, netHistory, 0, HISTORY - 1);
            System.arraycopy(diskHistory, 1, diskHistory, 0, HISTORY - 1);
            historyCount = HISTORY - 1;
        }
        cpuHistory[historyCount] = c;
        memHistory[historyCount] = m;
        netHistory[historyCount] = n;
        diskHistory[historyCount] = d;
        historyCount++;
    }

    private void updateTabs() {
        String[] tabs = {"进程", "性能", "详细信息"};
        for (int i = 0; i < tabBar.getChildCount() && i < tabs.length; i++) {
            View child = tabBar.getChildAt(i);
            if (child instanceof TextView) {
                TextView view = (TextView) child;
                view.setText(tabs[i]);
                view.setTextColor(i == tab ? WorkbenchUi.SCOPE_INK : WorkbenchUi.MUTED_READABLE);
                view.setBackground(WorkbenchUi.touch(context,
                        i == tab ? WorkbenchUi.SCOPE_BG : 0, 8));
            }
        }
        updateEndAction();
    }

    private void updateEndAction() {
        boolean canEnd = (tab == 0 && selectedApp != null && selectedUserId >= 0)
                || (tab == 2 && selectedPid > 0 && findEntry(selectedPid) != null
                    && findEntry(selectedPid).stoppable(selfPackage));
        endAction.setVisibility(canEnd ? View.VISIBLE : View.GONE);
    }

    private DesktopTaskManager.ProcessEntry findEntry(int pid) {
        for (DesktopTaskManager.ProcessEntry entry : entries) {
            if (entry.pid == pid) return entry;
        }
        return null;
    }

    private void terminateSelected() {
        final String pkg;
        final int userId;
        if (tab == 0) {
            pkg = selectedApp;
            userId = selectedUserId;
        } else {
            DesktopTaskManager.ProcessEntry entry = findEntry(selectedPid);
            if (entry == null || !entry.stoppable(selfPackage)) return;
            pkg = entry.packageName();
            userId = entry.userId();
        }
        if (pkg == null || pkg.isEmpty() || userId < 0) return;
        final String targetPkg = pkg;
        final int targetUserId = userId;
        endAction.setEnabled(false);
        worker.execute(() -> {
            boolean ok;
            try {
                ok = bridge.forceStop(targetPkg, targetUserId);
            } catch (Exception error) {
                ok = false;
            }
            final boolean stopped = ok;
            main.post(() -> {
                endAction.setEnabled(true);
                selectedApp = null;
                selectedPid = -1;
                updateEndAction();
                render();
                refresh();
                android.widget.Toast.makeText(context,
                        stopped ? "已结束 " + appLabel(targetPkg) : "无法结束 " + appLabel(targetPkg),
                        android.widget.Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void render() {
        content.removeAllViews();
        content.addView(headerLine());
        if (!privileged && entries.isEmpty()) {
            content.addView(note("无法读取全机进程，请确认已激活工作台"));
            return;
        }
        if (tab == 0) renderProcesses();
        else if (tab == 1) renderPerformance();
        else renderDetails();
        updateEndAction();
    }

    private TextView headerLine() {
        TextView line = WorkbenchUi.text(context, statusText, 11, WorkbenchUi.MUTED_READABLE);
        line.setPadding(WorkbenchUi.dp(context, 4), 0, WorkbenchUi.dp(context, 4), WorkbenchUi.dp(context, 6));
        return line;
    }

    private TextView note(String text) {
        TextView view = WorkbenchUi.text(context, text, 12, WorkbenchUi.MUTED);
        view.setPadding(WorkbenchUi.dp(context, 12), WorkbenchUi.dp(context, 10),
                WorkbenchUi.dp(context, 12), WorkbenchUi.dp(context, 10));
        return view;
    }

    private void renderProcesses() {
        content.addView(section("应用 (" + groups.size() + ")"));
        if (groups.isEmpty()) content.addView(note("暂无应用进程"));
        for (DesktopTaskManager.AppGroup group : groups) {
            boolean selected = group.stoppable && group.packageName.equals(selectedApp)
                    && group.userId == selectedUserId;
            LinearLayout row = metricRow(appLabel(group.packageName),
                    group.packageName + (group.processCount > 1 ? " · " + group.processCount + " 个进程" : ""),
                    group.cpuLabel(), group.memoryLabel(), selected);
            row.setOnClickListener(v -> {
                selectedApp = group.stoppable ? group.packageName : null;
                selectedUserId = group.stoppable ? group.userId : -1;
                render();
            });
            content.addView(row);
        }
        List<DesktopTaskManager.ProcessEntry> background = new ArrayList<>();
        for (DesktopTaskManager.ProcessEntry entry : entries) {
            if (entry.userId() < 0) background.add(entry);
        }
        background = DesktopTaskManager.sortByCpu(background);
        content.addView(section("后台进程 (" + background.size() + ")"));
        int limit = Math.min(18, background.size());
        for (int i = 0; i < limit; i++) {
            DesktopTaskManager.ProcessEntry entry = background.get(i);
            boolean selected = entry.pid == selectedPid;
            LinearLayout row = metricRow(entry.name, entry.user + " · " + entry.pid,
                    entry.cpuLabel(), entry.memoryLabel(), selected);
            row.setOnClickListener(v -> {
                selectedPid = entry.stoppable(selfPackage) ? entry.pid : -1;
                selectedApp = null;
                render();
            });
            content.addView(row);
        }
    }

    private void renderPerformance() {
        perfCard("CPU", String.format(Locale.US, "%.1f%%", cpu.usage),
                cpu.cores > 0 ? cpu.cores + " 核 · 全机使用率" : "等待采样",
                cpuHistory, 100f, 0xff7bc9f0);
        perfCard("内存", memory.usedLabel() + " / " + memory.totalLabel(),
                String.format(Locale.US, "已用 %.1f%%", memory.usedPercent()),
                memHistory, 100f, 0xff5ce0a0);
        perfCard("磁盘", formatKbps(currentReadKbps) + " 读 · " + formatKbps(currentWriteKbps) + " 写",
                "来自 /proc/diskstats", diskHistory, Math.max(1f, max(diskHistory)), 0xffffcf7a);
        perfCard("网络", formatKbps(currentRxKbps) + " 下行 · " + formatKbps(currentTxKbps) + " 上行",
                "来自系统流量统计", netHistory, Math.max(1f, max(netHistory)), 0xffb69dff);
        content.addView(note("每 2.5 秒刷新一次；曲线为最近 " + Math.max(historyCount, 0) + " 次采样"));
    }

    private void perfCard(String title, String value, String detail,
                          float[] history, float max, int color) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(WorkbenchUi.dp(context, 12), WorkbenchUi.dp(context, 10),
                WorkbenchUi.dp(context, 12), WorkbenchUi.dp(context, 6));
        card.setBackground(WorkbenchUi.shape(context, WorkbenchUi.GROUP_CARD, 12));
        LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(WorkbenchUi.text(context, title, 12, WorkbenchUi.SCOPE_INK));
        TextView val = WorkbenchUi.text(context, value, 15, WorkbenchUi.INK);
        val.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(0, -2, 1);
        valLp.leftMargin = WorkbenchUi.dp(context, 10);
        top.addView(val, valLp);
        card.addView(top, new LinearLayout.LayoutParams(-1, -2));
        card.addView(WorkbenchUi.text(context, detail, 10, WorkbenchUi.MUTED),
                new LinearLayout.LayoutParams(-1, -2));
        card.addView(new Sparkline(context, history, historyCount, max, color),
                new LinearLayout.LayoutParams(-1, WorkbenchUi.dp(context, 48)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = WorkbenchUi.dp(context, 8);
        content.addView(card, lp);
    }

    private void renderDetails() {
        LinearLayout head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(WorkbenchUi.dp(context, 8), WorkbenchUi.dp(context, 4),
                WorkbenchUi.dp(context, 8), WorkbenchUi.dp(context, 6));
        String[] cols = {"名称 / PID", "CPU", "内存", "用户"};
        float[] weights = {2.6f, .8f, 1f, 1.1f};
        for (int i = 0; i < cols.length; i++) {
            TextView cell = WorkbenchUi.text(context, cols[i] + (i == detailSort ? " ▾" : ""),
                    10, WorkbenchUi.SCOPE_INK);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, weights[i]);
            lp.rightMargin = WorkbenchUi.dp(context, 4);
            head.addView(cell, lp);
            final int sort = i;
            cell.setOnClickListener(v -> {
                detailSort = sort;
                render();
            });
        }
        content.addView(head);
        List<DesktopTaskManager.ProcessEntry> sorted = new ArrayList<>(entries);
        Comparator<DesktopTaskManager.ProcessEntry> cmp;
        if (detailSort == 0) cmp = Comparator.comparing(e -> e.name.toLowerCase(Locale.ROOT));
        else if (detailSort == 2) cmp = Comparator.comparingLong((DesktopTaskManager.ProcessEntry e) -> e.rssKb).reversed();
        else if (detailSort == 3) cmp = Comparator.comparingInt(e -> e.pid);
        else cmp = Comparator.comparingDouble((DesktopTaskManager.ProcessEntry e) -> e.cpu).reversed();
        sorted.sort(cmp);
        int limit = Math.min(DETAIL_LIMIT, sorted.size());
        for (int i = 0; i < limit; i++) {
            DesktopTaskManager.ProcessEntry entry = sorted.get(i);
            boolean selected = entry.pid == selectedPid;
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(WorkbenchUi.dp(context, 8), WorkbenchUi.dp(context, 6),
                    WorkbenchUi.dp(context, 8), WorkbenchUi.dp(context, 6));
            row.setBackground(WorkbenchUi.touch(context,
                    selected ? WorkbenchUi.SCOPE_BG : (i % 2 == 0 ? WorkbenchUi.GROUP : 0), 8));
            TextView name = WorkbenchUi.text(context, entry.name + " · " + entry.pid, 11,
                    selected ? WorkbenchUi.SCOPE_INK : WorkbenchUi.INK);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 2.6f));
            detailCell(row, entry.cpuLabel(), .8f, selected);
            detailCell(row, entry.memoryLabel(), 1f, selected);
            detailCell(row, entry.user, 1.1f, selected);
            row.setOnClickListener(v -> {
                selectedPid = entry.stoppable(selfPackage) ? entry.pid : -1;
                selectedApp = null;
                render();
            });
            content.addView(row);
        }
        if (entries.size() > limit) {
            content.addView(note("按当前排序显示前 " + limit + " / " + entries.size() + " 个进程"));
        }
    }

    private void detailCell(LinearLayout row, String text, float weight, boolean selected) {
        TextView cell = WorkbenchUi.text(context, text, 10,
                selected ? WorkbenchUi.SCOPE_INK : WorkbenchUi.MUTED_READABLE);
        cell.setGravity(Gravity.END);
        cell.setMaxLines(1);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, weight);
        lp.rightMargin = WorkbenchUi.dp(context, 4);
        row.addView(cell, lp);
    }

    private LinearLayout metricRow(String title, String subtitle, String cpu, String mem, boolean selected) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(WorkbenchUi.dp(context, 10), WorkbenchUi.dp(context, 7),
                WorkbenchUi.dp(context, 10), WorkbenchUi.dp(context, 7));
        row.setBackground(WorkbenchUi.touch(context,
                selected ? WorkbenchUi.SCOPE_BG : WorkbenchUi.GROUP, 9));
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(WorkbenchUi.text(context, title, 12,
                selected ? WorkbenchUi.SCOPE_INK : WorkbenchUi.INK));
        TextView sub = WorkbenchUi.text(context, subtitle, 10, WorkbenchUi.MUTED);
        sub.setMaxLines(1);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(sub);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 2.4f));
        TextView cpuView = WorkbenchUi.text(context, cpu, 11, WorkbenchUi.SCOPE_INK);
        cpuView.setGravity(Gravity.END);
        row.addView(cpuView, new LinearLayout.LayoutParams(0, -2, .8f));
        TextView memView = WorkbenchUi.text(context, mem, 11, WorkbenchUi.MUTED_READABLE);
        memView.setGravity(Gravity.END);
        row.addView(memView, new LinearLayout.LayoutParams(0, -2, 1.1f));
        return row;
    }

    private TextView section(String title) {
        TextView view = WorkbenchUi.text(context, title, 11, WorkbenchUi.SCOPE_INK);
        view.setPadding(WorkbenchUi.dp(context, 4), WorkbenchUi.dp(context, 8),
                WorkbenchUi.dp(context, 4), WorkbenchUi.dp(context, 4));
        return view;
    }

    private TextView tabButton(String label, boolean active) {
        TextView view = WorkbenchUi.text(context, label, 12,
                active ? WorkbenchUi.SCOPE_INK : WorkbenchUi.MUTED_READABLE);
        view.setGravity(Gravity.CENTER);
        view.setBackground(WorkbenchUi.touch(context, active ? WorkbenchUi.SCOPE_BG : 0, 8));
        return view;
    }

    private String appLabel(String pkg) {
        String cached = labels.get(pkg);
        if (cached != null) return cached;
        String label = pkg;
        try {
            ApplicationInfo info = packageManager.getApplicationInfo(pkg, 0);
            CharSequence sequence = info.loadLabel(packageManager);
            if (sequence != null && sequence.length() > 0) label = sequence.toString();
        } catch (Exception ignored) {
        }
        labels.put(pkg, label);
        return label;
    }

    private static String formatKbps(float kbps) {
        if (kbps >= 1024) return String.format(Locale.US, "%.1f MB/s", kbps / 1024f);
        return String.format(Locale.US, "%.0f KB/s", kbps);
    }

    private static float max(float[] values) {
        float result = 1f;
        for (float value : values) if (value > result) result = value;
        return result;
    }

    private static final class Sparkline extends View {
        private final float[] values;
        private final int count;
        private final float max;
        private final int color;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final Path area = new Path();

        Sparkline(Context context, float[] values, int count, float max, int color) {
            super(context);
            this.values = values;
            this.count = count;
            this.max = Math.max(1f, max);
            this.color = color;
            line.setColor(color);
            line.setStrokeWidth(WorkbenchUi.dp(context, 2));
            line.setStyle(Paint.Style.STROKE);
            fill.setColor(Color.argb(48, Color.red(color), Color.green(color), Color.blue(color)));
            fill.setStyle(Paint.Style.FILL);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (count < 2) return;
            float w = getWidth(), h = getHeight();
            float pad = WorkbenchUi.dp(getContext(), 4);
            float usableH = Math.max(1f, h - 2 * pad);
            path.reset();
            area.reset();
            for (int i = 0; i < count; i++) {
                float x = pad + i * (w - 2 * pad) / (HISTORY - 1);
                float y = h - pad - Math.min(1f, values[i] / max) * usableH;
                if (i == 0) {
                    path.moveTo(x, y);
                    area.moveTo(x, h - pad);
                    area.lineTo(x, y);
                } else {
                    path.lineTo(x, y);
                    area.lineTo(x, y);
                }
            }
            area.lineTo(pad + (count - 1) * (w - 2 * pad) / (HISTORY - 1), h - pad);
            area.close();
            canvas.drawPath(area, fill);
            canvas.drawPath(path, line);
        }
    }
}
