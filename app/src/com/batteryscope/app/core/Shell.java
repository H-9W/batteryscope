package com.batteryscope.app.core;

import android.os.ParcelFileDescriptor;

import com.batteryscope.app.Prefs;
import com.batteryscope.app.data.Units;

import java.io.ByteArrayOutputStream;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Shell 抽象层：Root（su）与 Shizuku（系统服务 dump）两条通道，统一对外。
 * 仅执行只读命令，不做任何写操作。
 */
public final class Shell {

    public enum Mode {NONE, ROOT, SHIZUKU}

    private static volatile Mode mode = Mode.NONE;
    private static volatile String note = "常规模式";
    private static volatile int blocked = 0;
    private static volatile String sysDir = "/sys/class/power_supply/battery";
    private static volatile long lastDetect = 0;

    private Shell() {
    }

    public static Mode mode() {
        return mode;
    }

    public static String note() {
        return note;
    }

    /** 被安全闸门拦下的命令数（正常应为 0；非 0 说明有代码试图越界，属于缺陷不是功能） */
    public static int blockedCount() {
        return blocked;
    }

    public static String sysDir() {
        return sysDir;
    }

    public static boolean active() {
        return mode != Mode.NONE;
    }

    public static void setNone(String why) {
        mode = Mode.NONE;
        note = why;
    }

