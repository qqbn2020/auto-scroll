# 自动刷视频（Auto Scroll）

一个自用的 Android 小工具：按自定义的「应用 + 时长」计划依次打开短视频 App，用无障碍手势以**随机间隔、拟人轨迹**自动上滑；也可以不建计划，用**悬浮球**手动控制当前 App 的自动滑动。

> 仅用于个人学习 Android 无障碍服务 / 前台服务开发，使用前请阅读文末「合规与风险提示」。

## 下载安装

**最新版直接下载**：[auto-scroll-v1.0.0.apk](https://github.com/qqbn2020/auto-scroll/releases/download/v1.0.0/auto-scroll-v1.0.0.apk)（约 1.7 MB，R8 混淆后的 release 包）

- 全部版本（含更新说明）：[Releases 页面](https://github.com/qqbn2020/auto-scroll/releases)
- 安装包由 GitHub Actions 在推送 tag 时自动构建并上传，见 [.github/workflows/release.yml](.github/workflows/release.yml)
- 下载后在手机上允许「安装未知来源应用」即可安装
- 安装包使用调试签名（证书固定放在 `keystore/debug.keystore`），本地与 CI 构建签名一致，后续版本可直接覆盖升级；正式对外分发请替换成自己的证书
- 也可以自行编译：见下方「环境与构建」

## 功能

- **随机间隔**：区间可调（2~120 秒），每次在区间内随机取值，并叠加随机抖动，避免固定节律
- **计划模式**：多条「应用 + 时长」按顺序执行，到时自动切到下一个 App（60 分钟 = 1 小时）
- **暂停 / 继续**：运行中点按顶部胶囊即可暂停，任务计时同步冻结；切到非计划应用时自动暂停，回到计划应用继续
- **胶囊可拖动**：拖到顺手的位置会被记住，下次运行沿用
- **悬浮球模式**：没有计划时点「开始」会出现悬浮球——点一下开始刷、再点停止、长按关闭
- **拟人化**：随机起点/弧线轨迹/随机手势时长，并混入「犹豫小幅滑」「回看一条」「快速连划两下」「看入迷停顿」等行为
- **防误触**：滑动起点固定在屏幕中部偏左，避开右侧互动按钮和底部评论框/卡片；小幅滑动改为慢速长时，避免被判成点击
- **直播间自动退出**：滑动后若检测到直播间（底部"说点什么"+礼物/在线/观众等特征），自动按返回键回到视频流继续刷，避免卡在直播间刷不到金币
- **切换即释放**：切到下一个 App 后会请求系统清理上一个 App 的后台进程，尽量回收内存（受系统限制，部分 ROM 会忽略该请求）
- **实时前台识别**：每次滑动前实时读取前台应用包名，切换 App 后点悬浮球立即生效
- **前台服务 + 通知**：通知栏可一键停止；胶囊带 `FLAG_KEEP_SCREEN_ON` 保持屏幕常亮
- **体积**：R8 混淆 + 资源压缩，release 包约 1.7 MB（debug 约 5.8 MB）

## 界面截图

| 主界面（含计划） | 悬浮球模式 | 无计划时的手动提示 |
| --- | --- | --- |
| ![主界面](docs/screenshots/01-main.png) | ![悬浮球](docs/screenshots/02-bubble.png) | ![手动提示](docs/screenshots/03-manual-hint.png) |

运行中的状态胶囊（顶部黑色小条）会显示「第几个/共几个 · 应用名 · 剩余时间 · 下次滑动倒计时」，点按暂停后变为「已暂停」，切到别的应用后变为「已离开计划应用」。

## 环境与构建

- JDK 17、Gradle 8.7、AGP 8.5.2、compileSdk 34、minSdk 26

```bash
# 混淆 + 资源压缩的发布包（使用 debug 签名，便于直接安装测试）
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk

# 调试包
./gradlew assembleDebug
```

安装：`adb install -r app/build/outputs/apk/release/app-release.apk`

### 一键构建脚本

```powershell
# Windows（默认读取 JAVA_HOME / ANDROID_HOME，产物输出到 dist/）
powershell -ExecutionPolicy Bypass -File scripts\build-release.ps1

# 也可以显式指定路径
powershell -ExecutionPolicy Bypass -File scripts\build-release.ps1 -SdkPath "D:\Android\Sdk" -JavaHome "C:\Program Files\Java\jdk-17"
```

脚本会执行 `assembleRelease`，把 APK 复制成 `dist/auto-scroll-v<versionName>.apk`，并打印体积与 SHA256。

### 自动发布（GitHub Actions）

仓库内置了 [.github/workflows/release.yml](.github/workflows/release.yml)：推送 `v*` 形式的 tag 后会云端构建 release APK，并自动创建 GitHub Release 附上安装包。

```bash
git tag v1.0.0
git push origin v1.0.0
```

## 使用步骤

1. 打开 App，依次完成三项准备：**无障碍服务** → **悬浮窗** → **忽略电池优化**
2. （可选）「添加应用」勾选要刷的 App，统一设置时长后逐条微调；可上移/下移/删除，点按时长可修改
3. 拖动滑块设置随机间隔区间，点「开始」
4. 运行中：点按顶部胶囊暂停/继续，拖动胶囊换位置；通知栏可停止
5. 不用计划时：清空计划后点「开始」，或点「只用悬浮球（不按计划）」→ 打开要刷的 App → 点悬浮球开始

## 代码结构

| 文件 | 作用 |
| --- | --- |
| `MainActivity.kt` / `activity_main.xml` | 主界面：间隔滑块、计划列表、权限状态、启停 |
| `AppPickerActivity.kt` | 应用选择器（可搜索、多选） |
| `service/ScrollService.kt` | 计划调度：启动应用、任务计时、暂停冻结、通知、切 App |
| `service/OverlayController.kt` | 状态胶囊：点按暂停、拖动记忆、屏幕常亮 |
| `service/BubbleService.kt` / `ManualMode.kt` | 悬浮球模式：拖动、点按启停、长按关闭 |
| `service/AutoAccessibilityService.kt` | 无障碍：派发滑动手势、记录前台应用包名 |
| `util/Humanizer.kt` | 随机间隔与拟人化手势参数（贝塞尔轨迹） |
| `data/ConfigStore.kt` / `PlanConfig.kt` / `TaskItem.kt` | 配置与计划的本地持久化 |

技术要点：滑动通过 `AccessibilityService.dispatchGesture` + `GestureDescription.StrokeDescription` 派发贝塞尔路径实现，不依赖 root，也不注入其他进程。

## 权限与数据

- **无障碍服务**：仅用于派发滑动手势、读取当前前台应用的包名；不读取屏幕内容，不采集任何文本/图像
- **悬浮窗**：显示状态胶囊与悬浮球
- **忽略电池优化**：保证长时间运行不被系统清理
- **通知**（Android 13+）：前台服务常驻通知
- 所有配置仅保存在本机 `SharedPreferences`，应用未申请网络权限，也不会上传任何数据

## 合规与风险提示

- 本项目仅供**个人学习与研究** Android 无障碍服务、前台服务等系统能力使用，不提供绕过平台风控、刷量、刷播放/广告收益、制造虚假流量等能力
- 自动化操作可能违反抖音、快手、小红书等平台的用户协议，可能导致账号被限流、封禁，**相关风险与后果由使用者自行承担**
- 请勿用于商业推广、批量账号操作、代刷代挂等用途，也不要用于任何违反法律法规的场景
- 请在**自己拥有或已获授权**的设备与账号上使用；部分国产 ROM 需要额外开启「后台弹出界面 / 自启动」权限，请自行评估安全影响
- 若你不确定所在平台是否允许此类自动化，请不要使用并卸载本应用

## 免责声明

本软件按「现状」提供，不附带任何明示或暗示的担保。作者不对因使用本软件造成的任何直接或间接损失（包括但不限于账号处罚、设备异常、数据丢失）承担责任。

## 许可

仅供个人非商业使用。
