# ACX：LangGraph + Python 迁移

首个迁移切片是现有 `POST /api/v1/acx/chat` 的认知决策。不是另起一套 UI，也不强制迁移已有数据库。

- Python 3.12 + LangGraph `StateGraph` 接管确定性算术路由及生成后停止、一次复核、一次升级决策。
- Spring 保留认证、资料共享同意、输入与引用检查、模型凭据、实际模型调用、预算、数据库观察以及原响应字段。Python 仅接收枚举和布尔值，不接收提示、答案、知识、密钥，也不直接联网。
- 引擎异常返回 503，不对失败请求发起额外模型调用；若异常出现在初稿生成后，首次模型调用已经发生。单实例同时允许四个决策进程，每个最多五秒。默认不重试调用模型。
- 现有 Java 任务 DAG Worker、任务审批、检索、记忆、评测、归档没有整体改写，继续沿用原 API 和数据。
- Docker Compose 默认启用 `langgraph`；在 `.env` 设置 `ACX_COGNITIVE_ENGINE=java` 后重启 ACX 容器即可回滚。不使用 Docker 的 Jar 默认维持 Java；显式选 LangGraph 时需安装 `runtime/requirements.txt`，并设置 `ACX_COGNITIVE_PYTHON`、`ACX_COGNITIVE_DIRECTORY` 为解释器和 runtime 目录的绝对路径。

## 验证

```bash
cd runtime
python -m pip install -r requirements.txt
python -m unittest discover -s tests -v
```

GitHub Actions 的生产容器 smoke 另外调用通过认证的原认知端点，验收 `2+3` 返回 `5`、模型调用数为 0，并带有 `LangGraph: CALCULATE` 阶段。无模型密钥即可重复该验收；它不能替代真实模型效果验证或生产部署。
