package cn.paperfly.workbench;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure parsing, sorting and safety rules for the PC desktop task manager. */
final class DesktopTaskManager {
    static final class ProcessEntry {
        final int pid;
        final String user;
        final String name;
        final String args;
        final float cpu;
        final float mem;
        final long rssKb;
        final String state;

        ProcessEntry(int pid, String user, String name, String args,
                     float cpu, float mem, long rssKb, String state) {
            this.pid = pid;
            this.user = user;
            this.name = name;
            this.args = args;
            this.cpu = cpu;
            this.mem = mem;
            this.rssKb = rssKb;
            this.state = state;
        }

        String cpuLabel() { return String.format(Locale.US, "%.1f%%", cpu); }

        String memoryLabel() {
            return rssKb >= 1024 ? String.format(Locale.US, "%.1f MB", rssKb / 1024f) : rssKb + " KB";
        }

        String packageName() { return packageOf(name); }

        int userId() { return userIdOf(user); }

        boolean stoppable(String selfPackage) { return isStoppable(name, user, selfPackage); }
    }

    private static final Pattern ROW = Pattern.compile(
            "^\\s*(\\d+)\\s+(\\S+)\\s+(-?\\d+|RT)\\s+(-?\\d+|rt)\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)"
                    + "\\s+([A-Za-z<]+)\\s*([0-9.]+)\\s+([0-9.]+)\\s+(\\S+)\\s*(.*)$");
    private static final Pattern USER = Pattern.compile("^u(\\d+)_[ai]\\d+$");
    private static final Pattern SIZE = Pattern.compile("^([0-9.]+)([KMGTP]?)$");
    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+");
    // Header lines carry trailing fields (%iow, buffers, cached); match a prefix, never the full line.
    private static final Pattern CPU_LINE = Pattern.compile("^\\s*(\\d+)%cpu\\b.*?(\\d+)%idle\\b");
    private static final Pattern MEM_LINE = Pattern.compile(
            "^\\s*Mem:\\s+(\\d+)M total,\\s+(\\d+)M used,\\s+(\\d+)M free");

    private DesktopTaskManager() {}

    static List<ProcessEntry> parseTop(String output) {
        List<ProcessEntry> entries = new ArrayList<>();
        if (output == null) return entries;
        boolean headerSeen = false;
        for (String line : output.split("\n")) {
            if (!headerSeen) {
                if (line.contains("PID") && line.contains("USER")) headerSeen = true;
                continue;
            }
            Matcher m = ROW.matcher(line);
            if (!m.matches()) continue;
            try {
                int pid = Integer.parseInt(m.group(1));
                String user = m.group(2);
                float cpu = Float.parseFloat(m.group(9));
                float mem = Float.parseFloat(m.group(10));
                long rssKb = parseSizeKb(m.group(6));
                String args = m.group(12).trim();
                String name = firstToken(args);
                if (!name.isEmpty()) entries.add(new ProcessEntry(
                        pid, user, name, args, cpu, mem, rssKb, m.group(8)));
            } catch (NumberFormatException ignored) {
            }
        }
        return entries;
    }

    static String summary(String output) {
        if (output == null) return "";
        String tasks = "", memory = "";
        for (String line : output.split("\n")) {
            String trimmed = line.trim();
            if (tasks.isEmpty() && trimmed.startsWith("Tasks:")) tasks = trimmed;
            else if (memory.isEmpty() && trimmed.startsWith("Mem:")) memory = trimmed;
        }
        return (tasks + "  ·  " + memory).trim();
    }

    static List<ProcessEntry> sortByCpu(List<ProcessEntry> source) {
        List<ProcessEntry> out = new ArrayList<>(source);
        out.sort(Comparator.comparingDouble((ProcessEntry e) -> e.cpu)
                .thenComparingDouble(e -> e.rssKb).reversed());
        return out;
    }

    static List<ProcessEntry> sortByMemory(List<ProcessEntry> source) {
        List<ProcessEntry> out = new ArrayList<>(source);
        out.sort(Comparator.comparingLong((ProcessEntry e) -> e.rssKb).reversed());
        return out;
    }

    /** Only ordinary app processes are stoppable; system/root and the Workbench itself are protected. */
    static boolean isStoppable(String name, String user, String selfPackage) {
        if (name == null || user == null || !USER.matcher(user).matches()) return false;
        if (selfPackage != null && !selfPackage.isEmpty() && name.startsWith(selfPackage)) return false;
        if (name.contains("shizuku") || name.contains("systemui")) return false;
        return packageOf(name).contains(".");
    }

    static String packageOf(String name) {
        if (name == null) return "";
        int colon = name.indexOf(':');
        return colon > 0 ? name.substring(0, colon) : name;
    }

    static int userIdOf(String user) {
        if (user == null) return -1;
        Matcher m = USER.matcher(user);
        return m.matches() ? Integer.parseInt(m.group(1)) : -1;
    }

