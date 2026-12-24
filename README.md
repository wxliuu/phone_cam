# 镜窗 · USB 相机

用 USB-C OTG 转接头把 UVC 相机接到安卓手机上，即可实时查看画面。无需电脑、网络或 Root 权限。应用只在前台预览，不录音、不保存或上传画面。

**[下载已发布的安卓安装包（APK）并查看校验值](https://github.com/wxliuu/phone_cam/releases/latest)**

需要支持 USB Host（OTG）的 Android 6.0 及以上手机、一台 UVC 相机和支持数据传输的 OTG 转接头。

## 界面预览

<p align="center">
  <img src="docs/images/preview.png" width="300" alt="镜窗未连接相机时的界面，提示接入 USB-C OTG 转接头，并提供重新检测按钮">
</p>
<p align="center">等待接入相机。连接后若没有弹出授权提示，点「重新检测」。</p>

## v1.1.3 本地测试版

本地安装包 `releases/PhoneCam-1.1.3.apk` 可覆盖同签名的旧版本。

接入相机并授权后，点右上角「诊断」查看「USB 链路」。480 Mb/s 对应 USB 2.0 高速档，5 Gb/s 对应 USB 3.0 超高速档。「接收」一行的 MB/s 表示视频流实际接收量。系统未提供速率时显示「未知」。换线或转接头后重新接入即可重新检测。

Bulk 默认使用设备协商值，上限 1 MiB。右上角「诊断」可切换 16 KiB 兼容模式，查看 USB、组帧、MJPEG 解码和显示统计，或导出日志。切换时重新连接并按相机保存策略，恢复自动画质不会重置此设置。详见 [SC532HS 故障分析和 4K 实测数据](docs/sc532hs-bulk-mjpeg.md)及[诊断字段解释](native/README.md)。

- **设备**　接入相机并授权后自动预览。连接多台时可点「设备」切换，一次显示一路。
- **画质**　选择视频格式、分辨率和目标帧率后点「应用」。只列出相机上报的有效组合。点「恢复自动」回到推荐设置。
- **记忆设置**　手动模式立即记忆并锁定所选格式、分辨率和帧率。超时不会自动降档。旋转和镜像也会保存。按 VID、PID 和可用的序列号区分相机，缺少序列号的同型号设备共用设置。
- **画面调整**　点画面切换全屏，点「旋转」顺时针转动 90°，点「镜像」水平翻转。横竖屏切换时保持原始比例。
- **实时信息**　底栏左侧的 @ 数字表示目标帧率，右侧表示实际画面刷新帧率。预览期间屏幕保持常亮。

## 安装与连接

1. 在手机上打开 APK，按系统提示安装或更新。需要时可临时允许当前文件管理器安装应用。
2. 打开应用。如果手机设置里有 OTG 开关，请开启。用支持数据传输的 USB-C OTG 转接头连接相机。标准 USB-A 插头的相机需要 Type-C 公头转 USB-A 母口。
3. 根据系统弹窗允许相机权限和 USB 设备访问。部分手机会先询问是否用「镜窗」打开 USB 设备。

## 真机测试与相机规格

v1.0.0 已在安卓手机上安装并实测通过，连接外接 USB 相机后可以正常查看实时画面。

v1.1.1 在 SC532HS 上手动启用协商值、锁定 4K/30 后，真机诊断截图显示解码和屏幕刷新均为 30.0 fps。v1.1.2 沿用这套原生库，待手机复测。

USB HD Camera 默认选 MJPEG 720p/30，SC532HS uvc（1D6B:0104）默认选 MJPEG 1080p/30。后者仅提供 MJPEG，支持 640 × 480、1280 × 720、1920 × 1080、2560 × 1440、3264 × 2448 和 3840 × 2160，各档均声明 30 fps，仅 1920 × 1080 另有 60 fps。

Windows 上读取的 USB HD Camera（1E45:8022）有 UVC 控制和视频接口，USB 2.0 配置声明最大 500 mA。下表是 USB 描述符中的模式，实际帧率受手机解码、USB 带宽和供电影响。

| 格式 | 1280 × 720 | 640 × 480 |
| --- | --- | --- |
| MJPEG | 30 fps | 30 fps |
| YUY2 | 10 或 5 fps | 30 fps |

## 常见问题

- 一直等待接入时，检查 OTG、数据转接头及相机供电。可用 U 盘先验证手机能否识别 USB 外设。
- 授权失败时，从右上角的帮助入口打开应用设置，允许相机权限，重新插拔 USB。部分系统还需打开全局相机访问开关。
- 自动模式下，启动后 4.5 秒未收到连续帧会尝试降档。预览中断 3.5 秒会在原档重试一次，后续失败再尝试降档。手动锁定时 10 秒无画面会提示超时，仍可点「诊断」或「画质」。
- 反复断连时，尝试带独立电源的 OTG 集线器。手机厂商的 USB 访问限制也可能影响兼容性。

## 构建和测试

用 Android Studio 打开本目录，或在 Windows PowerShell 使用 JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和 platform-tools。配置 JAVA_HOME 和 ANDROID_HOME，首次构建需联网。项目附 Gradle 8.10.2 Wrapper。

~~~powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
~~~

如默认仓库访问较慢，可加 `-PuseAliyun=true`。调试包在 `app/build/outputs/apk/debug/app-debug.apk`。发布构建运行 `.\gradlew.bat :app:assembleRelease` 后另行签名。发布签名密钥不在源码包中，更新已安装版本需使用相同签名。

单元测试覆盖画质排序、帧率、超时和模拟界面状态。`LayoutTest` 会输出等待界面截图 `app/build/reports/waiting.png`。界面显示的帧率按 `TextureView` 更新次数计算。

本项目使用 UVCAndroid 1.0.13。第三方许可见 [notices](app/src/main/assets/notices)。
