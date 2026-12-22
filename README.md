<div align="center">

<img src="assets/repository-cover.svg" width="100%" alt="AIBOT 开源项目封面" />

<h1>ACX</h1>

<h3>Adaptive Cognitive eXtension</h3>

**自适应认知增强与模型能力编排平台**

*让模型能力可编排、推理过程可追溯、增强效果可验证、资源消耗可衡量。*

[![Development](https://img.shields.io/badge/Status-Development%20Preview-2563EB?style=flat-square)](https://github.com/ZhangLiang-cn/acx-platform/tree/main)
[![Java](https://img.shields.io/badge/Java-25-374151?style=flat-square&logo=openjdk)](https://github.com/ZhangLiang-cn/acx-platform/blob/main/pom.xml)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4-6DB33F?style=flat-square&logo=springboot)](https://github.com/ZhangLiang-cn/acx-platform/blob/main/pom.xml)
[![Vue](https://img.shields.io/badge/Vue-3-42B883?style=flat-square&logo=vuedotjs)](https://github.com/ZhangLiang-cn/acx-platform/blob/main/web/package.json)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-4169E1?style=flat-square&logo=postgresql)](https://github.com/ZhangLiang-cn/acx-platform/blob/main/docker-compose.yml)
[![Docker](https://img.shields.io/badge/Deployment-Docker-2496ED?style=flat-square&logo=docker)](https://github.com/ZhangLiang-cn/acx-platform/blob/main/Dockerfile)

[**下载完整源码 ZIP**](https://github.com/ZhangLiang-cn/acx-platform/archive/refs/heads/main.zip) · [**查看研发源码**](https://github.com/ZhangLiang-cn/acx-platform/tree/main) · [安装教程](#04-安装与部署) · [使用指南](#05-使用指南) · [研发路线](https://github.com/ZhangLiang-cn/acx-platform/blob/main/docs/roadmap.md) · [问题反馈](https://github.com/ZhangLiang-cn/acx-platform/issues)

<sub>Designed & developed by 张亮 · AIBOT 研发与探索</sub>

</div>

> [!IMPORTANT]
> **项目状态：持续研发中（Development Preview）**
>
> ACX 仍在逐步完善和迭代更新，当前公开版本并非最终全功能版本。部分模块、功能和性能优化仍在开发或等待验收；路线图中的规划不代表已经交付。当前阶段的研发代码已纳入 main 分支，尚非正式生产版本。模型效果、真实设备部署、费用及硬件收益仍需实测，不宣称已经实现通用智能提升。

---

| 产品形态 | 核心场景 | 获取方式 |
| :--- | :--- | :--- |
| 自托管 Web 平台 | 模型编排、RAG、记忆、任务与评测 | 研发预览 / Docker Compose |

[全部开源作品](https://github.com/ZhangLiang-cn?tab=repositories) · [品牌官网](https://www.aibotcn.com) · [技术交流](mailto:578069230zl@gmail.com)

---

### LangGraph + Python 迁移进度

Docker Compose 的认知工作区决策已迁移到 Python LangGraph，继续使用现有 Web 控制台、API 和数据库。其余 Java 模块保留原实现。见 [迁移范围、验证和回滚](docs/langgraph-migration.md)。 知识问答的严格证据模式、任务待验收状态与安全排队见[证据问答与任务验收](docs/evidence-task-acceptance.md)。

## 目录

| 产品与原理 | 部署与使用 | 工程与社区 |
| :--- | :--- | :--- |
| [01 项目简介](#01-项目简介) | [04 安装与部署](#04-安装与部署) | [07 开发与验证](#07-开发与验证) |
| [02 设计原理](#02-设计原理) | [05 使用指南](#05-使用指南) | [08 安全运维与故障排查](#08-安全运维与故障排查) |
| [03 系统功能](#03-系统功能) | [06 API 接入](#06-api-接入) | [09 研发路线](#09-研发路线) · [10 作者与生态](#10-作者与生态) |

## 01 项目简介

ACX 是一套独立、自托管的 Web 管理平台，面向 AI 应用研发者、模型研究人员和企业技术团队。它并非新训练的大语言模型，也不以修改模型参数为前提，而是在基础模型之上构建一层可审查的认知增强、执行编排和实验验证基础设施。

其研究目标是：在同一基础模型或可比较的模型条件下，通过技能、知识检索、长期记忆、任务分解、有限复核与资源调度改善指定任务的完成质量和效率；同时使用实验记录辨别哪些增强策略真正有效、哪些增加了不必要的成本。

| 传统直接推理 | ACX 增强路径 |
| :--- | :--- |
| 将问题直接提交给模型 | 按需选择模型、技能、知识与预算 |
| 单次生成后由用户判断 | 可选复核、独立比较和有限反馈 |
| 长任务依赖单轮上下文 | 持久化任务 DAG、节点状态与人工审批 |
| 效果主要依赖主观感受 | 对照实验、可比数据集及配对诊断 |
| 用量和失败原因不易集中分析 | 实际用量、时延、错误、追踪与实验归档 |

**适用场景：** 小模型增强实验、云端与本地模型比较、知识辅助问答、可审查的多步骤文本任务、策略优化、推理资源诊断及 AI 应用 API 接入。

## 02 设计原理

### 2.1 系统逻辑架构

以下为 ACX 的逻辑架构示意，不代表每次请求必然经过全部组件。

```mermaid
flowchart TB
    U["用户 / 外部 AI 应用"] --> W["中文 Web 控制台 / API"]
    W --> A["鉴权与运行边界"]
    A --> C["认知编排层"]
    C --> S["技能 · 知识检索 · 长期记忆"]
    S --> R["模型选择 · 输出预算 · 健康检查"]
    C --> R
    R --> G["统一模型网关"]
    G --> CLOUD["云端兼容模型 API"]
    G --> LOCAL["内置 Ollama 本地模型"]
    C --> T["任务 DAG / Worker / 审批"]
    T --> G
    C --> V["复核 · 评测 · 资源诊断"]
    G --> V
    V --> D["PostgreSQL / pgvector"]
    T --> D
    S --> D
    V --> O["实验历史 / 运行监控 / 文件交付"]
```

### 2.2 认知增强机制

| 机制 | 设计方式 | 约束与边界 |
| :--- | :--- | :--- |
| 模型网关 | 统一云端兼容接口与本地 Ollama；区分配置状态、实际探测和运行失败 | 不训练新模型，不保证所有厂商协议完整兼容 |
| 技能注入 | 启用文本技能，通过手选或规则匹配组织任务指令 | 文本技能不等于任意脚本执行 |
| 知识增强 | 本地词法检索、可配置向量检索与重排序，保留来源 | 外部向量化和知识发送需注意授权与隐私 |
| 长期记忆 | 显式保存、候选审查、去重、历史修订、启停与有效期 | 模型候选须由用户核实，不默认写入长期记忆 |
| 自适应预算 | 按复杂度选择输出额度，候选策略版本化、试验与受控试点 | 输出上限不等于总 Token 或账单硬上限 |
| 多步执行 | 将目标拆解为有依赖关系的 DAG，领取租约并记录节点输出 | 审批后执行，取消不能撤回已发出的外部请求 |
| 结果验证 | 精确匹配、有限复核、独立双模型比较 | 文本一致不等于事实正确 |
| 策略优化 | 开发集探索、重复实验、留出集审核、候选预算比较 | 不将单次改善视作普遍能力增益 |

### 2.3 如何判断增强是否有效

评测实验室在固定模型配置及约定输出预算下，比较不同执行路径：

| 实验组 | 方法 |
| :--- | :--- |
| 原始模型（Direct） | 原始问题直接推理，形成基线 |
| 固定指令（Instruction） | 添加固定任务指令，观察提示增强 |
| 验证反馈（ACX） | 根据精确答案验证结果，在受限范围内进行修复 |
| 盲重试（Retry Control） | 额外复核但不获得标准答案的通过/失败反馈，用于识别额外调用本身的影响 |

标准答案保留在服务端用于评分，不将答案正文作为模型提示。记录通过结果、调用次数、真实可得的 Token、延迟和失败状态。另有共享首次回答的等输出上限实验、版本化预算专项实验、持久化重复批次和留出集诊断。

> [!NOTE]
> 等输出上限不等于等实际资源消耗；不同供应商报告的 Token 规则及模型权重可能变化。未知用量不视为零。准确率提升、单位成功任务成本下降及硬件节省必须通过真实、可复核实验论证；精确答案评分也不能覆盖开放式事实核查。

## 03 系统功能

当前研发分支的主要界面与模块：

| 功能模块 | 核心功能 |
| :--- | :--- |
| **工作台** | 模型就绪状态、运行概览、快捷入口、运维访问控制 |
| **模型中心** | 模型注册、真实连接探测、模型档案、路由与计价配置、内置 Ollama 下载及驻留监控 |
| **认知工作区** | 直接推理、增强对话、技能与检索选用、预算配置、结果复核、归档 |
| **评测实验室** | 四组对照、专项预算实验、数据集、持久化批次、重复实验与候选策略诊断 |
| **任务中心** | DAG 计划、人工审批、依赖执行、租约恢复、取消、有限重试、尝试证据与交付文件库 |
| **技能中心** | 文本技能注册、编辑、启停及选择 |
| **知识与记忆** | 文本资料、检索、向量索引配置、来源、版本历史、记忆候选及生命周期 |
| **工具中心** | 有限确定性工具、受控 MCP 接入、执行审计与远程执行门禁 |
| **实验历史** | 实验归档、配对统计、异常样本与报告导出 |
| **运行监控** | 请求追踪、异常诊断、时延与吞吐采样、调度状态、诊断快照 |

### 模型支持

| 类型 | 默认允许的兼容供应商 / 服务 |
| :--- | :--- |
| 海外云端 | OpenAI |
| 国内云端 | DeepSeek、阿里云百炼兼容模式、智谱 AI、Moonshot、SiliconFlow |
| 本地模型 | 内置 Ollama，具体模型取决于可下载标签及设备资源 |
| 扩展供应商 | 由管理员配置受信任的官方兼容根地址白名单 |

预置兼容地址不意味着所有模型均已通过真实调用验收。实际可用性取决于模型 ID、账户额度、区域、协议和网络。

## 04 安装与部署

### 4.1 安装条件

| 项目 | 说明 |
| :--- | :--- |
| 推荐系统 | Windows 10 / 11，支持 WSL 2 与 Docker Desktop |
| 依赖 | [Git for Windows](https://git-scm.com/download/win)、[Docker Desktop](https://www.docker.com/products/docker-desktop/)、Docker Compose v2 |
| 端口 | 默认仅本机 18790 |
| 内存与磁盘 | ACX 容器及所选本地模型共同决定；本地模型需额外预留权重、上下文与运行内存 |
| 网络 | 首次构建需下载容器及 Java/Node 依赖；云模型需要访问官方 API |

Docker 构建已包含 Java 与 Node 环境，无需在宿主机额外安装 JDK、Maven 或 Node.js 才能执行推荐安装流程。非 Windows 环境具备 Docker Compose 时可进一步研究脚本兼容性，未完成跨平台真实安装验收。

### 4.2 Windows 一键安装（推荐 Git 克隆）

**第一步：** 安装并启动 Docker Desktop，确保 Docker Engine 正常运行。在终端检查：

```powershell
docker version
docker compose version
git --version
```

**第二步：** 克隆完整研发分支。

```powershell
git clone -b main https://github.com/ZhangLiang-cn/acx-platform.git ACX
cd ACX
```

**第三步：** 双击安装目录中的 `install.bat`，或执行：

```powershell
.\install.ps1
```

安装脚本会检查 Docker，生成管理员密钥、数据库密码和凭据加密密钥，构建并启动 ACX、PostgreSQL 和 Ollama。首次询问是否允许可信局域网访问时，建议选择默认 **N**。

**第四步：** 浏览器访问 [http://127.0.0.1:18790](http://127.0.0.1:18790)，使用安装脚本显示的 ACX 管理员密钥登录。

安装阶段不需要填写模型 API Key。密钥请妥善保管；忘记管理员密钥可在本机安装目录的 `.env` 中查看，禁止向他人分享该文件。

### 4.3 ZIP 下载方式

[下载完整主分支 ZIP](https://github.com/ZhangLiang-cn/acx-platform/archive/refs/heads/main.zip)，解压后确认目录中存在 `install.bat`、`Dockerfile`、`docker-compose.yml`、`.env.example`，然后按上面的安装流程执行。

**注意：** ZIP 解压目录不包含 Git 元数据，不能使用当前依赖 Git 的一键升级脚本。需要持续升级时，请优先使用 Git 克隆安装。

### 4.4 容器管理

在 ACX 安装目录执行：

```powershell
docker compose ps
docker compose logs --tail 100 acx
docker compose stop
docker compose start
```

数据库和 Ollama 模型文件分别保存在 `acx-db` 与 `acx-ollama` 数据卷中。正常停止或重建容器不应删除持久化数据卷。

## 05 使用指南

### 5.1 接入云端大模型

1. 登录控制台，打开 **模型中心 → 添加模型**。
2. 选择供应商预置的兼容 API 地址，填写供应商实际提供的模型 ID。
3. 填写从供应商官方平台取得的 API Key，保存配置。
4. 执行连接测试，检查真实推理结果。配置完成不等同于模型已经可用。
5. 前往认知工作区，选择已通过实际测试的模型并发起请求。

云端模型凭据通过安装时生成的 AES-256-GCM 密钥加密存储，不回显原始 API Key。新增供应商需将其受信任官方根地址加入 `ACX_ALLOWED_PROVIDER_URLS` 并重建服务；不要开放任意未知 URL。

### 5.2 下载和接入本地模型

进入 **模型中心 → 内置本地模型引擎**，输入模型标签，例如 `qwen3:4b` 或 `deepseek-r1:8b`，启动下载。完成后查看模型详情、接入注册表并执行真实连接测试。

内置 Ollama 使用容器内部兼容端点 `http://ollama:11434/v1`，不需要云端 API Key，也不默认将 11434 端口映射到宿主机。默认 CPU 运行；GPU 加速需要匹配设备驱动、容器 GPU 运行时及 Compose 配置，当前没有通用硬件加速验收结论。

本地下载记录可能因服务重启进入待核实状态；不能将其当作已成功或断点续传保证。

### 5.3 第一次认知增强实验

| 步骤 | 操作 |
| :--- | :--- |
| 01 | 进入认知工作区，选择已实测可用的模型 |
| 02 | 先使用直接推理作为基线，输入一个可核查的问题 |
| 03 | 切换增强模式，按需开启已启用的文本技能 |
| 04 | 如需知识或记忆，先确认来源与发送范围，再明确启用 |
| 05 | 选择固定输出额度或自适应预算，必要时授权有限复核 |
| 06 | 查看回答、使用的技能、检索来源、用量及耗时，并按需归档 |

例如，输入“根据已授权的运维制度资料，整理系统巡检检查项、异常处理方式及验收标准”。先比较直接模式与增强模式，再核对来源及遗漏项，不将生成文本直接视为正式制度。

### 5.4 建立知识库与记忆

进入 **知识与记忆**，新增资料标题、来源和正文；使用本地检索验证相关片段。需要混合检索时按界面配置向量服务、执行测试并构建索引。外部向量服务可能接收资料内容并产生费用，请明确授权后使用。

长期记忆可手动保存或从候选草稿整理，检查重复、敏感信息和有效期后确认写入；通过历史版本审查与恢复管理修订。

### 5.5 创建多步骤任务

在 **任务中心** 输入标题、目标、指定模型，并设置调用额度与单节点输出上限。生成 DAG 计划时即可能发生一次真实模型调用；检查节点、依赖和预算，批准后由 Worker 执行。

可以查看进度、节点尝试、失败原因和输出，按需取消或在系统允许时人工批准重试。已归档文本结果可派生下载 TXT、MD、DOCX、XLSX、PPTX、PDF、ZIP。Office/PDF 当前以文本交付为主，不等同于复杂图文排版，桌面软件兼容性仍待实机验收。

### 5.6 验证模型效果

打开 **评测实验室**，选择模型，填写问题与精确标准答案，并设定输出预算。例如：

| 问题 | 标准答案 |
| :--- | :--- |
| 17 × 19 等于多少？仅输出整数。 | 323 |
| 字符串 ACX2026 有多少个字符？仅输出整数。 | 7 |

运行四组对照后比较通过情况、实际调用次数、可得 Token 和延迟。重复测试时使用固定配置、开发集与留出集分离，避免以少数有利样本得出普遍提升结论。草稿创建通常不触发批量推理，实际启动前需确认费用。

## 06 API 接入

ACX 对外提供管理 API 以及 OpenAI-compatible 文本接口子集，适用于受信任的应用集成。管理密钥默认具有管理员权限，仅在受控本机或可信网络使用。

```bash
# 将环境变量 ACX_ADMIN_KEY 设置为本机管理员密钥
curl http://127.0.0.1:18790/v1/models \
  -H "Authorization: Bearer $ACX_ADMIN_KEY"
```

取得已注册的模型 ID 后，可测试非流式文本请求：

```bash
curl http://127.0.0.1:18790/v1/chat/completions \
  -H "Authorization: Bearer $ACX_ADMIN_KEY" \
  -H "Content-Type: application/json" \
  -d '{"model":"REPLACE_WITH_REGISTERED_MODEL_ID","messages":[{"role":"user","content":"你好，介绍一下 ACX。"}]}'
```

以上是 Bash 示例（Windows 可使用 Git Bash）。调用真实云模型可能产生费用。兼容接口不保证支持 OpenAI 全部字段或协议；不支持的参数可能被拒绝。

| 方法 | 接口 | 用途 |
| :--- | :--- | :--- |
| GET | /api/v1/models | 注册模型状态 |
| POST | /api/v1/models/{id}/probe | 真实推理探测 |
| GET | /api/v1/ollama | 本地模型运行状态 |
| POST | /api/v1/ollama/pulls | 下载本地模型 |
| GET | /api/v1/ollama/pulls/{id} | 查询下载任务 |
| POST | /api/v1/ollama/models/delete | 删除符合条件的本地模型 |
| GET / POST | /api/v1/model-config | 配置模型 |
| POST | /api/v1/model-config/{id}/delete | 移除模型配置 |
| POST | /api/v1/chat | 单次直接调用 |
| POST | /api/v1/acx/chat | 认知增强对话 |
| GET / POST | /api/v1/skills | 文本技能管理 |
| POST | /api/v1/skills/{id}/activation | 技能启停 |
| POST | /api/v1/evaluations/run | 对照实验 |
| GET | /api/v1/evaluations/history | 实验历史 |
| GET / POST | /api/v1/tasks | 任务列表 / 创建计划 |
| GET | /api/v1/tasks/{id} | 任务详情 |
| POST | /api/v1/tasks/{id}/approve | 审批执行 |
| POST | /api/v1/tasks/{id}/retry | 人工批准重试 |
| POST | /api/v1/tasks/{id}/cancel | 取消任务 |
| GET | /v1/models | 兼容模型列表 |
| POST | /v1/chat/completions | 兼容文本请求 |

此处列出主要入口，非完整 API 规范；详细请求契约以 [研发源码](https://github.com/ZhangLiang-cn/acx-platform/tree/main/src) 为准。管理 API 支持 Bearer 管理密钥或 X-ACX-Key。

## 07 开发与验证

### 技术栈

| 层级 | 技术 |
| :--- | :--- |
| Web | Vue 3.5、TypeScript、Vite、Node.js 22 构建环境 |
| 服务端 | Java 25、Spring Boot 4、Maven |
| 数据 | PostgreSQL 17、pgvector、JDBC |
| 模型 | OpenAI-compatible 网关、Ollama |
| 文档交付 | Apache POI、Apache PDFBox |
| 部署 | Docker Compose、多阶段容器构建 |
| 测试 | Maven、Node 原生测试、PostgreSQL 集成及 Chromium 冒烟测试 |

### 项目结构

```text
ACX/
├── src/                  # Java 服务端、资源与测试
├── web/                  # Vue 前端与测试
├── docs/                 # 研发路线与技术资料
├── scripts/              # 构建和验证辅助脚本
├── pom.xml               # Maven 项目配置
├── Dockerfile            # 多阶段镜像构建
├── docker-compose.yml    # ACX / PostgreSQL / Ollama
├── .env.example          # 部署配置模板
├── install.bat / .ps1    # 安装
├── update.bat / .ps1     # 升级
├── backup.ps1            # 数据库备份
└── uninstall.bat         # 卸载入口
```

### 开发环境测试

Docker 镜像构建执行前后端测试。独立开发时需要本机配置适用的 JDK 25、Maven、Node.js 22 和数据库测试环境；PDF 测试需安装相应的文泉驿正黑字体。

```bash
# 在项目根目录
mvn clean verify

# 前端
cd web
npm install
npm test
npm run build
```

[查看 GitHub Actions](https://github.com/ZhangLiang-cn/acx-platform/actions) · [查看研发与验收路线](https://github.com/ZhangLiang-cn/acx-platform/blob/main/docs/roadmap.md)

CI 结果与对应提交绑定。模拟模型、集成测试和浏览器冒烟不替代真实供应商、目标 Windows 设备、硬件采样或实际收益验收。

## 08 安全运维与故障排查

### 8.1 升级、备份与卸载

| 操作 | 方法与注意事项 |
| :--- | :--- |
| 升级 | Git 克隆安装目录双击 update.bat；先生成并检查数据库及凭据备份，失败则停止升级 |
| 独立备份 | 执行 powershell -File backup.ps1；加 -IncludeSecrets 可备份 .env |
| 保留数据卸载 | 双击 uninstall.bat，输入 KEEP，保留数据库与模型 |
| 彻底卸载 | 输入 DELETE 并二次确认，删除数据库卷、模型卷、凭据及备份目录 |
| 恢复 | 保护 PostgreSQL 归档及原 ACX_CREDENTIAL_KEY；当前不提供覆盖生产库的一键恢复 |

> [!CAUTION]
> 不要执行 `docker compose down -v`，除非确定需要删除持久化数据。备份不包含 Ollama 模型卷；数据库及凭据备份可能包含敏感信息，应限制访问并离线保护。丢失或更换 ACX_CREDENTIAL_KEY 将导致旧加密 API Key 无法解密。

### 8.2 安全设计

- 默认仅监听本机回环；可信局域网访问必须主动启用并配置防火墙。不要直接公网暴露。
- 单管理员密钥与可选独立只读监控密钥，并非多租户认证系统；监控密钥默认禁用，配置时须至少32字符且不同于管理员密钥，仅允许指定聚合 GET 接口。
- 模型凭据加密、供应商根地址白名单、人工费用授权、任务调度和 MCP 暂停门禁。
- 实验题目、标准答案、资料、任务正文及模型输出可保存在数据库；这些正文并非全部加密存储。避免输入未经授权的个人或企业敏感数据。
- 云端模型及向量服务可能接收明确选用的上下文；本地部署不等于所有推理路径完全离线。
- 外部请求一旦发出，取消、暂停或退出网页不保证撤回请求或费用。

### 8.3 常见问题

| 现象 | 排查方式 |
| :--- | :--- |
| Docker Engine 未运行 | 启动 Docker Desktop，执行 docker info，确认 Compose v2 |
| 构建依赖下载 404 / 429 | 检查网络、代理和上游仓库状态，稍后重新构建；不要跳过测试 |
| 浏览器无法访问 18790 | 查看 docker compose ps 和 ACX 日志，确认端口未被其他进程占用 |
| 模型已添加但不能使用 | 执行真实探测，检查模型 ID、兼容地址、密钥、余额及网络 |
| 401 / 403 | 检查 ACX 管理密钥或供应商权限；区分本地鉴权与上游鉴权 |
| 402 / 429 | 检查供应商计费状态、账户额度、调用频率及实际错误信息 |
| 本地模型下载慢或失败 | 检查 Ollama 日志、网络和磁盘空间；核对实际下载记录 |
| 本地推理缓慢 | 检查模型体积、内存、CPU/GPU 与并发，尝试适合资源的小模型 |
| ZIP 安装后不能升级 | 当前升级脚本需要 Git 元数据，应按 Git 克隆安装流程部署并妥善迁移数据 |

## 09 研发路线

| 阶段 | 研发重点 |
| :--- | :--- |
| v0.1 | 模型网关、真实调用、对照实验、安装闭环 |
| v0.2 | 技能、知识、记忆、模型路由、上下文与资源管理 |
| v0.3 | DAG、任务恢复、MCP、工具与可验证交付 |
| v0.4 | 数据集、重复评测、策略优化、留出集审核与有限试点 |
| v1.0 | 多租户、RBAC、安全审计、节点代理、真实部署及发布验收 |

上述是阶段目标，不是已完成版本列表。阶段并行研发，部分功能已经存在，但正式发布仍需真实云端与本地实验、目标设备安装与升级、恢复演练、协议及安全验收。完整增量以 [研发路线与验收记录](https://github.com/ZhangLiang-cn/acx-platform/blob/main/docs/roadmap.md) 为准。

## 10 作者与生态

<div align="center">

### AIBOT · 研发与探索

**从 AI 技术研究到可实际使用的工程工具。**

研发作品 · 智能体技术 · 企业应用 · 技能工具 · 技术交流

[![Website](https://img.shields.io/badge/官网-AIBOTCN-2563EB?style=flat-square)](https://www.aibotcn.com)
[![GitHub](https://img.shields.io/badge/GitHub-ZhangLiang--cn-24292F?style=flat-square&logo=github)](https://github.com/ZhangLiang-cn)
[![Email](https://img.shields.io/badge/Email-联系作者-EA4335?style=flat-square&logo=gmail&logoColor=white)](mailto:lightzhangpro@gmail.com)

</div>

### 相关研发作品

| 作品 | 定位 |
| :--- | :--- |
| [岗位自动投递助手](https://github.com/ZhangLiang-cn/job-apply-assistant) | 多招聘平台投递管理与执行台账 |
| [AIBOT 文档中心](https://github.com/ZhangLiang-cn/AIBOT-Document-Center) | 文档识别、处理与智能化工作流 |
| [公文助手专业版](https://github.com/ZhangLiang-cn/AIBOT-Gongwen-Pro) | 正式公文写作与规范化 |
| [论文助手专业版](https://github.com/ZhangLiang-cn/AIBOT-Thesis-Pro) | 论文结构与学术写作辅助 |
| [全球股票研究](https://github.com/ZhangLiang-cn/AIBOT-Global-Stock-Research) | 市场、行业及公司研究辅助 |
| [紫微斗数](https://github.com/ZhangLiang-cn/AIBOT-Ziwei-Doushu) · [四柱八字](https://github.com/ZhangLiang-cn/AIBOT-Bazi) | 传统文化研究类工具 |

### 联系与合作

| 渠道 | 联系方式 |
| :--- | :--- |
| 作者 | 张亮 · AIBOT 研发与探索 |
| 商务 / 技术邮箱 | [578069230zl@gmail.com](mailto:578069230zl@gmail.com) · [lightzhangpro@gmail.com](mailto:lightzhangpro@gmail.com) |
| 品牌官网 | [www.aibotcn.com](https://www.aibotcn.com) |
| 作品网站 | [www.sosoos.com](https://www.sosoos.com) · [www.ailnc.com](https://www.ailnc.com) |
| X（Twitter） | [AIBOT｜研发与探索 @J4pFj](https://x.com/search?q=AIBOT%7C%E7%A0%94%E5%8F%91%E4%B8%8E%E6%8E%A2%E7%B4%A2%20%40J4pFj) |
| GitHub | [ZhangLiang-cn](https://github.com/ZhangLiang-cn) |
| 功能建议 / 缺陷 | [GitHub Issues](https://github.com/ZhangLiang-cn/acx-platform/issues) |

欢迎模型增强研究、AI 应用工程、企业智能化技术交流、研发合作及项目建议。反馈问题时请提供分支、提交版本、系统环境、复现步骤与脱敏日志，切勿提交 API Key、管理员密钥、原始业务资料。

### 许可与声明

本仓库原创代码采用 [MIT License](LICENSE)。第三方组件遵循各自许可证；使用和再分发时请同时遵守对应上游项目及模型的许可要求。项目仅用于研发与受控试验，不承诺准确性、资源节省或生产可用性。

---

<div align="center">

**ACX · Adaptive Cognitive eXtension**

An experimental platform for measurable cognitive enhancement.

[下载源码](https://github.com/ZhangLiang-cn/acx-platform/archive/refs/heads/main.zip) · [源码与路线](https://github.com/ZhangLiang-cn/acx-platform/tree/main) · [Star / 关注项目](https://github.com/ZhangLiang-cn/acx-platform) · [联系作者](mailto:lightzhangpro@gmail.com)

<sub>© AIBOT 研发与探索 · 张亮</sub>

</div>
