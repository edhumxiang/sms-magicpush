# sms-magicpush — 短信转发 安卓应用

安卓应用「短信转发」（包名 `com.edx.smsforwarder`）：监听系统短信 → 推送到用户自部署的 MagicPush。minSdk 29（Android 10+）/ targetSdk 34，Kotlin + 传统 View + Material3，无 Compose。**PLAN.md 是需求/里程碑/已确认决定的权威文档，动手前先读。**

## 构建（Windows + git-bash，路径用环境变量/项目内 gradlew）

- 依赖：Android SDK（platforms 26–37、build-tools 30/34/36，licenses 已接受）、Gradle 8.11.1、JDK 21（scoop）。环境无 sdkmanager/cmdline-tools，勿装。SDK 路径由 `ANDROID_HOME`/`local.properties` 提供，不写死。
- 构建（项目根目录，优先用项目自带 wrapper）：
  ```
  ./gradlew assembleDebug assembleRelease --no-daemon --console=plain > logs/build.log 2>&1
  ```
  wrapper 不可用时用全局 Gradle（`gradle` 在 PATH 上），命令同上。
- 产物：`app/build/outputs/apk/{debug,release}/app-release.apk`；release 复用 debug 签名（侧载覆盖安装用 release）。
- 必须 `--no-daemon` + 日志重定向：daemon 模式卡住时零输出无法定位；日志实时落盘可 tail。

## 代码结构（app/src/main/java/com/edx/smsforwarder/）

- `SmsReceiver` — SMS_RECEIVED 广播：解析 PDU → Filter 过滤 → SmsQueue 落盘 → 拉起前台服务（goAsync + Dispatchers.IO）
- `KeepAliveService` — 常驻前台服务（specialUse 类型）：collect DataStore 配置进 ConfigCache；drainLoop 消费队列，重试退避 30s 起、15min 封顶
- `PushClient` — POST `{base}/api/push/{token}`，body `{title,content,type:"text"}`
- `Prefs`(DataStore，服务地址/Token 加密存储) / `ConfigCache`(接收器同步读缓存) / `SmsQueue`(JSON 文件队列，AES-GCM 加密落盘) / `SmsLog`(最近 200 条，加密) / `SecureStore`(Keystore AES-GCM 读写)
- 设置页：服务地址、Token、消息模板（{sender}/{body}/{time}/{slot}）、过滤规则、测试推送按钮

## 约定（用户明确要求）

- 服务地址/Token 一律应用内可配置，绝不硬编码；默认占位 `http://127.0.0.1:818`。
- 推送结果文案极简：成功只显示「推送成功」，失败只显示「推送失败」，**不显示渠道计数/错误详情**。
- 国产 ROM 保活三件套（前台服务 + 电池优化豁免引导 + 厂商自启动指引）已实现，勿删。
- 队列/日志磁盘文件与服务地址/Token（DataStore 中的敏感字段）均 AES-256-GCM 加密（密钥在 Android Keystore），云备份与设备迁移已禁用（allowBackup=false + dataExtractionRules 全排除）——勿改回明文、勿打开备份。
- 构建日志（build*.log、rebuild*.log、wrapper*.log）是产物，**统一输出到 `logs/`**（已 gitignore），勿散落在项目根目录。

## 坑

- `settings.gradle.kts` 的 pluginManagement **必须含阿里云 google 镜像**（`maven.aliyun.com/repository/google`），否则 AGP 落到 dl.google.com 慢速源卡死构建。
- wrapper 生成必须带 `--gradle-distribution-url https://mirrors.cloud.tencent.com/gradle/gradle-8.11.1-bin.zip`，否则去校验 services.gradle.org（被墙）直接失败。
- 包名曾改过：applicationId 变了就是新应用，旧包装的手机不会覆盖，需手动卸载。
- 本机通用 Windows/git-bash 坑（curl `--ssl-no-revoke`、zip 用 powershell Expand-Archive、原生工具用 C:/ 路径）见 `android-app-dev` 技能。
