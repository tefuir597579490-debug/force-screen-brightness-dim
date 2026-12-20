package com.yg.superdim;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 卸载看护：
 * 应用被卸载时自身进程也会消失，所以用 root 起一个独立的 sh 看护进程（uid 0，不随应用卸载被杀），
 * 轮询 {@code pm path com.yg.superdim}；一旦发现包已消失，就把首次运行备份的亮度值写回
 * sysfs 与系统设置，然后自删。
 */
public final class UninstallGuard {

    private UninstallGuard() {}

    private static final String PKG = "com.yg.superdim";
    private static final String BAK = "/data/local/tmp/superdim.bak";
    private static final String SCRIPT = "/data/local/tmp/superdim-watch.sh";
    private static final String PIDF = "/data/local/tmp/superdim-watch.pid";

    private static final String SCRIPT_BODY =
            "#!/system/bin/sh\n" +
            "BAK=" + BAK + "\n" +
            "PKG=" + PKG + "\n" +
            "PIDF=" + PIDF + "\n" +
            "if [ -f \"$PIDF\" ]; then\n" +
            "  OLD=$(cat \"$PIDF\" 2>/dev/null)\n" +
            "  if [ -n \"$OLD\" ] && [ -d \"/proc/$OLD\" ]; then exit 0; fi\n" +
            "fi\n" +
            "echo $$ > \"$PIDF\"\n" +
            "while true; do\n" +
            "  P=$(pm path $PKG 2>/dev/null)\n" +
            "  if [ -z \"$P\" ]; then break; fi\n" +
            "  sleep 2\n" +
            "done\n" +
            "DIR=$(grep '^dir=' \"$BAK\" | cut -d= -f2)\n" +
            "BR=$(grep '^brightness=' \"$BAK\" | cut -d= -f2)\n" +
            "MIN=$(grep '^min=' \"$BAK\" | cut -d= -f2)\n" +
            "SB=$(grep '^setting=' \"$BAK\" | cut -d= -f2)\n" +
            "MODE=$(grep '^mode=' \"$BAK\" | cut -d= -f2)\n" +
            "if [ -n \"$DIR\" ] && [ -n \"$BR\" ]; then echo \"$BR\" > \"$DIR/brightness\"; fi\n" +
            "if [ -n \"$DIR\" ] && [ -n \"$MIN\" ] && [ -f \"$DIR/min_brightness\" ]; then echo \"$MIN\" > \"$DIR/min_brightness\"; fi\n" +
            "if [ -n \"$SB\" ]; then settings put system screen_brightness \"$SB\"; fi\n" +
            "if [ -n \"$MODE\" ]; then settings put system screen_brightness_mode \"$MODE\"; fi\n" +
            "rm -f \"$BAK\" \"$SCRIPT\" \"$PIDF\"\n";

    /** 生成备份文件 + 看护脚本，并推送到 /data/local/tmp 启动看护进程。 */
    public static boolean ensure(Context ctx, Backlight bl, int bakBright, int bakMin, int bakMax,
                                  String setting, String mode) {
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("dir=").append(bl != null ? bl.dir : "").append('\n');
            sb.append("brightness=").append(bakBright).append('\n');
            sb.append("min=").append(bakMin).append('\n');
            sb.append("max=").append(bakMax).append('\n');
            sb.append("setting=").append(setting == null ? "" : setting).append('\n');
            sb.append("mode=").append(mode == null ? "" : mode).append('\n');

            File bak = new File(ctx.getFilesDir(), "superdim.bak");
            File sh = new File(ctx.getFilesDir(), "superdim-watch.sh");
            write(bak, sb.toString());
            write(sh, SCRIPT_BODY);

            return pushAndStart(ctx);
        } catch (Exception e) {
            return false;
        }
    }

    /** 把已生成的备份/脚本推到 /data/local/tmp 并启动看护进程（开机后可重新调用）。 */
    public static boolean pushAndStart(Context ctx) {
        try {
            File bak = new File(ctx.getFilesDir(), "superdim.bak");
            File sh = new File(ctx.getFilesDir(), "superdim-watch.sh");
            if (!bak.exists() || !sh.exists()) return false;

            String cmd = "cp \"" + bak.getAbsolutePath() + "\" \"" + BAK + "\"; "
                    + "cp \"" + sh.getAbsolutePath() + "\" \"" + SCRIPT + "\"; "
                    + "chmod 700 \"" + SCRIPT + "\"; chmod 600 \"" + BAK + "\"; "
                    + "setsid sh \"" + SCRIPT + "\" </dev/null >/dev/null 2>&1 &";
            RootShell.Result r = RootShell.exec(cmd);
            return r.ok();
        } catch (Exception e) {
            return false;
        }
    }

    private static void write(File f, String s) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(s.getBytes(StandardCharsets.UTF_8));
        }
    }
}
