# 短信转发 → MagicPush · Android 应用开发计划

> 项目目录：`D:\software\hermes\sms-magicpush`
> 应用名：短信转发（短信转发 → MagicPush）
> 需求：Android 10.0+（API 29+）监听系统短信 → 推送到 MagicPush；应用后台常驻。

## 1. 目标与边界

| 项 | 决定 |
|---|---|
| 最低系统版本 | Android 10（API 29，minSdk 29） |
| 目标版本 | targetSdk 34（Android 14；避免 35 的新 FGS 收紧，侧载无 Play 审核负担） |
| 短信来源 | `SMS_RECEIVED` 系统广播（PDU 自带内容，**不需要** READ_SMS） |
| 推送目标 | 任意 MagicPush 服务地址，**应用内配置，绝不硬编码**（服务地址 + Token 均为设置页可改项；首次安装仅以 `http://127.0.0.1:818` 作为输入框占位示例提示，用户可任意修改） |
| 推送接口 | `POST {用户配置的服务地址}/api/push/{token}`，body `{"title","content","type":"text"}`，token 在 URL 中、无需 JWT |
| 测试发送 | 设置页「测试推送」按钮：用当前配置地址 + token 发送一条测试消息，实时展示响应结果（成功渠道数/失败渠道数/错误详情） |
| 常驻手段 | 前台服务（FGS）+ 忽略电池优化 + 开机自启 + 厂商白名单引导 |
| 界面语言 | 中文 |

## 2. 技术选型

- **语言/UI**：Kotlin + 传统 View + Material Components（一个设置页 + 一个状态/日志页，不上 Compose，构建更轻更稳）
- **网络**：OkHttp 4.x（10s 超时，失败重试 + 指数退避）
- **JSON**：Gson（MagicPush 请求体简单）
- **配置存储**：Jetpack DataStore（服务地址、token、消息模板、过滤规则）
- **消息队列**：内存队列 + JSON 文件持久化（收到短信先落盘再推送，避免进程被杀丢消息；量小，不用 Room）
- **构建**：Gradle wrapper 8.x + AGP 8.x（本机 JDK 21 已满足；AGP 8.5+ 需要 JDK 17+）

## 3. 权限清单

| 权限 | 用途 | 类型 |
|---|---|---|
| `RECEIVE_SMS` | 接收短信广播 | 运行时，需动态申请 |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | 常驻前台服务 | 安装时 |
| `POST_NOTIFICATIONS`（API 33+） | 通知权限（FGS 通知本身豁免，申请用于状态通知） | 运行时 |
| `RECEIVE_BOOT_COMPLETED` | 开机自启 | 安装时 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 引导用户加入电池优化白名单 | 安装时 |
| `INTERNET` / `ACCESS_NETWORK_STATE` | 推送 / 判断网络 | 安装时 |

## 4. 关键设计点（含坑位）

1. **明文 HTTP**：Android 9+ 默认禁明文。服务地址是应用内可配置项（局域网 http 常见），故 `usesCleartextTraffic="true"` 全局放行；默认占位地址 `http://127.0.0.1:818`（用户可改）。
2. **FGS 类型用 `specialUse`**：Android 14+ 前台服务必须声明类型。`dataSync` 在 Android 15 有每日 6 小时后台配额；`specialUse`（`PROPERTY_SPECIAL_USE_FGS_SUBTYPE`）无配额，侧载应用无 Play 声明负担，最合适。
3. **SMS_RECEIVED 在 API 19+ 已非有序广播**：无法拦截其他应用，但不影响本应用接收。国产 ROM（MIUI/ColorOS 等）可能对非默认短信应用收广播有限制 → 接收不到时引导用户把本应用设为「允许后台运行/自启动」。
4. **Receiver 内不能做长任务**（10 秒 ANR 上限）：`onReceive` 只做 PDU 解析 + 落盘队列，然后 `goAsync()`/启动服务异步推送。
5. **双卡**：PDU bundle 携带 slot/subscription 信息（API 22+），解析后写入内容（如 `[卡2] 1069...`）。
6. **开机自启**：`BOOT_COMPLETED` 属后台启动豁免场景，可直接 `startForegroundService`。
7. **电池优化豁免被拒**：设置页常驻引导卡片，检测 `isIgnoringBatteryOptimizations` 状态，未豁免时提示一键跳转。
8. **厂商白名单引导页**：内置小米/华为/OPPO/vivo/三星的「自启动 + 后台运行」设置路径说明（文字引导，不做厂商 SDK 依赖）。

