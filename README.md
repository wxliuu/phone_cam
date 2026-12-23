# 镜窗 · USB 相机 1.0.0

这款原生安卓应用在手机本地预览 USB UVC 相机。适用于支持 USB Host（OTG）的 Android 6.0 及以上设备。使用标准 USB 主机权限和 UVCAndroid 1.0.13，无需 root，不使用网络、录音和存储权限。仅在前台显示，不会保存或上传画面。

## 连接

1. 将 PhoneCam-1.0.0.apk 复制到手机，通过文件管理器安装。只在系统要求时允许该文件管理器安装应用，安装后可关闭该权限。
2. 打开应用。如果手机设置里有 OTG 开关，请开启。用支持数据传输的 USB-C OTG 转接头连接相机。标准 USB-A 插头的相机需要 Type-C 公头转 USB-A 母口。
3. 根据系统弹窗允许相机权限和 USB 设备访问。部分手机会先询问是否用「镜窗」打开 USB 设备。
4. 收到连续画面后，底栏显示传输格式、所选分辨率及 TextureView 实际更新频率。点画面进入或退出全屏。旋转每次顺时针 90°，镜像沿屏幕水平方向翻转。

## 设备与排查

Windows 上读取的 USB HD Camera（1E45:8022）有 UVC 控制和视频接口，USB 2.0 配置声明最大 500 mA。下表是 USB 描述符中的模式，实际帧率受手机解码、USB 带宽和供电影响。

| 格式 | 1280 × 720 | 640 × 480 |
| --- | --- | --- |
| MJPEG | 30 fps | 30 fps |
| YUY2 | 10 或 5 fps | 30 fps |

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

如默认仓库访问较慢，可加 -PuseAliyun=true。调试包在 app/build/outputs/apk/debug/app-debug.apk。发布构建运行 .\gradlew.bat :app:assembleRelease 后另行签名。发布签名密钥不在源码包中，更新已安装版本需使用相同签名。首次交付在构建机当前用户的 .android/PhoneCam 目录保存 viewer.p12 和 Windows 用户加密的 pass.dpapi，请妥善保管。

单元测试覆盖画质排序、帧率、超时和模拟界面状态。LayoutTest 会输出 app/build/reports/waiting.png。未在目标安卓手机实测 USB 视频流。真机验收时请检查画面是否随相机移动而变化、横竖屏比例、拔插重连、切到后台后返回和权限拒绝后的恢复。

第三方许可随项目放在 app/src/main/assets/notices 目录。
