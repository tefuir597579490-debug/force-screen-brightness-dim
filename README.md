# 极暗 · Root 调光（com.yg.superdim）

把手机亮度压到系统亮度条下限以下，并可一键还原到本机原始亮度。

## 功能
- **滑条实时预览**：拖动「暗化强度」滑条（0%–100%），屏幕立刻跟着变暗/变亮，松手定稿。
- **三层同时压暗**
  1. 硬件：root 直写 `/sys/class/backlight/*` 的 `brightness`，可写时把 `min_brightness` 降到 1；
  2. 系统：root 写 `settings put system screen_brightness_mode 0` + `screen_brightness`；
  3. 软件：全屏黑色半透明遮罩（alpha 0–210），任何机型兜底。
- **一键还原默认亮度**：写回首次运行备份的 `brightness` / `min_brightness` / `screen_brightness` / `screen_brightness_mode`，并关闭遮罩。
- **卸载自动还原**：root 侧常驻一个独立看护进程（uid 0，不随应用卸载被杀），轮询 `pm path com.yg.superdim`；包一消失就把备份的亮度值写回 sysfs 与系统设置，然后自删。开机后由 `BootReceiver` 重新拉起看护。
- 无 root 时自动降级为「仅软件遮罩」。

## 安装与权限
1. 安装 `build/superdim.apk`。
2. 授予：root（Magisk/KernelSU 弹窗）、悬浮窗（用于遮罩）。
3. 首次运行自动备份当前亮度为「原始值」。

## 构建
```bash
./build.sh        # 产物 build/superdim.apk
```
工具链：aapt2 → javac → d8 → zipalign → apksigner（无需 Gradle）。

## 说明
- 「一键还原」还原的是**亮度相关设置到本机原始状态**，不清空数据、不恢复出厂。
- 卸载看护进程依赖 root：手机重启后若应用仍在，`BootReceiver` 会重新拉起；若手机在应用被卸载前长时间重启且未拿到 root 授权，看护可能未运行。无 root 时硬件层不会被改动，遮罩随应用卸载自动消失，等价于自动还原。
- 部分 ROM 的 framework 会把 `screen_brightness` 夹回系统最小值，此时以软件遮罩的压暗为准。
- OLED 极低亮度下可能出现低频 PWM 频闪，请适度使用。
