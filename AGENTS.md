# Lapline 项目协作规则

本项目只服务跑步 App（Keep 式目标跑，纯本地无后端；Android 原生 Java + 传统 View 体系）。

## 角色分工

- **主 Agent**：需求澄清、架构与实现大纲、编码实现、验收汇总。本项目的源码由主 Agent 直接编写（Java + 传统 View 体系：XML + ViewBinding + ViewModel/LiveData + Room，前台服务持有跑步引擎）。
- **ui-designer**（子 Agent）：UI/UX 设计探索与设计规范，使用 `oil-ui` skill。只写 `docs/实现/` 下的编号文档，不改 `app/` 源码。
- **reviewer**（子 Agent）：只读代码评审，按严重级别输出问题清单。不改文件。
- **qa-runner**（子 Agent）：通过 adb 在真机上安装、执行场景、收集 logcat/截图并给出结论。不改源码。

不设独立的 `programmer` 子 Agent；编码由主 Agent 承担。

## 调用条件（达到条件时自动委派）

以下规则是判断依据，命中即委派；用户明确点名时优先服从用户。

- 需要新增/改版界面、确定视觉方向、配色字体规范、视觉走查 → 调用 `ui-designer`。
- 一个功能里程碑完成、PR 已创建且 CI 通过、准备合并或真机验收前、用户要求评审 → 调用 `reviewer`。
- 需要真机验证构建产物、排查设备端闪退/定位/权限问题、用户要求手机测试 → 调用 `qa-runner`。
- 大范围陌生代码定位、只读调研 → 内置 `explore`；需要先做方案设计 → 内置 `plan`。简单查找与单文件阅读主 Agent 自行完成。

## 委派约定

- 子 Agent 看不到主对话。派发时必须提供：任务描述、涉及文件/目录路径、验收标准、以及会影响判断的项目约束（交易性决策以项目 `AGENTS.md` 和 `docs/` 为准，主 Agent 负责确保这些文档已更新）。
- 子 Agent 返回后，主 Agent 检查其结论与证据，再决定是否采纳或返工。
- 子 Agent 不可写源码，避免绕过主 Agent 的架构决策。

### 调用 reviewer 的规则

- **先提交，再评审**：调用前改动必须已提交到分支并保持静止；派发时提供 `base...head`（如 `master...feat/xxx` 或 commit 区间）、head commit hash、`git diff --stat`、改动目标与验收标准、相关文档章节。
- **评审期间不改被审分支的源码**：要改等这一轮评审结束；否则 reviewer 会因评审对象变化而中止（对应 2026-12-26 的 96 分钟评审事故）。
- **逐条回应**：收到清单后每条都要处理——采纳并修改，或写明理由关闭；同类问题一次改完；同一 PR 超过 3 轮未通过就停下来重新考虑方案。
- **复审只给新改动**：后续轮次把新增的改动行交给 reviewer，不要求它重看已审内容。
- **在 PR 流程中的位置**：开 PR → CI 通过 → reviewer 审 PR diff → 用户看结论与证据 → 合并。

## 文档目录规则

- 所有项目文档放在 `docs/` 下，按主题分子目录，目录与文件名用中文，不用英文。
- 文件按两位序号命名：`00-实现大纲.md` 是总纲；其余按阶段/模块顺序编号：`01-工程基座.md`、`02-界面设计.md`、`03-数据与模型.md`…（以大纲第 10 节索引为准）。
- 当前已存在：`docs/实现/00-实现大纲.md`、`docs/实现/01-工程基座.md`。后续大纲拆出的里程碑文档、设计规范都按同一规则放在该目录并顺序编号。
- 文档是子 Agent 判断项目约束的依据，新增或修改后须保持与现状一致。

## 项目上下文

- 包名：`com.lapline.run`；minSdk 26 / compileSdk 37 / targetSdk 37；单 Module `:app`。
- 语言与栈：Java 17 编译级别；XML + ViewBinding；ViewModel/LiveData；Room（`annotationProcessor`）；前台 Service；系统 `LocationManager` + TTS。
- 目录：源码 `app/src/main/java/com/lapline/run/`，资源 `app/src/main/res/`，纯 JVM 测试 `app/src/test/java/com/lapline/run/`；文档 `docs/实现/`（编号中文名，见 `00-实现大纲.md`）。
- 本机环境：Android Studio `D:\dev\AndroidStudio`（内置 JBR JDK 25）；SDK `D:\dev\AndroidSdk`；adb `D:\dev\AndroidSdk\platform-tools\adb.exe`；Gradle 通过项目内 `./gradlew`，`JAVA_HOME` 需指向 `D:\dev\AndroidStudio\jbr`。
- 敏感配置：`local.properties`（不入库）存放 `sdk.dir` 与 `TENCENT_MAP_KEY`；模板为 `local.properties.example`。
- 常用命令：`./gradlew :app:assembleDebug`、`./gradlew :app:testDebugUnitTest`、`adb install -r app/build/outputs/apk/debug/app-debug.apk`。
- CI：GitHub Actions `.github/workflows/ci.yml`，在 PR 与 push 到 `master` 时运行单测与 debug 构建；PR 模板 `.github/pull_request_template.md`。CI 中无 `local.properties`，`TENCENT_MAP_KEY` 为空（走 `GridMapView` 回退）。
- 腾讯地图调试签名 SHA1：`12:0C:04:5D:64:D1:38:5A:27:61:10:F1:BF:C9:FC:39:4F:BF:EF:06`（`~/.android/debug.keystore`）。
- oil-ui skill 已装在项目内 `.kimi-code/skills/oil-ui/`（版本 0.38.0，从 GitHub zip 手动安装）；仅本项目可用。
