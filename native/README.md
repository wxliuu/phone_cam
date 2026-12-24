# PhoneCam 原生诊断库

常规构建直接使用 `app/libs/uvcandroid-1.0.13-diag.aar`，无需 NDK。它保留官方 AAR 的 Java 类、资源、libusb、libjpeg-turbo 和 libyuv，替换了 libuvc.so 与 libUVCCamera.so。修改点见 uvc.patch。pc_stats.c 的 JNI 计数器由各次预览独占，Java 每秒读取一次。修改下标时需同步 pc_stats.h、NativeStats.java、StreamLog.java。

## USB 链路速率（v1.1.3 起）

每次打开 UVC 设备时，在 `uvc_open_internal` 内读取 `libusb_get_device_speed`。安卓 USB 文件描述符由 libusb 的 Linux 后端通过 `USBDEVFS_GET_SPEED` 查询，应用复用查询结果，无需额外权限。设备断开时界面标注「上次连接」，重连后使用新的链路信息。

| TXT 字段 USB_SPEED | 链路速率等级 | 诊断含义 |
| --- | --- | --- |
| 0 或未识别的值 | 未知 | 当前内核或驱动未提供可识别的结果 |
| 1 / 2 | Low-Speed / Full-Speed | 1.5 / 12 Mb/s |
| 3 | High-Speed | USB 2.0 速率档，480 Mb/s |
| 4 | SuperSpeed | USB 3.0 速率档，5 Gb/s，也称 USB 3.2 Gen 1×1 |
| 5 | SuperSpeedPlus | USB 3.x 更高速率档，当前库无法细分 10 和 20 Gb/s |

USB_SPEED 使用 libusb 的枚举编号。BCD_USB 为设备描述符 bcdUSB 字段的十进制原值，打开设备时另记十六进制形式。它只描述设备声明的规范版本。界面显示的速率等级不代表手机接口或转接头的最高能力，也不等同于视频每秒传输的字节数。未知时不根据描述符、分辨率或 MB/s 猜测速率。

## SC532HS 对照测试

1. 用本地签名 APK 覆盖安装。在同一台手机上固定相机、线缆及拍摄场景，点「画质」，选择 MJPEG、1920 × 1080、30 fps，然后点「应用」。手动锁定即刻记忆，超时后停止自动降档，但仍保留采样和接收。点「恢复自动」取消锁定。
2. 点右上角「诊断」。v1.1.2 首次连接时默认采用协商值，上限 1 MiB。查看顶部当前策略和载荷上报值与生效值，持续观察 15 秒。即便提示超时，也可以保留连接进行观察。
3. 点「用 16 KiB」重连，保留相同手动档位。再等 15 秒，重新打开「诊断」。若设备上报值不超过 16384 B，两种策略通常没有差别。策略仅影响 Bulk，ISO 路径保持不变。完成对比后请点「用协商值」恢复，应用会按相机保留最后一次选择。参见 [SC532HS 实测对照](../docs/sc532hs-bulk-mjpeg.md)。
4. 点「导出日志」，通过系统文件选择器保存 TXT。一次导出可包含多次重连和两种策略的对照数据。日志只在内存中保留最近 360 条，应用进程结束前请先导出。日志包括手机型号、系统版本、硬件平台、VID/PID 和统计，不含设备序列号、视频或音频。

## 如何解读

- 时间戳使用单调时钟，单位毫秒。每次开流前清零原生计数。每行开头的 # 表示本次预览编号。速率按相邻采样差值计算，END 可能是很短的最后一段。
- PROBE_BYTES 是最后一次成功 PROBE GET_CUR 返回的载荷大小，EFFECTIVE_BYTES 是本地应用限制后的流参数，INTERVAL 单位 100 ns。若未进入相应阶段，字段可能为零。SELECT_RC、PROBE_RC 和 START_RC 分别来自选档、预览参数协商和底层启动返回值。另看 BAD_CONTROL、SUBMIT_ERRORS，不能仅凭 0 判断启动成功。
- BYTES、MBps 统计视频端点完成回调中的数据，包含 UVC 包头。优先检查 USB 错误、超时和空读。SHORT_READ 是短读次数，可能是正常载荷结束。
- FRAMES 统计组帧提交。COMPLETE 仅提示 JPEG 的 SOI 与 EOI 边界存在（允许 EOI 后 64 字节内填充），不能代替完整解码验证。BAD_HEADER 是 UVC 头长异常，ERR_BIT 表示解析出的 ERR 位置位，载荷错位也可能触发。FID_FLIP 是帧号切换时仍有未提交的数据，TRUNCATED 是缓冲区截断。
- DECODED、FAILED 是 JPEG 实际解码结果。HEADER_FAIL、SIZE_FAIL、BODY_FAIL 区分读头、尺寸不符和解压错误。DECODE_US 是累计耗时。QUEUE_DROP 统计预览队列丢弃。POSTED、POST_FAIL 统计原生窗口提交成功与失败，display_fps 是 TextureView 更新率。YUY2 不走 JPEG 解码。
- FIRST_USB、FIRST_FRAME、FIRST_DECODE 从相机打开前开始，以微秒计；first_display_ms 以毫秒计。若组帧、解码或屏显速率依次显著下降，可据此定位下一步排查范围。计数器为跨线程逐项采样，单个周期允许少量偏差。

## 重新构建 AAR

Windows x64、JDK 17、NDK r28c、PowerShell 和 GNU patch。设置 JAVA_HOME。脚本默认使用 Git for Windows 随附的 patch.exe，可用 -PatchTool 指定其他位置。请在工程根目录执行，脚本会验证上游压缩包 SHA-256，生成物写入 app/libs。

~~~powershell
curl.exe -fL https://codeload.github.com/shiyinghan/UVCAndroid/zip/refs/tags/1.0.13 -o "$env:TEMP/uvc-src.zip"
curl.exe -fL https://repo.maven.apache.org/maven2/com/herohan/UVCAndroid/1.0.13/UVCAndroid-1.0.13.aar -o "$env:TEMP/uvc-lib.aar"
.\native\build.ps1 -Ndk "$env:ANDROID_HOME/ndk/28.2.13676358" -SourceZip "$env:TEMP/uvc-src.zip" -Aar "$env:TEMP/uvc-lib.aar"
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
~~~

发布构建需要另行签名。不要把本地密钥和密码文件加入源码包。
