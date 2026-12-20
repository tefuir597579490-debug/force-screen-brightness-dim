package com.yg.superdim;

import java.nio.charset.StandardCharsets;

/** root 命令执行与系统设置读写工具。 */
public final class RootShell {
    private RootShell() {}

    public static class Result {
        public final int code;
        public final String out;
        public Result(int code, String out) { this.code = code; this.out = out; }
        public boolean ok() { return code == 0; }
    }

    /** 通过 su -c 执行一条 shell 命令，合并 stdout/stderr。 */
    public static Result exec(String cmd) {
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int code = p.waitFor();
            return new Result(code, out);
        } catch (Exception e) {
            return new Result(-1, String.valueOf(e.getMessage()));
        }
    }

    /** 是否真的拿到 root。 */
    public static boolean available() {
        Result r = exec("id");
        return r.out != null && r.out.contains("uid=0");
    }

    public static String settingsGet(String key) {
        Result r = exec("settings get system " + key);
        String v = r.out == null ? "" : r.out.trim();
        if ("null".equals(v)) return "";
        return v;
    }

    public static boolean settingsPut(String key, String value) {
        return exec("settings put system " + key + " " + value).ok();
    }
}
