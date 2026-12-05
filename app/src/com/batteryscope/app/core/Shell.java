package com.batteryscope.app.core;

import android.os.ParcelFileDescriptor;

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
    private static volatile String note = "未激活";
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
        if (preferShizuku && testShizuku()) {
            mode = Mode.SHIZUKU;
            note = "Shizuku 通道已连接";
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

    /** 取系统服务 binder 的 dumpsys 输出（Shizuku 通道） */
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

    // -------------------------------------------------------------- 统一入口

    /** 等价于 dumpsys <service> <args...> */
    public static String dump(String service, String[] args, int timeoutMs) {
        if (mode == Mode.ROOT) {
            StringBuilder sb = new StringBuilder("dumpsys ").append(service);
            if (args != null) {
                for (String a : args) sb.append(' ').append(a);
            }
            return rootExec(sb.toString(), timeoutMs);
        }
        if (mode == Mode.SHIZUKU) {
            return shizukuDump(service, args, timeoutMs);
        }
        return null;
    }

    /** 供应用排行使用的 batterystats CSV（只取需要的行） */
    public static String batteryStatsCsv(int timeoutMs) {
        if (mode == Mode.ROOT) {
            return rootExec("dumpsys batterystats -c | grep -E ',(l,pwi,uid|i,uid),' ; echo __END__", timeoutMs);
        }
        if (mode == Mode.SHIZUKU) {
            return shizukuDump("batterystats", new String[]{"-c"}, timeoutMs);
        }
        return null;
    }

    // ------------------------------------------------------------ sysfs 探测

    public static void probeSysDir() {
        if (mode != Mode.ROOT) return;
        String out = rootExec(
                "for d in /sys/class/power_supply/battery /sys/class/power_supply/bms " +
                        "/sys/class/power_supply/primary /sys/class/power_supply/Battery " +
                        "/sys/class/power_supply/maxfg; do " +
                        "if [ -r $d/voltage_now ] || [ -r $d/capacity ]; then echo \"DIR=$d\"; break; fi; done", 4000);
        if (out != null) {
            String line = out.trim();
            int i = line.indexOf("DIR=");
            if (i >= 0) {
                String d = line.substring(i + 4).trim();
                if (d.startsWith("/sys")) sysDir = d.split("\n")[0].trim();
            }
        }
    }

    /** 批量读取电池节点（一次 su 调用，避免频繁拉起 su） */
    public static SysData readSysfs() {
        SysData sd = new SysData();
        if (mode != Mode.ROOT) return sd;
        String cmd = "D=" + sysDir + "; " +
                "for k in status voltage_now current_now temp charge_counter charge_full " +
                "charge_full_design cycle_count capacity health capacity_level; do " +
                "printf '%s=%s\\n' \"$k\" \"$(cat $D/$k 2>/dev/null)\"; done";
        String out = rootExec(cmd, 5000);
        if (out == null || out.length() == 0) return sd;
        String[] lines = out.split("\n");
        for (String line : lines) {
            int e = line.indexOf('=');
            if (e <= 0) continue;
            String k = line.substring(0, e).trim();
            String v = line.substring(e + 1).trim();
            if (v.length() == 0) continue;
            try {
                if (k.equals("voltage_now")) {
                    long uV = Long.parseLong(v);
                    sd.voltMv = (int) (uV > 10000 ? uV / 1000 : uV);
                } else if (k.equals("current_now")) {
                    long c = Long.parseLong(v);
                    if (Math.abs(c) < 20000) c *= 1000;
                    sd.curUa = (int) c;
                } else if (k.equals("temp")) {
                    long t = Long.parseLong(v);
                    // 多数机型 sysfs temp 以 0.1℃ 为单位（如 280 表示 28.0℃），少数直接给整度
                    sd.tempTenth = (int) (t >= 100 ? t : t * 10);
                } else if (k.equals("charge_counter")) {
                    sd.ccUah = Long.parseLong(v);
                } else if (k.equals("charge_full")) {
                    sd.fullUah = Long.parseLong(v);
                } else if (k.equals("charge_full_design")) {
                    sd.designUah = Long.parseLong(v);
                } else if (k.equals("cycle_count")) {
                    sd.cycles = Integer.parseInt(v.trim());
                } else if (k.equals("capacity")) {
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
        return sd;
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

    public static List<String> splitLines(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String line : s.split("\n")) {
            if (line.trim().length() > 0) out.add(line);
        }
        return out;
    }
}
