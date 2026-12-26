# Lapline

Keep 式「目标跑」Android App：设定距离或时长目标，跑步中实时显示时长、距离、配速、步频与轨迹，按计划语音播报，结束后把记录保存在本机。

纯本地、无服务器、无后端；跑步数据与 AI Key 只保存在手机里。

## 功能

- **目标跑**：距离 / 时长两种目标，预设 1 / 3 / 5 / 10 公里，步进调整；GPS 状态胶囊实时显示强 / 弱 / 搜索中 / 未授权。
- **训练计划**：用一句话描述跑步需求，由 AI 生成分段与目标配速（OpenAI 兼容 / Anthropic 两种协议），也可手动新建；计划列表可编辑、长按删除、一键用计划开跑。
- **跑步中**：距离、总时长、实时配速、本段目标配速、步频、目标进度与剩余、当前分段；腾讯地图实时轨迹（无 Key 自动回退离线网格地图）；暂停 / 继续 / 结束（结束有二次确认）。
- **语音播报**：系统 TTS；开跑、每公里 / 每半公里 / 任意间隔（如每 1/3 公里）、目标 50%、倒数提醒（500 / 400 / 300 / 200 / 100 米可配置）、目标完成、暂停 / 继续、GPS 丢失与恢复、结束汇总；计划模式下另有进入新分段播报、掉速提醒（比目标慢 > 20 秒/公里持续 10 秒）与回到目标鼓励；播报时压低音乐。
- **后台记录**：前台服务持有跑步引擎，锁屏或切到其他应用仍继续记录，通知栏显示距离 / 时长 / 配速并可暂停、继续、结束。
- **记录与详情**：历史列表（本月公里数、卡片缩略轨迹、长按删除）、详情页（轨迹地图、起点终点标记、全屏地图、统计项、每公里分段）。
- **设置**：腾讯地图 Key、AI 计划助手、语音播报开关与间隔、倒数播报、跑步常亮、界面过渡动画、权限状态、清除记录。

## 截图

| 目标设置 | 跑步记录 | 记录详情 |
| --- | --- | --- |
| ![目标设置](docs/截图/01-目标设置.jpg) | ![跑步记录](docs/截图/07-跑步记录.jpg) | ![记录详情](docs/截图/08-记录详情.jpg) |

| 训练计划 | 计划预览 | 计划编辑 |
| --- | --- | --- |
| ![训练计划](docs/截图/02-训练计划.jpg) | ![计划预览](docs/截图/03-计划预览.jpg) | ![计划编辑](docs/截图/04-计划编辑.jpg) |

| 跑步中（结束确认） | AI 设置 | 设置 |
| --- | --- | --- |
| ![跑步中](docs/截图/06-跑步中.jpg) | ![AI 设置](docs/截图/05-AI设置.jpg) | ![设置](docs/截图/09-设置.jpg) |

## 技术栈

- Android 原生 Java（Java 17 编译级别），minSdk 26 / compileSdk 37 / targetSdk 37，单 Module `:app`
- 传统 View 体系：XML + ViewBinding，ViewModel / LiveData
- 单 Activity 多 Fragment + 前台 Service 持有跑步引擎（`RunSession` 纯 Java 逻辑，可单测）
- Room（`annotationProcessor`）：`run_record`、`run_split`、`plan`（v1 → v2 迁移）
- 定位：系统 `LocationManager`（GPS，约 1 秒一次），GCJ-02 坐标转换
- 地图：腾讯地图 SDK 5.10.1（`TencentMapView`）+ 离线回退 `GridMapView`
- 语音：系统 `TextToSpeech` + 音频焦点 DUCK
- AI：`HttpURLConnection` + `org.json`，OpenAI 兼容 chat/completions 与 Anthropic messages 两种协议
- 单测：JUnit 4（纯 JVM）

## 项目结构

```
app/src/main/java/com/lapline/run/
├─ ai/          AI 客户端、设置、提示词、错误分级
├─ plan/        训练计划模型、JSON 容错解析、校验、仓库、格式化
├─ data/        Room 实体与 DAO、记录仓库、Polyline 编解码
├─ engine/      跑步引擎（状态机、距离过滤、配速、分段、播报决策、配速判定）
├─ service/     RunService 前台服务与控制器
├─ speech/      TTS 队列与音频焦点
├─ map/         MapView 接口、腾讯地图适配、GridMapView、坐标转换
├─ ui/          setup / running / history / detail / plan / settings 各页面
└─ util/        偏好设置、界面过渡动画
app/src/test/java/com/lapline/run/   纯 JVM 单元测试
docs/实现/                            编号实现文档（00 大纲 ~ 11 训练计划与AI界面设计）
docs/截图/                            README 使用的真机截图
```

## 构建与运行

本机环境见 `AGENTS.md`：Android Studio JDK、Android SDK、`gradlew`。`local.properties`（不入库）放 `sdk.dir` 与 `TENCENT_MAP_KEY`，模板为 `local.properties.example`。

```bash
export JAVA_HOME="D:/dev/AndroidStudio/jbr"
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- 无 `TENCENT_MAP_KEY` 时自动使用离线网格地图，其余功能不受影响。
- 腾讯地图 Key 也可在应用「设置 → 腾讯地图 Key」中填写，保存后下次开跑生效。
- AI 计划助手在应用「设置 → AI 计划助手」中配置 Base URL、API Key 与模型，支持「一键拉取模型」与「测试连接」。

## 测试与 CI

- 单元测试 49 个（JUnit 4）：`RunSessionTest`、`GeoUtilTest`、`PolylineCodecTest`、`CoordTransformTest`、`PlanEngineTest`、`PlanValidatorTest`、`PlanFormattersTest`。
- GitHub Actions（`.github/workflows/ci.yml`）：PR 与 push 到 `master` 时运行单测与 debug 构建，上传测试报告与 APK 产物。
- 变更流程：分支 → PR（按模板填写目标 / 改动 / 验证 / 风险）→ CI 通过 → reviewer 评审冻结的 diff → 合并。

## 文档

实现文档全部在 `docs/实现/`，中文编号命名：

| 文件 | 内容 |
| --- | --- |
| `00-实现大纲.md` | 范围、技术栈、模块划分、数据模型、播报规则、里程碑 |
| `01-工程基座.md` | Gradle 配置、包名、依赖、构建命令 |
| `02-界面设计.md` | 视觉方向、配色、字体、组件与布局 |
| `03-数据与模型.md` | Room 实体、DAO、Polyline 编解码 |
| `04-跑步引擎.md` | 状态机、定位过滤、距离、配速、分段、目标进度、步频 |
| `05-前台服务与通知.md` | RunService 生命周期、通知与权限 |
| `06-播报与声音.md` | TTS、音频焦点、播报触发与去重 |
| `07-地图与轨迹.md` | MapView 抽象、腾讯地图适配与坐标转换 |
| `08-界面实现.md` | 四个主界面落地与导航 |
| `09-记录与历史.md` | 结束保存、历史、详情、删除 |
| `10-验收与交付.md` | 真机验收场景、评审记录、已知限制 |
| `11-训练计划与AI界面设计.md` | 训练计划与 AI 设置页界面规范、配速判定阈值与文案 |

## 已知限制

- 配速判定只提示「偏慢」，不提示「偏快」。
- 进程被杀时进行中的跑步会话不恢复（已结束的记录不受影响）。
- 不支持暗色模式。
- 无心率监测；AI 计划生成需要用户自备 API Key 与网络。
- 锁屏或通知栏直接点「结束」无二次确认（跑步页内结束有确认弹窗）。
