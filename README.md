# ACX · Adaptive Cognitive eXtension

独立的自适应认知增强与模型能力编排平台。

## v0.1 开发预览
真实云端 / 本地 OpenAI-compatible 模型调用、原始 / 固定指令 / 验证反馈 / 盲重试四组对照实验、精确答案验证、受限修复、实际用量与延迟记录、PostgreSQL 持久化、中文 Vue 管理界面、可启停文本技能、增强工作区、受控 Web 模型配置。不是生产版本；尚未通过真实模型及部署验收，不宣称模型能力已提升。

## 启动
需要 Docker Compose。复制 .env.example 为 .env，设置至少 32 字符的 ACX_ADMIN_KEY、数据库密码、真实模型 ID 和 API Key。不得提交 .env。

    docker compose up --build -d
    docker compose logs -f acx

打开 http://127.0.0.1:18790，输入 ACX_ADMIN_KEY。模型中心中“已配置”不等于“可用”；使用实测按钮发起真实推理（可能产生费用）。
云模型配置使用供应商提供的兼容 API 根路径（通常含 /v1），本地模型例如 Ollama 的 /v1。容器通过 host.docker.internal 访问宿主机；Linux 配置见 compose。宿主推理服务必须允许来自 Docker 网络的访问，并通过防火墙限制来源，禁止公开到公网。也可以直接使用受信任的局域网地址。

## 接口
- GET /api/v1/models — 配置状态
- POST /api/v1/models/{id}/probe — 真实推理测试
- POST /api/v1/chat — 单次真实模型调用
- POST /api/v1/evaluations/run — 四组对照实验
- GET /api/v1/evaluations/history — 近 50 次实验
- GET /v1/models — 兼容模型清单
- POST /v1/chat/completions — 非流式文本兼容子集，拒绝不支持的参数

管理和兼容接口使用 Authorization: Bearer <ACX_ADMIN_KEY>，或 X-ACX-Key。实验结果含用户题目、标准答案及模型输出，保存于本地数据库，不应输入敏感数据。管理密钥是单用户开发预览方案，非多租户认证系统。

## 验证
CI 执行 Maven 单元测试和 Vue 构建。对照实验使用固定模型、相同输入与每次生成上限，ACX 最多额外一次修复，分别报告实际调用次数、延迟、Token（供应商未提供则显示未知）。当前仅精确答案验证，不适用于开放式任务，不作为通用能力提升证明。

## 路线
v0.1 模型网关与实验室 → v0.2 技能 / RAG / 记忆 → v0.3 DAG / MCP / 独立验证 → v0.4 自主进化与评测 → v1.0 安全、节点代理、低成本部署。
详见 docs/roadmap.md。

## 本轮新增功能
- 工作台：显示配置模型数量、本会话实际推理成功数、启用技能和最近实验记录数量。
- 模型中心：环境变量模型保留；Web 新增/移除模型由服务端 URL 白名单约束。生成独立的随机加密密钥，例如 `openssl rand -base64 32`，写入 ACX_CREDENTIAL_KEY（不要提交）；通过 ACX_ALLOWED_PROVIDER_URLS 指定逗号分隔的可信 API 根地址。数据库只保存 AES-256-GCM 加密后的凭据；加密密钥需单独备份，不能随意更换。HTTP 本地端点不允许携带 API Key。部署依然限可信单用户、回环访问。
- 技能中心：内置三个文本技能，自定义技能默认禁用，管理员确认后启用。自动匹配使用关键词，不执行脚本、不联网、不宣称完整 Agent Skills 兼容。
- 认知工作区：单次增强对话支持手选或自动匹配最多三个技能，返回实际使用技能、执行阶段、Token 与耗时。上下文暂以字符预算约束，非模型 tokenizer 精确预算。
- 评测增加盲重试控制组：固定指令 + 第二次检查，但不提供标准答案通过/失败反馈。验证反馈组仅失败时再调用。最多六次总调用；各组预算仍非完全相等。固定指令评测不等同完整技能评测。

新增 API：
- GET/POST /api/v1/model-config
- POST /api/v1/model-config/{id}/delete
- GET/POST /api/v1/skills
- POST /api/v1/skills/{id}/activation
- POST /api/v1/acx/chat

尚未实现：RAG、持久化记忆、原生 Provider、精确成本、自动模型路由、DAG/MCP、独立任务验证、Go Node Agent、多租户、流式对话。新提交尚需 CI、数据库启动和真实供应商验收。
