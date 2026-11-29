# ACX · Adaptive Cognitive eXtension

独立的自适应认知增强与模型能力编排平台。

## v0.1 开发预览
真实云端 / 本地 OpenAI-compatible 模型调用、原始 / 固定指令 / 验证反馈 / 盲重试四组对照实验、精确答案验证、受限修复、实际用量与延迟记录、PostgreSQL 持久化、中文 Vue 管理界面、可启停文本技能、增强工作区、受控 Web 模型配置。不是生产版本；尚未通过真实模型及部署验收，不宣称模型能力已提升。

## Windows 一键安装

推荐 Windows 10/11 + Git for Windows + Docker Desktop + WSL 2。安装程序会自动生成 ACX 管理密钥、PostgreSQL 密码与模型凭据加密密钥；**安装时不需要填写任何云模型 API Key**。

先下载完整研发分支（不要下载默认 main 分支）：

    git clone -b feature/v0.1-model-lab https://github.com/ZhangLiang-cn/acx-platform.git ACX
    cd ACX

双击 `install.bat`，或在 PowerShell 执行 `.\install.ps1`。安装程序会检查 Docker Engine、生成安全配置、构建容器并等待 ACX 首页返回 HTTP 200。

安装程序默认只监听本机回环地址；首次安装可选择是否允许可信局域网访问。启动后打开 http://127.0.0.1:18790，使用安装程序显示的 ACX 管理密钥登录。忘记密钥可在本机 .env 中读取，切勿分享该文件。

## 安装后配置云模型

进入 ACX「模型中心」→「添加模型」，选择已预置的官方兼容 API 地址，填写真实模型 ID 和供应商官方 API Key。凭据由安装时生成的 AES-256-GCM 密钥加密后保存在 PostgreSQL 中，不会回显。云模型必须填写密钥；本地 Ollama 模型不需要 API Key。

默认允许的兼容端点包括 OpenAI、DeepSeek、阿里云百炼兼容模式、智谱、Moonshot、SiliconFlow 与内置 Ollama。若需接入其他供应商，需由管理员把其官方 HTTPS 根地址加入 ACX_ALLOWED_PROVIDER_URLS 白名单后重启服务。

## 内置 Ollama 本地模型

ACX Compose 默认同时部署 Ollama 服务，模型文件持久化在独立的 acx-ollama 数据卷中。进入「模型中心」的「内置本地模型引擎」，输入 Ollama 模型标签（例如 qwen3:4b 或 deepseek-r1:8b），即可下载、查看、接入模型注册表或删除本地文件。11434 端口不映射到宿主机公网，只在 ACX 内部 Docker 网络通信。

默认以 CPU 模式运行；GPU 加速需要宿主机驱动、Docker GPU 运行时与对应 Compose 配置。模型下载会占用磁盘空间和网络流量，下载前请确认可用容量。

## 升级、备份与卸载

- 升级：双击 `update.bat`。脚本先调用 backup.ps1 生成经 SHA-256 和 pg_restore 目录检查的数据库自定义格式归档及 .env 备份；备份失败则停止升级。
- 独立备份：在安装目录执行 `powershell -File backup.ps1`（macOS/Linux PowerShell 7 使用 `pwsh -File backup.ps1`）。加 `-IncludeSecrets` 可备份 .env。备份含敏感数据，请离线保存并限制目录访问。备份不含 Ollama 模型数据卷；不应将 .env 或归档提交到 GitHub。校验成功不代表完整恢复成功，CI 仅在独立测试数据库执行恢复演练，不提供覆盖生产数据库的一键恢复。
- 卸载：双击 `uninstall.bat`，输入 KEEP 仅移除容器并保留数据库与模型；输入 DELETE 并二次确认才会删除数据库卷、本地模型卷、.env 凭据和 backups 备份目录。
- 手动操作时不要执行 `docker compose down -v`，除非确实要清空 ACX 数据。
- 必须备份 .env 中的 ACX_CREDENTIAL_KEY；丢失或更换后，旧的加密 API Key 将无法解密。

## 安全边界

ACX 当前是单管理员及可选独立只读监控密钥的研发预览版，不是多租户生产认证系统。管理员可在 .env 设置至少32字符且不同于 ACX_ADMIN_KEY 的 ACX_MONITOR_KEY，并重建 ACX 容器。监控密钥仅允许9个精确 GET 聚合指标接口，禁止模型调用、原始数据、配置读取及变更。允许列表可在工作台运维访问控制查看；密钥不回显。默认仅本机访问；如开放可信局域网，仍应使用防火墙限制访问，不要暴露到公网。实验数据、任务内容、标准答案和模型输出会写入本地数据库，不应输入未获授权的敏感信息。

## 接口
- GET /api/v1/models — 配置状态
- GET /api/v1/ollama — 本地 Ollama 运行状态与已下载模型
- POST /api/v1/ollama/pulls — 启动本地模型下载
- GET /api/v1/ollama/pulls/{id} — 查询下载进度
- POST /api/v1/ollama/models/delete — 删除本地模型
- POST /api/v1/models/{id}/probe — 真实推理测试
- POST /api/v1/chat — 单次真实模型调用
- POST /api/v1/evaluations/run — 四组对照实验
- GET /api/v1/evaluations/history — 近 50 次实验
- GET /v1/models — 兼容模型清单
- POST /v1/chat/completions — 非流式文本兼容子集，拒绝不支持的参数