## 5. 模块划分

```
app/
├── SmsReceiver          短信广播接收：解析 PDU（号码/内容/时间/卡槽）→ 落盘队列
├── PushClient           MagicPush 客户端：POST /api/push/{token}，重试/退避/超时
├── SmsQueue             内存+磁盘持久化队列（JSON 文件），失败消息联网后补发
├── KeepAliveService     前台服务：常驻低优先级通知「短信转发运行中」、START_STICKY、
│                        持有队列、负责推送调度；应用被杀由系统重启
├── BootReceiver         开机/应用更新后启动 KeepAliveService
│     ├── SettingsActivity     配置页：服务地址（任意 http/https 主机+端口，保存前校验格式）、Token、
│     │                        标题/内容模板、测试推送按钮（即时显示 successCount/failedCount 与错误信息）、
│     │                        过滤规则、权限引导卡片（短信/通知/电池/自启动）
├── LogActivity          状态页：服务运行状态、最近推送记录（成功/失败）
└── Filter               可选规则：全部转发 / 关键词白名单 / 黑名单（第一版做「全部 + 可选规则」）
```

## 6. 里程碑（每步含验收标准）

> 状态：**M0–M5 已完成（2026-12-15）**，debug/release APK 已产出并通过签名验证；待真机验证（M6 测试清单）。

| 里程碑 | 内容 | 验收 |
|---|---|---|
| **M0 环境准备** | 安装 Android SDK（cmdline-tools + platform 34 + build-tools），或用户用 Android Studio；`gradlew assembleDebug` 通过 | 产出 debug APK |
| **M1 项目骨架** | Gradle 配置、权限清单、network security config、空主界面 | 能安装到手机 |
| **M2 短信监听** | SmsReceiver + PDU 解析 + 权限申请流程；短信显示在本地日志页 | 真机收短信 → 日志页出现 |
| **M3 MagicPush 推送** | 配置页 + PushClient + 测试按钮 + 持久化队列 | curl 校验 token 后，短信 30 秒内出现在推送渠道 |
| **M4 后台常驻** | FGS + 常驻通知 + 电池豁免 + 开机自启 + 厂商引导 | 杀后台/重启/锁屏后仍能收到转发 |
| **M5 打磨发布** | 失败重试与补发、状态页完善、release 签名 APK | 按真机测试清单全过 |

## 7. 验证方案

- **MagicPush 侧**：先在 Web UI「接口管理」创建推送接口并绑定渠道（Telegram/WxPusher/Server酱 等），拿到 token；用 curl 验证：
  ```bash
  curl -X POST http://127.0.0.1:818/api/push/<token> \
    -H "Content-Type: application/json" \
    -d '{"title":"测试","content":"hello","type":"text"}'
  ```
- **App 侧**：配置页「测试推送」按钮；日志页显示每条短信的推送结果（successCount/failedCount）。
- **真机测试清单**：收短信→转发；锁屏后收短信；`最近任务`划掉后收短信；重启后自动恢复；双卡各收一条；断网收短信→恢复网络补发。

## 8. 已确认决定

1. **转发范围**：全部转发，设置页提供关键词/号码过滤规则开关（默认不过滤）。
2. **构建方式**：本机装命令行 Android SDK（cmdline-tools），纯命令行构建（Gradle wrapper）。
3. **Token**：用户在 MagicPush Web UI「接口管理」创建推送接口并绑定渠道，token 填入 App 设置页（开发期我先用 curl 验证连通性，需用户提供 token）。
4. **App 名称 / 包名**：短信转发 / `com.edx.smsforwarder`。

## 9. 风险

- **国产 ROM 杀后台是最大变量**：FGS + 白名单能覆盖主流机型，个别系统（如极端省电模式）需用户手动设置；引导页写清楚。
- **非默认短信应用收广播**：部分 ROM 限制第三方应用收 SMS_RECEIVED（尤其是验证码类），遇到时按引导页设置后重试。
- **家庭网络下手机与 NAS 需同网段**（192.168.50.x）；外网场景需另配反代/VPN，不在第一版范围。
