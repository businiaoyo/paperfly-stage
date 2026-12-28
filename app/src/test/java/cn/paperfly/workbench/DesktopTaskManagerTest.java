package cn.paperfly.workbench;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public final class DesktopTaskManagerTest {
    private static final String TOP =
            "Tasks: 835 total,   3 running, 832 sleeping,   0 stopped,   0 zombie\n"
                    + "  Mem:    11586M total,    11312M used,      274M free,        2M buffers\n"
                    + "  Swap:    12287M total,     1760M used,    10527M free,     2143M cached\n"
                    + "800%cpu 166%user   3%nice 162%sys 428%idle   0%iow  38%irq   3%sirq   0%host\n"
                    + "  PID USER         PR  NI VIRT  RES  SHR S[%CPU] %MEM     TIME+ ARGS\n"
                    + "13653 u0_a294      10 -10 251G 0.9G 525M S 75.8   8.7   1:10.40 tv.danmaku.bili\n"
                    + "14595 u0_a253      20   0  17G 267M 159M S 41.3   2.3   0:32.19 cn.paperfly.workbench\n"
                    + " 2042 system       -3  -8  13G  67M  38M S 37.9   0.5  25:16.60 surfaceflinger\n"
                    + " 2121 root         RT   0  12G 4.5M 2.8M R 13.7   0.0   9:06.56 [aptouch_daemon]\n"
                    + "18255 shell        20   0  12G 4.5M 2.8M R 13.7   0.0   0:00.05 top -n 1 -b\n";

    @Test public void parsesRealTopOutputWithoutConfusingHeader() {
        List<DesktopTaskManager.ProcessEntry> entries = DesktopTaskManager.parseTop(TOP);
        assertEquals(5, entries.size());
        DesktopTaskManager.ProcessEntry first = entries.get(0);
        assertEquals(13653, first.pid);
        assertEquals("tv.danmaku.bili", first.name);
        assertEquals("tv.danmaku.bili", first.packageName());
        assertEquals(75.8f, first.cpu, 0.01f);
        assertEquals(943718L, first.rssKb);
        assertEquals("75.8%", first.cpuLabel());
        assertEquals(0, first.userId());
        assertTrue(first.stoppable("cn.paperfly.workbench"));
    }

    @Test public void systemAndWorkbenchProcessesAreProtected() {
        for (DesktopTaskManager.ProcessEntry entry : DesktopTaskManager.parseTop(TOP)) {
            if (entry.name.equals("cn.paperfly.workbench")
                    || entry.name.equals("surfaceflinger")
                    || entry.user.equals("root") || entry.user.equals("shell")) {
                assertFalse(entry.name + " must be protected",
                        entry.stoppable("cn.paperfly.workbench"));
            }
        }
        assertFalse(DesktopTaskManager.isStoppable("com.example.app:remote", "u0_a123", "com.example.app"));
        assertTrue(DesktopTaskManager.isStoppable("com.example.app:remote", "u10_a123", "cn.paperfly.workbench"));
        assertEquals(10, DesktopTaskManager.userIdOf("u10_a123"));
        assertEquals(-1, DesktopTaskManager.userIdOf("system"));
    }

    @Test public void sortingAndSummaryFollowLiveReadings() {
        List<DesktopTaskManager.ProcessEntry> entries = DesktopTaskManager.parseTop(TOP);
        assertEquals("tv.danmaku.bili", DesktopTaskManager.sortByCpu(entries).get(0).name);
        assertEquals("tv.danmaku.bili", DesktopTaskManager.sortByMemory(entries).get(0).name);
        assertTrue(DesktopTaskManager.summary(TOP).contains("835 total"));
        assertTrue(DesktopTaskManager.summary(TOP).contains("11586M total"));
        assertTrue(DesktopTaskManager.parseTop(null).isEmpty());
    }

    @Test public void performanceStatsParseRealTopHeader() {
        DesktopTaskManager.CpuStats cpu = DesktopTaskManager.parseCpu(TOP);
        assertEquals(8, cpu.cores);
        assertEquals(46.5f, cpu.usage, 0.1f);
        DesktopTaskManager.MemoryStats memory = DesktopTaskManager.parseMemory(TOP);
        assertEquals(11586L * 1024L, memory.totalKb);
        assertEquals(11312L * 1024L, memory.usedKb);
        assertEquals("11.0 GB", memory.usedLabel());
        assertTrue(memory.usedPercent() > 97f);
        assertEquals(0, DesktopTaskManager.parseCpu(null).cores);
    }

    @Test public void appGroupsAggregateMultipleProcessesAndProtectWorkbench() {
        String top = TOP + "18700 u0_a294      20   0  18G 180M 100M S  3.0   1.5   0:01.00 tv.danmaku.bili:push\n";
        List<DesktopTaskManager.AppGroup> groups =
                DesktopTaskManager.appGroups(DesktopTaskManager.parseTop(top), "cn.paperfly.workbench");
        assertEquals(2, groups.size());
        assertEquals("tv.danmaku.bili", groups.get(0).packageName);
        assertEquals(2, groups.get(0).processCount);
        assertEquals(78.8f, groups.get(0).cpu, 0.01f);
        assertTrue(groups.get(0).stoppable);
        assertEquals("cn.paperfly.workbench", groups.get(1).packageName);
        assertFalse(groups.get(1).stoppable);
        assertEquals("78.8%", groups.get(0).cpuLabel());
    }

    @Test public void diskCountersSumSectorDeltas() {
        String diskstats = "   8       0 sda 100 0 200 300 400 0 500 600 0 700\n"
                + "   8       1 sda1 10 0 20 30 40 0 50 60 0 70\n";
        long[] counters = DesktopTaskManager.diskCounters(diskstats);
        assertEquals(220L * 512L, counters[0]);
        assertEquals(550L * 512L, counters[1]);
        assertArrayEquals(new long[]{0, 0}, DesktopTaskManager.diskCounters(null));
    }
}