管理和兼容接口使用 Authorization: Bearer <ACX_ADMIN_KEY>，或 X-ACX-Key。实验结果含用户题目、标准答案及模型输出，保存于本地数据库，不应输入敏感数据。管理密钥是单用户开发预览方案，非多租户认证系统。

## 验证
CI 分开执行 Maven 单元测试、前端单元测试、前端生产构建；Docker 镜像构建再次执行前后端验证。对照实验使用固定模型、相同输入与每次生成上限，ACX 最多额外一次修复，分别报告实际调用次数、延迟、Token（供应商未提供则显示未知）。当前仅精确答案验证，不适用于开放式任务，不作为通用能力提升证明。

## 路线
v0.1 模型网关与实验室 → v0.2 技能 / RAG / 记忆 → v0.3 DAG / MCP / 独立验证 → v0.4 自主进化与评测 → v1.0 安全、节点代理、低成本部署。
详见 docs/roadmap.md。

## 本轮新增功能
- 工作台：显示配置模型数量、本会话实际推理成功数、启用技能和最近实验记录数量。
- 模型中心：安装程序自动生成 ACX_CREDENTIAL_KEY 和管理员密钥；模型供应商 API Key 在安装后由用户自行录入，凭据使用 AES-256-GCM 加密存储。服务端仅允许预置的官方 API 根地址与内置 Ollama；新增供应商需管理员扩展白名单。HTTP 本地端点不允许携带 API Key。默认仅回环访问，可信局域网访问需在首次安装时主动选择。
- 技能中心：内置三个文本技能，自定义技能默认禁用，管理员确认后启用。自动匹配使用关键词，不执行脚本、不联网、不宣称完整 Agent Skills 兼容。
- 认知工作区：单次增强对话支持手选或自动匹配最多三个技能，返回实际使用技能、执行阶段、Token 与耗时。上下文暂以字符预算约束，非模型 tokenizer 精确预算。
- 评测增加盲重试控制组：固定指令 + 第二次检查，但不提供标准答案通过/失败反馈。验证反馈组仅失败时再调用。最多六次总调用；各组预算仍非完全相等。固定指令评测不等同完整技能评测。

新增 API：
- GET/POST /api/v1/model-config
- POST /api/v1/model-config/{id}/delete
- GET/POST /api/v1/skills
- POST /api/v1/skills/{id}/activation
- POST /api/v1/acx/chat

尚未实现：向量语义 RAG、自动记忆整合、原生 Provider、精确成本、完整能力评分路由、MCP、外部工具验证、Go Node Agent、多租户、流式对话。当前 GitHub Actions 已通过前后端测试、生产构建、Compose 配置校验和 Docker 镜像构建；真实 Windows 安装、Ollama 模型下载及官方供应商 API 调用仍需在目标设备上验收。

## v0.2 / v0.3 研发预览
- 知识与记忆：手动保存文本、分段、中文及英文关键词 IDF 排序、来源可追溯；知识和记忆默认不注入模型，按任务明确启用。
- 模型路由：记录最近实际探测；自动路由仅选 24 小时内响应成功的模型，优先本地，再按延迟排序；不是模型能力评分。
- 任务中心：提交目标后由指定模型生成 2–4 个文本 DAG 节点，严格校验编号、依赖、最终节点可达性。规划需一次真实调用，计划不合规不自动重试。管理员批准后才进入 Worker 队列。
- 任务执行：单 Worker 顺序执行就绪节点，事务预占调用预算、记录执行租约、持久化输出。每个任务最多预占 9 次调用（含规划）。租约过期标记失败，必须人工批准重试；取消不会撤回已经发出的模型请求。用量未知时不报告为零。
- 独立校验：可提供精确标准答案（不发送给模型）；否则仅检查正常结束、非空与长度，不宣称事实验证。
- UI：任务列表、进度、DAG 依赖时间线、节点输出、错误、审批、重试、取消、事件查询。
- 测试：CI 新增 PostgreSQL 17 服务，测试真实数据持久化、审批、断点恢复、失败重试及过期租约。测试中模型是受控 fixture，不等同真实供应商验收。

API：GET/POST /api/v1/tasks；GET /api/v1/tasks/{id}；POST /api/v1/tasks/{id}/approve、retry、cancel。
当前仅文本节点，未实现联网、终端、文件操作或 MCP；无严格金额预算、并行节点执行和生产级分布式调度。仅限受信任管理员自托管实验，任务内容与标准答案保存在数据库中。

### 文件交付格式

已归档任务支持 TXT、DOCX、XLSX、PPTX、PDF、MD 和 ZIP 派生文件。PDF 使用镜像内 fonts-wqy-zenhei 中文字体（嵌入子集）；缺字形明确报错，原文不受影响。原生 Maven 测试环境需安装相同字体包。PPTX/PDF 为文本分页，不自动生成复杂图表。
