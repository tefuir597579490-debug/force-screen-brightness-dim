package com.yg.superdim;

import java.util.ArrayList;
import java.util.List;

/** 背光节点（/sys/class/backlight/* 或 /sys/class/leds/*backlight*）发现与读写。 */
public final class Backlight {

    public String dir = "";
    public String name = "";
    public int brightness = -1;
    public int max = 255;
    public int min = 1;
    public boolean hasMin = false;

    /** 备份值：本机原始状态，用于一键还原。 */
    public int origBrightness = -1;
    public int origMin = -1;

    /** 扫描所有背光节点（需要 root 才能读 sysfs）。 */
    public static List<Backlight> scan() {
        List<Backlight> out = new ArrayList<>();
        String cmd = "for d in /sys/class/backlight/* /sys/class/leds/*backlight*; do "
                + "[ -f \"$d/brightness\" ] || continue; "
                + "echo \"DIR=$d\"; "
                + "echo \"B=$(cat \"$d/brightness\" 2>/dev/null)\"; "
                + "echo \"M=$(cat \"$d/max_brightness\" 2>/dev/null)\"; "
                + "echo \"N=$(cat \"$d/min_brightness\" 2>/dev/null)\"; "
                + "done";
        RootShell.Result r = RootShell.exec(cmd);
        Backlight cur = null;
        String[] lines = r.out == null ? new String[0] : r.out.split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("DIR=")) {
                if (cur != null) out.add(cur);
                cur = new Backlight();
                cur.dir = line.substring(4).trim();
                int idx = cur.dir.lastIndexOf('/');
                cur.name = idx >= 0 ? cur.dir.substring(idx + 1) : cur.dir;
            } else if (cur != null) {
                if (line.startsWith("B=")) {
                    cur.brightness = parseInt(line.substring(2), -1);
                } else if (line.startsWith("M=")) {
                    cur.max = parseInt(line.substring(2), 255);
                } else if (line.startsWith("N=")) {
                    int v = parseInt(line.substring(2), -1);
                    if (v >= 0) { cur.min = v; cur.hasMin = true; }
                }
            }
        }
        if (cur != null) out.add(cur);
        return out;
    }

    public static Backlight pick(List<Backlight> list) {
        if (list == null || list.isEmpty()) return null;
        Backlight fallback = null;
        for (Backlight b : list) {
            if (b.brightness < 0) continue;
            if (fallback == null) fallback = b;
            String n = b.name.toLowerCase();
            if (n.contains("panel") || n.contains("backlight")) return b;
        }
        return fallback;
    }

    private static int parseInt(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
    }

    public boolean writeBrightness(int v) {
        return RootShell.exec("echo " + v + " > " + dir + "/brightness").ok();
    }

    public boolean writeMin(int v) {
        if (!hasMin) return false;
        return RootShell.exec("echo " + v + " > " + dir + "/min_brightness").ok();
    }

    /** 重新从 sysfs 读取当前值。 */
    public void reload() {
        RootShell.Result r = RootShell.exec(
                "echo $(cat " + dir + "/brightness 2>/dev/null); "
              + "echo $(cat " + dir + "/max_brightness 2>/dev/null); "
              + "echo $(cat " + dir + "/min_brightness 2>/dev/null)");
        String[] p = r.out == null ? new String[0] : r.out.trim().split("\\s+");
        if (p.length > 0) brightness = parseInt(p[0], brightness);
        if (p.length > 1) max = parseInt(p[1], max);
        if (p.length > 2) {
            int v = parseInt(p[2], -1);
            if (v >= 0) { min = v; hasMin = true; }
        }
    }

    @Override
    public String toString() {
        return name + " bright=" + brightness + " min=" + (hasMin ? min : "-") + " max=" + max;
    }
}