    /** 探测两条通道，优先 Root；preferShizuku 时先试 Shizuku */
    public static synchronized void detect(boolean preferShizuku) {
        lastDetect = System.currentTimeMillis();
        Mode prev = mode;
        detectInner(preferShizuku);
        // 1.2.6：通道变了就把上一段通道的缓存读数作废。
        // 否则从 Root 切回常规模式后，75 秒内界面还在用特权通道的旧值，
        // 多核验证的 B 路也会显示一份其实已经读不到的数据。
        if (prev != mode) {
            try {
                com.batteryscope.app.data.BatteryReader.clearSysCache();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void detectInner(boolean preferShizuku) {
        // 1.2.4：用户手动锁定常规模式时，连探测都不做，确保不触发 su / Shizuku 授权弹窗
        if (Prefs.forceBase()) {
            mode = Mode.NONE;
            note = "常规模式（已锁定）";
            return;
        }
        if (preferShizuku && testShizuku()) {
            mode = Mode.SHIZUKU;
            note = "Shizuku 通道已连接";
            probeSysDir();
            return;
        }
        if (testRoot()) {
            mode = Mode.ROOT;
            note = "Root 通道已连接";
            probeSysDir();
            return;
        }
        if (testShizuku()) {
            mode = Mode.SHIZUKU;
            note = "Shizuku 通道已连接";
            probeSysDir();
            return;
        }
        mode = Mode.NONE;
        note = ShizukuBridge.classPresent() ? "未获得授权" : "未检测到 Root / Shizuku";
    }

    public static long lastDetect() {
        return lastDetect;
    }

    // ---------------------------------------------------------------- Root

    public static boolean testRoot() {
        try {
            String out = runRaw(new String[]{"su", "-c", "id"}, 6000);
            if (out != null && out.contains("uid=0")) return true;
            out = runRaw(new String[]{"su", "0", "id"}, 6000);
            return out != null && out.contains("uid=0");
        } catch (Throwable t) {
            return false;
        }
    }

    /** 系统里是否真的有 su（有 su 但拿不到 uid=0，说明只是没授权） */
    public static boolean hasSuBinary() {
        String[] paths = {"/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
                "/debug_ramdisk/su", "/data/adb/ksu/bin/su", "/data/adb/ap/bin/su"};
        for (String p : paths) {
            try {
                if (new java.io.File(p).exists()) return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /** 是否刷过 Root（KernelSU / SukiSU / Magisk / APatch 的后台目录存在） */
    public static boolean hasRootBackend() {
        String[] dirs = {"/data/adb/ksu", "/data/adb/magisk", "/data/adb/ap", "/data/adb/sukisu"};
        for (String p : dirs) {
            try {
                if (new java.io.File(p).exists()) return true;
            } catch (Throwable ignored) {
            }
        }
        return hasSuBinary();
    }

    private static String runRaw(String[] argv, int timeoutMs) throws IOException {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(argv);
            final ByteArrayOutputStream bos = new ByteArrayOutputStream();
            final InputStream es = p.getErrorStream();
            Thread errEater = new Thread(new Runnable() {
                @Override
                public void run() {
                    drain(es, bos, 4096);
                }
            });
            errEater.setDaemon(true);
            errEater.start();
            drain(p.getInputStream(), bos, 8 * 1024 * 1024);
            boolean finished = waitQuiet(p, timeoutMs);
            if (!finished) p.destroy();
            try {
                errEater.join(1500);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            return bos.toString("UTF-8");
        } finally {
            if (p != null) {
                try {
                    p.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void drain(InputStream in, ByteArrayOutputStream out, int limit) {
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (out.size() < limit) out.write(buf, 0, n);
            }
        } catch (IOException ignored) {
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static boolean waitQuiet(Process p, int ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            try {
                p.exitValue();
                return true;
            } catch (IllegalThreadStateException e) {
                try {
                    Thread.sleep(20);
                } catch (InterruptedException ignored) {
                }
            }
        }
        return false;
    }

    /** Root 执行任意只读命令（自动合并 stderr） */
    public static String rootExec(String cmd, int timeoutMs) {
        try {
            return runRaw(new String[]{"su", "-c", cmd + " 2>&1"}, timeoutMs);
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------- Shizuku

    public static boolean testShizuku() {
        try {
            return ShizukuBridge.alive() && ShizukuBridge.hasPermission();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 取系统服务 binder 的 dumpsys 输出（Shizuku 通道，binder 直调） */
    public static String shizukuDump(String service, String[] args, int timeoutMs) {
        ParcelFileDescriptor[] pipe = null;
        try {
            android.os.IBinder b = ShizukuBridge.systemService(service);
            if (b == null) return null;
            pipe = ParcelFileDescriptor.createPipe();
            b.dump(pipe[1].getFileDescriptor(), args);
            try {
                pipe[1].close();
            } catch (IOException ignored) {
            }
            pipe[1] = null;
            FileDescriptor fd = pipe[0].getFileDescriptor();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            FileInputStream in = new FileInputStream(fd);
            final InputStream fin = in;
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    drain(fin, bos, 16 * 1024 * 1024);
                }
            });
            reader.setDaemon(true);
            reader.start();
            reader.join(timeoutMs);
            return bos.toString("UTF-8");
        } catch (Throwable t) {
            return null;
        } finally {
            if (pipe != null) {
                for (ParcelFileDescriptor p : pipe) {
                    if (p != null) {
                        try {
                            p.close();
                        } catch (IOException ignored) {
                        }
                    }
                }
            }
        }
    }

    /**
     * Shizuku 通道执行只读命令（1.0.3 新增）。
     * 走 Shizuku 服务 fork 出的 sh 进程，可以直接用管道 / grep 只取需要的行，
     * 比 binder.dump() 把整份服务输出序列化进内存便宜一个数量级。
     */
    public static String shizukuExec(String script, int timeoutMs) {
        Process p = null;
        try {
            p = ShizukuBridge.newProcess(new String[]{"/system/bin/sh", "-c", script});
            if (p == null) return null;
            final ByteArrayOutputStream bos = new ByteArrayOutputStream();
            final InputStream es = p.getErrorStream();
            Thread errEater = new Thread(new Runnable() {
                @Override
                public void run() {
                    drain(es, bos, 4096);
                }
            });
            errEater.setDaemon(true);
            errEater.start();
            drain(p.getInputStream(), bos, 8 * 1024 * 1024);
            if (!waitQuiet(p, timeoutMs)) p.destroy();
            try {
                errEater.join(1200);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            return bos.toString("UTF-8");
        } catch (Throwable t) {
            return null;
        } finally {
            destroyQuiet(p);
        }
    }

    private static void destroyQuiet(Process p) {
        try {
            if (p != null) p.destroy();
        } catch (Throwable ignored) {
        }
    }

    // -------------------------------------------------------------- 统一入口

    /** 等价于 dumpsys <service> <args...> */
    public static String dump(String service, String[] args, int timeoutMs) {
        if (!active()) return null;
        StringBuilder sb = new StringBuilder("dumpsys ").append(service);
        if (args != null) {
            for (String a : args) sb.append(' ').append(a);
        }
        String cmd = sb.toString();
        if (!readOnly(cmd)) {
            blocked++;
            return null;
        }
        if (mode == Mode.ROOT) {
            return rootExec(cmd, timeoutMs);
        }
        if (mode == Mode.SHIZUKU) {
            // 先用 Shizuku 远程进程跑完整命令（能拿到 dumpsys 的完整输出），失败再退回 binder dump
            String out = shizukuExec(cmd + " 2>&1", timeoutMs);
            if (out != null && out.length() > 8) return out;
            return shizukuDump(service, args, timeoutMs);
        }
        return null;
    }

    /** 供应用排行使用的 batterystats CSV（只取需要的行） */
    public static String batteryStatsCsv(int timeoutMs) {
        String inner = "dumpsys batterystats -c | grep -E ',(l,pwi,uid|i,uid),'";
        if (!readOnly(inner)) {
            blocked++;
            return null;
        }
        if (mode == Mode.ROOT) {
            return rootExec(inner + " ; echo __END__", timeoutMs);
        }
        if (mode == Mode.SHIZUKU) {
            // 远程进程里直接 grep，只回传几十行，不再把整份 dumpsys 塞进客户端内存
            String out = shizukuExec(inner + " ; echo __END__", timeoutMs);
            if (out != null && out.length() > 16) return out;
            return shizukuDump("batterystats", new String[]{"-c"}, timeoutMs);
        }
        return null;
    }

    // ------------------------------------------------------------ sysfs 探测

    /**
     * 探测电池节点目录。
     *
     * <p>1.2.2：从「只认 5 个固定目录」改成「先试常见目录，再扫整个 power_supply」，
     * 覆盖小米 / OPPO / 一加 / realme / 华为 / 荣耀 / vivo / iQOO / 三星 / 魅族 / 努比亚 /
     * 摩托罗拉 / 索尼 / 华硕 / 联想 / 中兴 / 传音等 Android 机型（苹果不在支持范围）。</p>
     */
    public static void probeSysDir() {
        if (mode == Mode.NONE) return;
        String cmd = "for d in /sys/class/power_supply/battery /sys/class/power_supply/bms " +
                "/sys/class/power_supply/primary /sys/class/power_supply/Battery " +
                "/sys/class/power_supply/maxfg /sys/class/power_supply/sec-battery " +
                "/sys/class/power_supply/battery_charging /sys/class/power_supply/fg_battery; do " +
                "if [ -r $d/voltage_now ] || [ -r $d/voltage_avg ] || [ -r $d/current_now ] " +
                "|| [ -r $d/charge_counter ] || [ -r $d/capacity ]; then echo \"DIR=$d\"; exit 0; fi; done; " +
                "for d in /sys/class/power_supply/*; do " +
                "if [ -r $d/voltage_now ] || [ -r $d/voltage_avg ] || [ -r $d/current_now ] " +
                "|| [ -r $d/charge_counter ]; then echo \"DIR=$d\"; exit 0; fi; done";
        String out = runAsRootOrShizuku(cmd, 7000);
        if (out != null) {
            String line = out.trim();
            int i = line.indexOf("DIR=");
            if (i >= 0) {
                String d = line.substring(i + 4).trim();
                if (d.startsWith("/sys")) sysDir = d.split("\n")[0].trim();
            }
        }
    }

    /** 批量读取电池节点（一次 su / 一次远程进程，避免频繁拉起进程） */
    public static SysData readSysfs() {
        SysData sd = new SysData();
        if (mode == Mode.NONE) return sd;
        // 1.2.2：同一份数据在不同厂商可能叫 voltage_now / voltage_avg / vbat…
        // 按优先顺序 cat，取第一个非空行；容量、循环次数再从 bms 兜底。
        String cmd = "D=" + sysDir + "; " +
                "printf 'volt=%s\\n' \"$(cat $D/voltage_now $D/voltage_avg $D/voltage $D/vbat 2>/dev/null | head -1)\"; " +
                "printf 'cur=%s\\n' \"$(cat $D/current_now $D/current_avg $D/current $D/ibat 2>/dev/null | head -1)\"; " +
                "printf 'temp=%s\\n' \"$(cat $D/temp $D/temp_now $D/batt_temp 2>/dev/null | head -1)\"; " +
                "printf 'cc=%s\\n' \"$(cat $D/charge_counter $D/charge_now 2>/dev/null | head -1)\"; " +
                "printf 'full=%s\\n' \"$(cat $D/charge_full 2>/dev/null | head -1)\"; " +
                "printf 'design=%s\\n' \"$(cat $D/charge_full_design 2>/dev/null | head -1)\"; " +
                "printf 'cyc=%s\\n' \"$(cat $D/cycle_count /sys/class/power_supply/bms/cycle_count 2>/dev/null | head -1)\"; " +
                "printf 'cap=%s\\n' \"$(cat $D/capacity 2>/dev/null | head -1)\"; " +
                "printf 'status=%s\\n' \"$(cat $D/status 2>/dev/null | head -1)\"; " +
                "printf 'health=%s\\n' \"$(cat $D/health 2>/dev/null | head -1)\"";
        String out = runAsRootOrShizuku(cmd, 8000);
        if (out == null || out.length() == 0) return sd;
        // 1.2.6：先把 status 取出来，判电流单位要用「当时是否在充电」
        boolean charging = false;
        for (String line : out.split("\n")) {
            if (line.startsWith("status=")) {
                String v = line.substring(7).trim().toLowerCase();
                charging = v.contains("charg") || v.contains("full");
                break;
            }
        }
        for (String line : out.split("\n")) {
            int e = line.indexOf('=');
            if (e <= 0) continue;
            String k = line.substring(0, e).trim();
            String v = line.substring(e + 1).trim();
            if (v.length() == 0) continue;
            try {
                if (k.equals("volt")) {
                    long uV = Long.parseLong(v);
                    int mv = 0;
                    if (uV > 10000) mv = (int) Math.round(uV / 1000.0);
                    else if (uV > 0) mv = (int) (uV > 100 ? uV : uV * 1000);
                    // 1.2.6：超出锂电池物理范围的电压当没读到，别拿 0 或 5000 去算功率
                    if (Units.voltPlausible(mv)) sd.voltMv = mv;
                } else if (k.equals("cur")) {
                    long c = Long.parseLong(v);
                    // 1.2.6：单位不再靠「小于 20000 乘 1000」。PLC110 的 current_now=162
                    // 单位就是 mA（≈0.6 W），旧规则会乘成 162000 µA（≈0.64 W 倒是对的），
                    // 但待机 8 mA 的机型就会被放大成 8 A。这里按物理合理带双向判。
                    sd.curUa = Units.toMicroAmp("sys", c, sd.voltMv, true, charging);
                } else if (k.equals("temp")) {
                    long t = Long.parseLong(v);
                    // 多数机型 sysfs temp 以 0.1℃ 为单位（如 280），少数直接给整度或 1e-3℃
                    if (t >= 1000) sd.tempTenth = (int) Math.round(t / 100.0);
                    else if (t >= 100) sd.tempTenth = (int) t;
                    else if (t > 0) sd.tempTenth = (int) (t * 10);
                } else if (k.equals("cc")) {
                    sd.ccUah = Long.parseLong(v);
                } else if (k.equals("full")) {
                    sd.fullUah = Long.parseLong(v);
                } else if (k.equals("design")) {
                    sd.designUah = Long.parseLong(v);
                } else if (k.equals("cyc")) {
                    sd.cycles = Integer.parseInt(v.trim());
                } else if (k.equals("cap")) {
                    sd.capacity = Integer.parseInt(v.trim());
                } else if (k.equals("status")) {
                    sd.status = v;
                } else if (k.equals("health")) {
                    sd.health = v;
                }
                sd.ok = true;
            } catch (NumberFormatException ignored) {
            }
        }
        // 1.2.2：个别厂商把容量/循环放在 bms，而电压电流在 battery：一次读不到就补一次
        if (sd.fullUah <= 0 || sd.designUah <= 0) {
            SysData alt = readSysfsFrom("/sys/class/power_supply/bms", sd);
            if (alt != null) sd = alt;
        }
        return sd;
    }

    /** 从指定目录补读慢变量（不覆盖已有的电压电流） */
    private static SysData readSysfsFrom(String dir, SysData base) {
        String cmd = "D=" + dir + "; " +
                "printf 'full=%s\\n' \"$(cat $D/charge_full 2>/dev/null | head -1)\"; " +
                "printf 'design=%s\\n' \"$(cat $D/charge_full_design 2>/dev/null | head -1)\"; " +
                "printf 'cyc=%s\\n' \"$(cat $D/cycle_count 2>/dev/null | head -1)\"";
        String out = runAsRootOrShizuku(cmd, 5000);
        if (out == null) return base;
        for (String line : out.split("\n")) {
            int e = line.indexOf('=');
            if (e <= 0) continue;
            String k = line.substring(0, e).trim();
            String v = line.substring(e + 1).trim();
            if (v.length() == 0) continue;
            try {
                if (k.equals("full") && base.fullUah <= 0) base.fullUah = Long.parseLong(v);
                else if (k.equals("design") && base.designUah <= 0) base.designUah = Long.parseLong(v);
                else if (k.equals("cyc") && base.cycles < 0) base.cycles = Integer.parseInt(v);
            } catch (NumberFormatException ignored) {
            }
        }
        return base;
    }

    /** 统一走 Root 或 Shizuku，失败时换另一条通道再试一次（Magisk 被系统冻结时常见超时） */
    private static String runAsRootOrShizuku(String cmd, int timeoutMs) {
        // 1.2.5：只在应用自己拼出来的只读命令上执行，拒绝任何写入/破坏性操作
        if (!readOnly(cmd)) {
            blocked++;
            return null;
        }
        String out = mode == Mode.ROOT ? rootExec(cmd, timeoutMs) : shizukuExec(cmd, timeoutMs);
        if (out == null || out.trim().length() == 0) {
            try {
                Thread.sleep(120);
            } catch (InterruptedException ignored) {
            }
            out = mode == Mode.ROOT ? rootExec(cmd, timeoutMs + 2000)
                    : shizukuExec(cmd, timeoutMs + 2000);
        }
        return out;
    }

    /**
     * 1.2.5 安全闸门：应用只该做只读采集。
     * 白名单式拦截——出现重定向、危险命令、或管道接到非只读工具上，一律不执行。
     * 不是"尽量小心"，而是让「应用只能读」成为代码层面的硬约束。
     */
    private static boolean readOnly(String cmd) {
        if (cmd == null || cmd.length() == 0) return false;
        String c = cmd.toLowerCase();
        // 只允许一种重定向：把 stderr / stdout 丢进 /dev/null（读不存在节点时的常规写法）。
        // 其余任何重定向都意味着写文件，直接拒绝。
        String body = c.replace("2>/dev/null", " ").replace("1>/dev/null", " ")
                .replace(">/dev/null", " ");
        if (body.contains(">") || body.contains("&&")) return false;
        // 危险命令按"词"判断，避免误伤路径里的字母组合（也避免漏掉 "x; rm -rf"）
        String padded = " " + body.replace(";", " ; ").replace("|", " | ") + " ";
        String[] banned = {
                " rm ", " mv ", " cp ", " dd ", " chmod", " chown", " mount", " umount",
                " reboot", " shutdown", " setprop", " resetprop", " insmod", " mkfs",
                " truncate", " tee ", " install ", " kill ", " killall", " ln ", " touch ",
                " pm ", " am ", " settings ", " su ", " sh ", " bash "
        };
        for (String b : banned) {
            if (padded.contains(b)) return false;
        }
        // 管道只允许接到只读过滤工具上（"||" 是逻辑或，不是管道，跳过）
        int from = 0;
        while (true) {
            int i = c.indexOf('|', from);
            if (i < 0) break;
            if (i + 1 < c.length() && c.charAt(i + 1) == '|') {
                from = i + 2;
                continue;
            }
            String after = c.substring(i + 1).trim();
            if (!(after.startsWith("head") || after.startsWith("tail")
                    || after.startsWith("grep") || after.startsWith("wc")
                    || after.startsWith("sort") || after.startsWith("awk")
                    || after.startsWith("cut") || after.startsWith("tr "))) {
                return false;
            }
            from = i + 1;
        }
        // 命令体必须落在可读目录或只读工具上
        return c.contains("/sys/") || c.contains("/proc/")
                || c.equals("id") || c.startsWith("id ")
                || c.startsWith("dumpsys");
    }

    public static class SysData {
        public boolean ok;
        public int voltMv;
        public int curUa;
        public int tempTenth;
        public long ccUah;
        public long fullUah;
        public long designUah;
        public int cycles = -1;
        public int capacity;
        public String status;
        public String health;
    }

    // ------------------------------------------------------- 慢变量缓存（健康度/设计容量/循环）

    private static volatile SysData detailCache;
    private static volatile long detailAt = 0;

    /**
     * 满充容量 / 设计容量 / 循环次数这类慢变量，10 分钟读一次就够，
     * 没必要每 5 秒为它们再起一个进程。
     */
    public static synchronized SysData readSysfsDetail() {
        long now = System.currentTimeMillis();
        SysData cache = detailCache;
        if (cache != null && now - detailAt < 10 * 60 * 1000L) return cache;
        SysData d = readSysfs();
        if (d.ok) {
            detailCache = d;
            detailAt = now;
        }
        return d;
    }

    /** 只取已经缓存好的慢变量，绝不阻塞（UI 线程可以放心调） */
    public static SysData peekSysfsDetail() {
        SysData cache = detailCache;
        if (cache == null) return null;
        if (System.currentTimeMillis() - detailAt > 30 * 60 * 1000L) return cache;
        return cache;
    }

    public static List<String> splitLines(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String line : s.split("\n")) {
            if (line.trim().length() > 0) out.add(line);
        }
        return out;
    }
}
