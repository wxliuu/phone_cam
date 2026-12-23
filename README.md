# 镜窗 · USB 相机

用 USB-C OTG 转接头把 UVC 相机接到安卓手机上，即可实时查看画面。无需电脑、网络或 Root 权限。应用只在前台预览，不录音、不保存或上传画面。

**[下载 v1.0.0 安卓安装包（APK，约 10 MB）](https://github.com/wxliuu/phone_cam/releases/download/v1.0.0/PhoneCam-1.0.0.apk)** · [发布说明与 SHA-256 校验值](https://github.com/wxliuu/phone_cam/releases/tag/v1.0.0)

需要支持 USB Host（OTG）的 Android 6.0 及以上手机、一台 UVC 相机和支持数据传输的 OTG 转接头。

## 界面预览

<p align="center">
  <img src="docs/images/preview.png" width="300" alt="镜窗未连接相机时的界面，提示接入 USB-C OTG 转接头，并提供重新检测按钮">
</p>
<p align="center">等待接入相机。连接后若没有弹出授权提示，点「重新检测」。</p>

## 主要功能

- **自动连接**　识别外接 UVC 相机，获得系统授权后开始预览。拔出相机后回到等待界面。
- **画质选择**　默认优先使用 MJPEG 1280 × 720、30 帧/秒。收不到连续画面时会尝试其他模式，也可手动选择「兼容」或「原始格式」。
- **画面调整**　点画面切换全屏，点「旋转」顺时针转动 90°，点「镜像」水平翻转。横竖屏切换时保持原始比例。
- **实时信息**　底栏显示传输格式、所选分辨率和画面实际刷新帧率。预览期间屏幕保持常亮。

## 安装与连接

1. 在手机上下载并打开 [PhoneCam-1.0.0.apk](https://github.com/wxliuu/phone_cam/releases/download/v1.0.0/PhoneCam-1.0.0.apk)。如果系统提示，请允许当前浏览器或文件管理器安装应用，安装后可关闭该权限。
2. 打开应用。如果手机设置里有 OTG 开关，请开启。用支持数据传输的 USB-C OTG 转接头连接相机。标准 USB-A 插头的相机需要 Type-C 公头转 USB-A 母口。
3. 根据系统弹窗允许相机权限和 USB 设备访问。部分手机会先询问是否用「镜窗」打开 USB 设备。

## 真机测试与相机规格

v1.0.0 已在安卓手机上安装并实测通过，连接外接 USB 相机后可以正常查看实时画面。

Windows 上读取的 USB HD Camera（1E45:8022）有 UVC 控制和视频接口，USB 2.0 配置声明最大 500 mA。下表是 USB 描述符中的模式，实际帧率受手机解码、USB 带宽和供电影响。

| 格式 | 1280 × 720 | 640 × 480 |
| --- | --- | --- |
| MJPEG | 30 fps | 30 fps |
| YUY2 | 10 或 5 fps | 30 fps |

## 常见问题

- 一直等待接入时，检查 OTG、数据转接头及相机供电。可用 U 盘先验证手机能否识别 USB 外设。
- 授权失败时，从右上角的帮助入口打开应用设置，允许相机权限，重新插拔 USB。部分系统还需打开全局相机访问开关。
- 无画面时，关闭其他相机应用。点「画质」选「兼容」或「原始格式」。默认优先 720p MJPEG，启动后 4.5 秒未收到连续帧，或预览停顿 3.5 秒，会依次尝试其他模式，耗尽后可手动重试。只选择设备报告的模式。
- 反复断连时，尝试带独立电源的 OTG 集线器。手机厂商的 USB 访问限制也可能影响兼容性。
- 已同时接入多台相机时，优先选择 1E45:8022，其他情况选择首台 UVC 设备。一次预览一路。

## 构建和测试

用 Android Studio 打开本目录，或在 Windows PowerShell 使用 JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和 platform-tools。配置 JAVA_HOME 和 ANDROID_HOME，首次构建需联网。项目附 Gradle 8.10.2 Wrapper。

~~~powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
~~~

如默认仓库访问较慢，可加 `-PuseAliyun=true`。调试包在 `app/build/outputs/apk/debug/app-debug.apk`。发布构建运行 `.\gradlew.bat :app:assembleRelease` 后另行签名。发布签名密钥不在源码包中，更新已安装版本需使用相同签名。

单元测试覆盖画质排序、帧率、超时和模拟界面状态。`LayoutTest` 会输出等待界面截图 `app/build/reports/waiting.png`。界面显示的帧率按 `TextureView` 更新次数计算。

本项目使用 UVCAndroid 1.0.13。第三方许可见 [notices](app/src/main/assets/notices)。
