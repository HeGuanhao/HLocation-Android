# HLocation Android

[下载 1.0.1 安卓 APK](https://github.com/HeGuanhao/HLocation-Android/releases/download/v1.0.1-beta.1/HLocation-Android-1.0.1.apk) · [测试版说明与 SHA-256](https://github.com/HeGuanhao/HLocation-Android/releases/tag/v1.0.1-beta.1)

在 Android 8.0 及以上手机上设置系统模拟位置。安装 APK 后可独立使用，无需电脑、USB 调试或 Root。请只在自己有权测试的设备和应用中使用。

这个项目与 [Windows 版 HLocation](https://github.com/HeGuanhao/HLocation) 分开维护。它只操作所在安卓设备的位置，不能控制 iPhone。

## 第一次使用

1. 在手机上安装 `HLocation-Android-1.0.1.apk`。可将下载包的 SHA-256 与随附的校验文件比对。首次从文件管理器安装 APK 时，系统可能要求允许该来源安装应用。
2. 打开系统设置，在“关于手机”中连续点按版本号 7 次，按提示开启[开发者选项](https://developer.android.com/studio/debug/dev-options#debugging)。厂商菜单名称可能不同。
3. 在开发者选项中找到“选择模拟位置信息应用”，选中 **HLocation**，并打开系统定位。应用右上角的问号可查看设置状态并跳转到相关页面。
4. 点地图或拖动图钉预览，确认后点 **开始模拟**。首次使用时允许“使用应用时”访问大致位置，供[位置前台服务](https://developer.android.com/develop/background-work/services/fgs/service-types#location)使用。Android 13 起可另行选择是否允许通知。
5. 按 Home 键即可切到其他应用核对位置。用完在 HLocation 内点 **停止模拟**，或展开通知点 **停止模拟**。关闭了通知时请回到应用内停止。核实地图上的真实位置后再卸载或换用其他模拟应用。

## 选点与更新

- 点搜索框可直接选择武汉核心商圈。支持“武汉大悦城”“光谷创新天地”“KIC PARK”等名称与别名，以及部分商场、餐馆、咖啡店和地铁站。搜索在本地进行。地点数据来自 [OpenStreetMap 贡献者](https://www.openstreetmap.org/copyright)，和在线底图覆盖不同，无法保证收录所有门店。
- 国内详细底图请求到第 19 级。点紫色商圈标签只会预览，切换到“全球地图”可对照建筑与街道轮廓。

- 地图初始显示武汉。可以搜索 40 个预设城市，或按 **经度、纬度** 顺序输入两个十进制度数。经度范围为 ±180，纬度为 ±90。城市名和坐标在本机解析。
- 中国大陆的高德坐标请选择 **GCJ-02**，应用会近似转换为系统使用的 **WGS-84**。GPS 原始坐标直接选 WGS-84。境外建议使用全球地图和 WGS-84。不能直接输入百度 BD-09 坐标。
- 在地图中可切换坐标显示、复制当前值，或向四个方向微调 5、10、25、50 米。虚线圈表示 50 米参考距离。微调和换图只会改变预览。运行中点 **应用新位置** 才会向系统发送新的坐标。
- 不用地图时，可在支持快捷方式的桌面上长按应用图标选 **坐标模式**。也可从应用内的问号进入。此模式仅接收 WGS-84，例如 `114.300062, 30.595218`。从桌面快捷方式直接进入时不会加载地图。若系统 WebView 不可用，应用会尝试切换到这个界面。
- 地图组件加载较慢时，可在启动页点 **直接使用坐标模式**。坐标模式和地图模式共享同一段模拟会话。切换界面时，尚未应用的预览点不会保留。

## 停止与恢复

应用通过 Android [LocationManager](https://developer.android.com/reference/android/location/LocationManager) 的测试位置接口工作。系统会标记模拟位置，部分应用可能拒绝、缓存位置或使用自己的定位来源。厂商的后台管理也可能中断服务。

正常停止会撤销应用创建的测试位置提供程序。如果被强制结束，请重开应用，它会尝试清理上次的模拟，并且不会自动开始新的模拟。如果显示“待恢复”，请重新选择 HLocation 作为模拟位置应用后重试。必要时重启手机，再到地图中核实实际位置。

## 权限与隐私

- 仅申请大致位置、位置前台服务、通知以及联网所需的权限，并声明系统模拟位置权限。系统仍要求用户在开发者选项中手动指定应用。应用不请求精确位置或始终访问位置的权限，不读取设备的真实坐标。
- 应用不保存选点历史。它会记住授权提示状态和待清理的位置提供程序标记。复制坐标会将内容写入系统剪贴板。
- 地图模式会向高德或 OpenStreetMap 请求当前浏览区域的图片，地图服务会收到对应瓦片编号和网络地址。系统 WebView 可能缓存地图图片。底图不可用时，仍可直接输入坐标。

## 构建

工程为原生 Java 应用，包名为 `io.github.heguanhao.hlocation`。最低 API 26，编译和目标 API 36。配置见 [app/build.gradle](app/build.gradle)。

Windows 下可直接使用 PowerShell 7、JDK 17 或更高版本、Android SDK Platform 36 和 Build Tools 36.0.0 构建，无需全局 Gradle。设置 `JAVA_HOME` 和 `ANDROID_HOME` 后，在项目根目录运行以下命令。

```powershell
.\build.ps1
Get-FileHash .\output\HLocation-Android-1.0.1.apk -Algorithm SHA256
```

也可用 `-Jdk`、`-Sdk` 和 `-BuildTools` 指定实际目录。脚本从 Gradle 配置读取版本、包名和 API 级别，使用 aapt2、javac、D8、zipalign 和 apksigner 生成并验证测试安装包。Android Studio 工程使用 AGP 8.13.2，源码未捆绑 Gradle 发行包。

脚本首次构建会生成本地测试密钥 `.local/android-debug.keystore`。请私下保留它以便覆盖安装。密钥不随源码分发，换电脑重新生成的签名无法直接覆盖旧包。使用其他签名时，请先停止模拟、确认真实位置，再卸载旧包。正式分发前请改用由发布者妥善保管的正式签名。

## 测试

核心测试还需要 Node.js 20 或更高版本。界面测试使用本机 Chromium 内核浏览器和 playwright-core，默认拦截在线地图请求。

```powershell
.\tests\core.ps1
npm install --no-save --no-package-lock playwright-core@1.66.1
$env:BROWSER_PATH = 'C:\Program Files\Google\Chrome\Application\chrome.exe'
node --test .\tests\web.test.js
```

如需额外测试在线高德底图加载和保存界面截图，可在运行界面测试前设置 `$env:HLOCATION_ONLINE = '1'`。测试截图保存在 `build/screenshots`。核心和浏览器测试均不会修改手机的系统位置。

## 1.0.0 验证范围

| 测试环境 | 检查结果 |
| --- | --- |
| Android 9，AOSP 模拟器 | 系统设置中选择 HLocation、地图选点、应用新位置、后台更新、地图和坐标模式切换、应用内及通知栏停止、强制结束后重开清理 |
| Android 14，AOSP 模拟器 | 仅大致位置授权、通知授权、原生坐标模式、后台更新、应用内及通知栏停止、撤销后恢复模拟授权并清理 |
| 浏览器 | 地图瓦片加载、切换底图、选点、经纬度与城市输入、微调、横竖屏和小屏布局 |

Android 9 还通过设置界面手动取消并重新选择 HLocation，确认系统授权后可以正常启动和停止。Android 14 通过模拟器测试设置授予模拟位置应用资格。该镜像中的 WebView 113 渲染进程退出，已验证自动切换坐标模式。这台模拟器未通过地图显示验证。尚未验证各品牌实体手机的地图、开发者选项入口和后台管理行为。

## 许可

项目按 [GPL-3.0-or-later](LICENSE) 提供。地图依赖、原项目出处和第三方许可见 [NOTICE.txt](NOTICE.txt)。