    private static long parseSizeKb(String size) {
        Matcher m = SIZE.matcher(size);
        if (!m.matches()) return 0;
        try {
            double value = Double.parseDouble(m.group(1));
            switch (m.group(2)) {
                case "G": return Math.round(value * 1048576);
                case "M": return Math.round(value * 1024);
                case "K": return Math.round(value);
                case "T": return Math.round(value * 1073741824L);
                default: return Math.round(value);
            }
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static String firstToken(String args) {
        if (args == null || args.isEmpty()) return "";
        int end = 0;
        while (end < args.length() && !Character.isWhitespace(args.charAt(end))) end++;
        String token = args.substring(0, end);
        int slash = token.lastIndexOf('/');
        return slash >= 0 ? token.substring(slash + 1) : token;
    }

    static final class CpuStats {
        final int cores;
        final float usage;
        CpuStats(int cores, float usage) { this.cores = cores; this.usage = usage; }
    }

    static final class MemoryStats {
        final long totalKb, usedKb, freeKb;
        MemoryStats(long totalKb, long usedKb, long freeKb) {
            this.totalKb = totalKb;
            this.usedKb = usedKb;
            this.freeKb = freeKb;
        }
        String usedLabel() { return formatMb(usedKb); }
        String totalLabel() { return formatMb(totalKb); }
        float usedPercent() { return totalKb > 0 ? usedKb * 100f / totalKb : 0f; }
    }

    static final class AppGroup {
        String packageName;
        int pid;
        int userId;
        float cpu;
        long rssKb;
        int processCount;
        boolean stoppable;
        String label() { return packageName; }
        String memoryLabel() {
            return rssKb >= 1024 ? String.format(Locale.US, "%.1f MB", rssKb / 1024f) : rssKb + " KB";
        }
        String cpuLabel() { return String.format(Locale.US, "%.1f%%", cpu); }
    }

    /** Group ordinary app UID processes by package, matching the Windows Processes tab. */
    static List<AppGroup> appGroups(List<ProcessEntry> entries, String selfPackage) {
        Map<String, AppGroup> groups = new LinkedHashMap<>();
        for (ProcessEntry entry : entries) {
            int uid = entry.userId();
            if (uid < 0) continue;
            String pkg = packageOf(entry.name);
            if (!PACKAGE.matcher(pkg).matches()) continue;
            AppGroup group = groups.get(pkg);
            if (group == null) {
                group = new AppGroup();
                group.packageName = pkg;
                group.pid = entry.pid;
                group.userId = uid;
                groups.put(pkg, group);
            }
            group.cpu += entry.cpu;
            group.rssKb += entry.rssKb;
            group.processCount++;
            if (entry.rssKb > 0 && group.pid == 0) group.pid = entry.pid;
            boolean allowed = isStoppable(entry.name, entry.user, selfPackage);
            group.stoppable = group.processCount == 1 ? allowed : group.stoppable && allowed;
        }
        List<AppGroup> out = new ArrayList<>(groups.values());
        out.sort(Comparator.comparingDouble((AppGroup g) -> g.cpu)
                .thenComparingLong(g -> g.rssKb).reversed());
        return out;
    }

    static CpuStats parseCpu(String output) {
        if (output == null) return new CpuStats(0, 0);
        for (String line : output.split("\n")) {
            Matcher m = CPU_LINE.matcher(line);
            if (m.find()) {
                int total = Integer.parseInt(m.group(1));
                int idle = Integer.parseInt(m.group(2));
                if (total <= 0) break;
                int cores = Math.max(1, total / 100);
                return new CpuStats(cores, Math.max(0f, (total - idle) * 100f / total));
            }
        }
        return new CpuStats(0, 0);
    }

    static MemoryStats parseMemory(String output) {
        if (output == null) return new MemoryStats(0, 0, 0);
        for (String line : output.split("\n")) {
            Matcher m = MEM_LINE.matcher(line);
            if (m.find()) {
                return new MemoryStats(Long.parseLong(m.group(1)) * 1024L,
                        Long.parseLong(m.group(2)) * 1024L,
                        Long.parseLong(m.group(3)) * 1024L);
            }
        }
        return new MemoryStats(0, 0, 0);
    }

    /** Total bytes read/written from /proc/diskstats (sectors of 512 bytes). */
    static long[] diskCounters(String output) {
        long read = 0, write = 0;
        if (output == null) return new long[]{0, 0};
        for (String line : output.split("\n")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 10) continue;
            try {
                read += Long.parseLong(parts[5]) * 512L;
                write += Long.parseLong(parts[9]) * 512L;
            } catch (NumberFormatException ignored) {
            }
        }
        return new long[]{read, write};
    }

    private static String formatMb(long kb) {
        if (kb >= 1048576L) return String.format(Locale.US, "%.1f GB", kb / 1048576f);
        return String.format(Locale.US, "%.0f MB", kb / 1024f);
    }
}
