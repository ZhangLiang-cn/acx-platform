-- Independent experiment protocol; never mixed with legacy evaluation aggregates.
CREATE TABLE IF NOT EXISTS acx_equal_budget_runs (
 id UUID PRIMARY KEY,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 model_id TEXT NOT NULL,
 question TEXT NOT NULL,
 expected TEXT NOT NULL,
 report JSONB NOT NULL CHECK(jsonb_typeof(report)='object')
);
CREATE INDEX IF NOT EXISTS acx_equal_budget_recent_idx ON acx_equal_budget_runs(created_at DESC,id DESC);

CREATE TABLE IF NOT EXISTS acx_eval_runs (
 id UUID PRIMARY KEY,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 model_id TEXT NOT NULL,
 model_name TEXT NOT NULL,
 question TEXT NOT NULL,
 expected TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS acx_eval_results (
 run_id UUID NOT NULL REFERENCES acx_eval_runs(id) ON DELETE CASCADE,
 mode TEXT NOT NULL CHECK (mode IN ('DIRECT','SKILL','ACX')),
 output TEXT NOT NULL,
 passed BOOLEAN NOT NULL,
 calls INTEGER NOT NULL CHECK (calls BETWEEN 0 AND 2),
 tokens BIGINT,
 latency_ms BIGINT NOT NULL,
 error_code TEXT,
 PRIMARY KEY(run_id,mode)
);
CREATE INDEX IF NOT EXISTS acx_eval_runs_created_idx ON acx_eval_runs(created_at DESC);
CREATE INDEX IF NOT EXISTS acx_eval_runs_model_recent_idx ON acx_eval_runs(model_id,model_name,created_at DESC,id DESC);

CREATE TABLE IF NOT EXISTS acx_skills (
 id VARCHAR(63) PRIMARY KEY,
 name VARCHAR(100) NOT NULL,
 description TEXT NOT NULL,
 instructions TEXT NOT NULL,
 enabled BOOLEAN NOT NULL DEFAULT FALSE,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS acx_schema_markers (name TEXT PRIMARY KEY);
WITH first_seed AS (INSERT INTO acx_schema_markers(name) VALUES ('builtin-skills-v1') ON CONFLICT DO NOTHING RETURNING name)
INSERT INTO acx_skills(id,name,description,instructions,enabled) SELECT v.* FROM (VALUES
 ('software-review','代码审查','Java Python 代码 编程 测试 调试 SQL','核对输入、边界条件、错误处理、安全和测试。未执行的测试不得称为已通过。',true),
 ('research-review','研究分析','研究 分析 报告 资料 证据','明确研究问题，区分证据、推断与未知信息。不得编造来源，缺乏证据时说明限制。',true),
 ('document-writing','文档写作','文档 公文 报告 总结 写作','保留用户提供的事实、格式和约束。组织结构，检查前后内容一致性，不编造数字。',true)) AS v(id,name,description,instructions,enabled) WHERE EXISTS (SELECT 1 FROM first_seed)
ON CONFLICT(id) DO NOTHING;
-- Preserve exact outcomes for new experiments; legacy rows remain distinguishable.
ALTER TABLE acx_eval_results ADD COLUMN IF NOT EXISTS outcome TEXT;
ALTER TABLE acx_eval_results DROP CONSTRAINT IF EXISTS acx_eval_results_outcome_check;
ALTER TABLE acx_eval_results ADD CONSTRAINT acx_eval_results_outcome_check CHECK (outcome IN ('PASSED','ANSWER_MISMATCH','INVALID_ENCODING','EMPTY_OUTPUT','INCOMPLETE_OUTPUT','PROVIDER_ERROR','REQUEST_REJECTED'));
ALTER TABLE acx_eval_results DROP CONSTRAINT IF EXISTS acx_eval_results_calls_check;
ALTER TABLE acx_eval_results ADD CONSTRAINT acx_eval_results_calls_check CHECK (calls BETWEEN 0 AND 2);
ALTER TABLE acx_eval_results DROP CONSTRAINT IF EXISTS acx_eval_results_mode_check;
ALTER TABLE acx_eval_results ADD CONSTRAINT acx_eval_results_mode_check CHECK (mode IN ('DIRECT','SKILL','ACX','RETRY_CONTROL'));

CREATE TABLE IF NOT EXISTS acx_custom_models (
 id TEXT PRIMARY KEY,
 name VARCHAR(200) NOT NULL,
 url TEXT NOT NULL,
 encrypted_key TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS acx_context_items (
 id UUID PRIMARY KEY,
 kind VARCHAR(16) NOT NULL CHECK(kind IN ('KNOWLEDGE','MEMORY')),
 title VARCHAR(120) NOT NULL,
 source VARCHAR(300) NOT NULL,
 content TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE acx_context_items ADD COLUMN IF NOT EXISTS revision INTEGER NOT NULL DEFAULT 1 CHECK(revision>=1);
-- Historical snapshots are bounded by ContextStore; deletion cascades to history.
ALTER TABLE acx_context_items ADD COLUMN IF NOT EXISTS memory_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE acx_context_items ADD COLUMN IF NOT EXISTS memory_expires_at TIMESTAMPTZ;
ALTER TABLE acx_context_items ADD COLUMN IF NOT EXISTS lifecycle_revision INTEGER NOT NULL DEFAULT 1 CHECK(lifecycle_revision>=1);
CREATE OR REPLACE VIEW acx_retrievable_context_items AS
 SELECT id,kind,title,source,content,created_at,revision FROM acx_context_items
 WHERE kind='KNOWLEDGE' OR (kind='MEMORY' AND memory_enabled AND (memory_expires_at IS NULL OR memory_expires_at>statement_timestamp()));

CREATE TABLE IF NOT EXISTS acx_context_revisions (
 item_id UUID NOT NULL REFERENCES acx_context_items(id) ON DELETE CASCADE,
 revision INTEGER NOT NULL CHECK(revision>=1),
 title VARCHAR(120) NOT NULL,
 source VARCHAR(300) NOT NULL,
 content TEXT NOT NULL,
 saved_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 PRIMARY KEY(item_id,revision)
);
CREATE TABLE IF NOT EXISTS acx_context_chunks (
 item_id UUID NOT NULL REFERENCES acx_context_items(id) ON DELETE CASCADE,
 chunk_index INTEGER NOT NULL,
 content TEXT NOT NULL,
 PRIMARY KEY(item_id,chunk_index)
);
CREATE INDEX IF NOT EXISTS acx_context_kind_idx ON acx_context_items(kind,created_at DESC);

CREATE TABLE IF NOT EXISTS acx_model_probes (
 model_id TEXT PRIMARY KEY,
 model_name TEXT NOT NULL,
 state TEXT NOT NULL CHECK(state IN ('RESPONDED','FAILED')),
 latency_ms BIGINT,
 tested_at TIMESTAMPTZ NOT NULL,
 error TEXT
);

-- Durable task runtime, isolated from benchmark runs.
CREATE TABLE IF NOT EXISTS acx_tasks (
 id UUID PRIMARY KEY,
 title VARCHAR(120) NOT NULL,
 goal TEXT NOT NULL,
 model_id TEXT NOT NULL,
 model_name TEXT NOT NULL,
 state TEXT NOT NULL CHECK(state IN ('DRAFT','READY','RUNNING','FAILED','COMPLETED','CANCELLED','REVIEW_REQUIRED')),
 expected TEXT,
 calls INTEGER NOT NULL DEFAULT 1 CHECK(calls BETWEEN 1 AND 9),
 tokens BIGINT,
 max_calls INTEGER NOT NULL DEFAULT 9 CHECK(max_calls BETWEEN 2 AND 9),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE acx_tasks DROP CONSTRAINT IF EXISTS acx_tasks_state_check;
ALTER TABLE acx_tasks ADD CONSTRAINT acx_tasks_state_check CHECK(state IN ('DRAFT','READY','RUNNING','FAILED','COMPLETED','CANCELLED','REVIEW_REQUIRED'));
ALTER TABLE acx_tasks ADD COLUMN IF NOT EXISTS config_fingerprint VARCHAR(64);
ALTER TABLE acx_tasks ADD COLUMN IF NOT EXISTS node_output_tokens INTEGER NOT NULL DEFAULT 1024 CHECK(node_output_tokens IN (256,512,1024,2048));
CREATE TABLE IF NOT EXISTS acx_task_steps (
 task_id UUID NOT NULL REFERENCES acx_tasks(id) ON DELETE CASCADE,
 step_no INTEGER NOT NULL CHECK(step_no BETWEEN 1 AND 4),
 instruction TEXT NOT NULL,
 dependencies TEXT NOT NULL,
 state TEXT NOT NULL CHECK(state IN ('PENDING','RUNNING','DONE','FAILED','CANCELLED')),
 attempt INTEGER NOT NULL DEFAULT 0,
 lease_id UUID,
 lease_until TIMESTAMPTZ,
 output TEXT,
 error TEXT,
 tokens BIGINT,
 latency_ms BIGINT,
 PRIMARY KEY(task_id,step_no)
);
ALTER TABLE acx_task_steps ADD COLUMN IF NOT EXISTS completion_tokens BIGINT CHECK(completion_tokens>=0);
ALTER TABLE acx_task_steps ADD COLUMN IF NOT EXISTS not_before TIMESTAMPTZ;
CREATE TABLE IF NOT EXISTS acx_task_attempts (
 task_id UUID NOT NULL,
 step_no INTEGER NOT NULL,
 attempt_no INTEGER NOT NULL CHECK(attempt_no BETWEEN 1 AND 9),
 lease_id UUID NOT NULL UNIQUE,
 state VARCHAR(12) NOT NULL CHECK(state IN ('RESERVED','DONE','FAILED','UNKNOWN')),
 tokens BIGINT CHECK(tokens>=0),
 completion_tokens BIGINT CHECK(completion_tokens>=0),
 latency_ms BIGINT CHECK(latency_ms>=0),
 started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 finished_at TIMESTAMPTZ,
 PRIMARY KEY(task_id,step_no,attempt_no),
 FOREIGN KEY(task_id,step_no) REFERENCES acx_task_steps(task_id,step_no) ON DELETE CASCADE,
 CHECK((state='RESERVED')=(finished_at IS NULL))
);
ALTER TABLE acx_task_attempts ADD COLUMN IF NOT EXISTS dispatched_at TIMESTAMPTZ;
CREATE INDEX IF NOT EXISTS acx_task_active_leases_idx ON acx_task_steps(lease_until) WHERE state='RUNNING';
CREATE TABLE IF NOT EXISTS acx_task_events (
 event_id BIGSERIAL PRIMARY KEY,
 task_id UUID NOT NULL REFERENCES acx_tasks(id) ON DELETE CASCADE,
 event_type TEXT NOT NULL,
 detail TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS acx_task_queue_idx ON acx_tasks(state,created_at);
CREATE INDEX IF NOT EXISTS acx_task_events_idx ON acx_task_events(task_id,event_id);

-- Preserve experimental configuration; older runs remain explicitly unknown.
ALTER TABLE acx_eval_runs ADD COLUMN IF NOT EXISTS max_output_tokens INTEGER CHECK (max_output_tokens BETWEEN 32 AND 512);
ALTER TABLE acx_eval_runs ADD COLUMN IF NOT EXISTS config_fingerprint VARCHAR(64);
ALTER TABLE acx_eval_runs ADD COLUMN IF NOT EXISTS protocol_version VARCHAR(40);
CREATE INDEX IF NOT EXISTS acx_eval_runs_provenance_idx ON acx_eval_runs(model_id,config_fingerprint,protocol_version,max_output_tokens,created_at DESC,id DESC) WHERE config_fingerprint IS NOT NULL;

-- Durable evaluation batch drafts, independent of the browser queue.
CREATE TABLE IF NOT EXISTS acx_eval_batches (
 id UUID PRIMARY KEY,
 title VARCHAR(120) NOT NULL,
 model_id TEXT NOT NULL,
 model_name TEXT NOT NULL,
 max_output_tokens INTEGER NOT NULL CHECK(max_output_tokens BETWEEN 32 AND 512),
 state TEXT NOT NULL CHECK(state IN ('DRAFT','READY','RUNNING','PAUSED','COMPLETED','FAILED','CANCELLED')),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS config_fingerprint VARCHAR(64);
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS recovery_count INTEGER NOT NULL DEFAULT 0 CHECK(recovery_count>=0);
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS last_recovered_at TIMESTAMPTZ;
CREATE TABLE IF NOT EXISTS acx_eval_batch_items (
 batch_id UUID NOT NULL REFERENCES acx_eval_batches(id) ON DELETE CASCADE,
 item_no INTEGER NOT NULL CHECK(item_no BETWEEN 1 AND 10),
 question TEXT NOT NULL,
 expected TEXT NOT NULL,
 state TEXT NOT NULL CHECK(state IN ('PENDING','RUNNING','DONE','FAILED')),
 run_id UUID REFERENCES acx_eval_runs(id),
 error TEXT,
 PRIMARY KEY(batch_id,item_no)
);
ALTER TABLE acx_eval_batch_items ADD COLUMN IF NOT EXISTS lease_until TIMESTAMPTZ;
CREATE INDEX IF NOT EXISTS acx_eval_batch_items_lease_idx ON acx_eval_batch_items(lease_until) WHERE state='RUNNING';
CREATE INDEX IF NOT EXISTS acx_eval_batches_state_idx ON acx_eval_batches(state,created_at);

-- Append-only recovery events; historical counters may predate this migration.
CREATE TABLE IF NOT EXISTS acx_eval_batch_recoveries (
 batch_id UUID NOT NULL REFERENCES acx_eval_batches(id) ON DELETE CASCADE,
 recovery_no INTEGER NOT NULL CHECK(recovery_no>0),
 pending_count INTEGER NOT NULL CHECK(pending_count BETWEEN 1 AND 10),
 failed_count INTEGER NOT NULL CHECK(failed_count BETWEEN 1 AND 10),
 recovered_at TIMESTAMPTZ NOT NULL,
 PRIMARY KEY(batch_id,recovery_no),
 CHECK(pending_count+failed_count<=10)
);


-- Explicit administrator-entered prices per million tokens; no implicit free tier.
CREATE TABLE IF NOT EXISTS acx_model_prices (
 model_id TEXT PRIMARY KEY,
 model_name TEXT NOT NULL,
 currency VARCHAR(3) NOT NULL CHECK(currency IN ('CNY','USD')),
 input_rate NUMERIC(20,8) NOT NULL CHECK(input_rate BETWEEN 0 AND 1000000),
 output_rate NUMERIC(20,8) NOT NULL CHECK(output_rate BETWEEN 0 AND 1000000),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Administrator-declared capability tier; independent of measured quality.
CREATE TABLE IF NOT EXISTS acx_model_capabilities (
 model_id TEXT PRIMARY KEY,
 model_name TEXT NOT NULL,
 tier VARCHAR(16) NOT NULL CHECK(tier IN ('LIGHT','STANDARD','ADVANCED')),
 notes VARCHAR(500) NOT NULL DEFAULT '',
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Explicitly saved inference archives; never written automatically by model calls.
CREATE TABLE IF NOT EXISTS acx_inference_archives (
 id UUID PRIMARY KEY,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 model_id TEXT NOT NULL CHECK(char_length(model_id) BETWEEN 1 AND 200),
 mode TEXT NOT NULL CHECK(mode IN ('direct','enhanced')),
 prompt TEXT NOT NULL CHECK(char_length(prompt) BETWEEN 1 AND 16000),
 response_text TEXT NOT NULL CHECK(char_length(response_text) <= 131072),
 tokens BIGINT CHECK(tokens >= 0),
 latency_ms BIGINT CHECK(latency_ms >= 0)
);
CREATE INDEX IF NOT EXISTS acx_inference_archives_created_idx ON acx_inference_archives(created_at DESC,id DESC);

-- Redacted cognitive observations: raw prompts, responses, credentials and document content are never stored.
CREATE TABLE IF NOT EXISTS acx_cognitive_observations (
 id UUID PRIMARY KEY, mode VARCHAR(12) NOT NULL CHECK(mode IN ('DIRECT','ENHANCED')),
 model_id TEXT NOT NULL CHECK(char_length(model_id) BETWEEN 1 AND 200),
 complexity_level VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN',
 verification_status VARCHAR(12) NOT NULL CHECK(verification_status IN ('PASSED','FAILED','REVIEW')),
 review_status VARCHAR(20) NOT NULL, escalation_status VARCHAR(20) NOT NULL,
 calls INTEGER NOT NULL CHECK(calls BETWEEN 0 AND 9), tokens BIGINT CHECK(tokens>=0),
 latency_ms BIGINT NOT NULL CHECK(latency_ms>=0), skill_ids TEXT NOT NULL DEFAULT '[]',
 knowledge_enabled BOOLEAN NOT NULL DEFAULT false, memory_enabled BOOLEAN NOT NULL DEFAULT false,
 reference_count INTEGER NOT NULL DEFAULT 0 CHECK(reference_count>=0), finding_codes TEXT NOT NULL DEFAULT '[]',
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS acx_cognitive_observations_created_idx ON acx_cognitive_observations(created_at DESC,id DESC);
CREATE TABLE IF NOT EXISTS acx_cognitive_feedback (
 observation_id UUID PRIMARY KEY REFERENCES acx_cognitive_observations(id) ON DELETE CASCADE,
 outcome VARCHAR(24) NOT NULL CHECK(outcome IN ('HELPFUL','NEEDS_IMPROVEMENT')),
 gap_type VARCHAR(24) NOT NULL CHECK(gap_type IN ('NONE','REASONING','KNOWLEDGE','SKILL','TOOL','MEMORY','PLANNING','VERIFICATION','ROUTING','OTHER')),
 note VARCHAR(500) NOT NULL DEFAULT '', created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS acx_evolution_proposals (
 id UUID PRIMARY KEY, revision INTEGER NOT NULL CHECK(revision>=1),
 state VARCHAR(12) NOT NULL CHECK(state IN ('DRAFT','APPROVED','REJECTED')),
 gap_type VARCHAR(24) NOT NULL CHECK(gap_type IN ('REASONING','KNOWLEDGE','SKILL','TOOL','MEMORY','PLANNING','VERIFICATION','ROUTING','OTHER')),
 title VARCHAR(120) NOT NULL, diagnosis VARCHAR(1200) NOT NULL,
 change_type VARCHAR(24) NOT NULL CHECK(change_type IN ('SKILL','KNOWLEDGE','MEMORY','WORKFLOW','ROUTING','VERIFICATION')),
 proposed_change VARCHAR(2400) NOT NULL, evaluation_plan VARCHAR(1600) NOT NULL,
 source_count INTEGER NOT NULL CHECK(source_count BETWEEN 1 AND 50), model_id TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), reviewed_at TIMESTAMPTZ, review_note VARCHAR(300) NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS acx_evolution_proposals_created_idx ON acx_evolution_proposals(created_at DESC,id DESC);


-- One current embedding per chunk; model identity includes an operator-controlled revision.
CREATE TABLE IF NOT EXISTS acx_context_vectors (
 item_id UUID NOT NULL,
 chunk_index INTEGER NOT NULL,
 model_fingerprint VARCHAR(64) NOT NULL CHECK(char_length(model_fingerprint)=64),
 dimensions INTEGER NOT NULL CHECK(dimensions BETWEEN 1 AND 4096),
 embedding BYTEA NOT NULL CHECK(octet_length(embedding)=dimensions*4),
 indexed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 PRIMARY KEY(item_id,chunk_index),
 FOREIGN KEY(item_id,chunk_index) REFERENCES acx_context_chunks(item_id,chunk_index) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS acx_context_vectors_model_idx ON acx_context_vectors(model_fingerprint,dimensions);

-- Retrieval benchmark snapshots. No credentials or document body are stored.
CREATE TABLE IF NOT EXISTS acx_retrieval_evaluations (
    id UUID PRIMARY KEY,
    query_text TEXT NOT NULL,
    knowledge BOOLEAN NOT NULL,
    memory BOOLEAN NOT NULL,
    compare_hybrid BOOLEAN NOT NULL,
    relevance_labels JSONB NOT NULL,
    result_json JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (char_length(query_text) BETWEEN 1 AND 16000),
    CHECK (knowledge OR memory),
    CHECK (jsonb_typeof(relevance_labels) = 'array'),
    CHECK (jsonb_typeof(result_json) = 'object')
);
CREATE INDEX IF NOT EXISTS acx_retrieval_evaluations_created_idx
    ON acx_retrieval_evaluations (created_at DESC, id DESC);

-- Request lifecycle metadata only: never persist headers, credentials, prompts or responses.
CREATE TABLE IF NOT EXISTS acx_request_traces (
    request_id UUID PRIMARY KEY,
    client_request_id UUID,
    operation VARCHAR(40) NOT NULL,
    state VARCHAR(16) NOT NULL DEFAULT 'RUNNING' CHECK(state IN ('RUNNING','RETURNED','INTERRUPTED')),
    http_status INTEGER CHECK(http_status BETWEEN 100 AND 599),
    elapsed_ms BIGINT CHECK(elapsed_ms >= 0),
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at TIMESTAMPTZ,
    CHECK ((state='RUNNING' AND finished_at IS NULL AND elapsed_ms IS NULL AND http_status IS NULL)
        OR (state<>'RUNNING' AND finished_at IS NOT NULL AND elapsed_ms IS NOT NULL AND http_status IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS acx_request_traces_recent_idx ON acx_request_traces(started_at DESC,request_id DESC);
CREATE INDEX IF NOT EXISTS acx_request_traces_client_idx ON acx_request_traces(client_request_id) WHERE client_request_id IS NOT NULL;

-- Durable opt-in duplicate execution guard, separate from disposable monitoring history.
CREATE TABLE IF NOT EXISTS acx_inference_claims (
    client_request_id UUID NOT NULL,
    operation VARCHAR(40) NOT NULL,
    request_id UUID NOT NULL,
    claimed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY(client_request_id,operation)
);

-- Local tool execution metadata only; no arguments, inputs or outputs.
CREATE TABLE IF NOT EXISTS acx_tool_runs (
    id UUID PRIMARY KEY,
    tool_id VARCHAR(64) NOT NULL,
    state VARCHAR(16) NOT NULL CHECK(state IN ('COMPLETED','FAILED')),
    http_status INTEGER NOT NULL CHECK(http_status BETWEEN 100 AND 599),
    elapsed_ms BIGINT NOT NULL CHECK(elapsed_ms >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS acx_tool_runs_recent_idx ON acx_tool_runs(created_at DESC,id DESC);

-- Immutable exact-answer dataset snapshots; batch provenance is retained independently of model settings.
CREATE TABLE IF NOT EXISTS acx_eval_datasets (
 id UUID PRIMARY KEY,
 title VARCHAR(120) NOT NULL,
 fingerprint VARCHAR(64) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS acx_eval_dataset_items (
 dataset_id UUID NOT NULL REFERENCES acx_eval_datasets(id) ON DELETE CASCADE,
 item_no INTEGER NOT NULL CHECK(item_no BETWEEN 1 AND 100),
 split TEXT NOT NULL CHECK(split IN ('DEV','HOLDOUT')),
 question TEXT NOT NULL,
 expected TEXT NOT NULL,
 PRIMARY KEY(dataset_id,item_no)
);
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS dataset_id UUID REFERENCES acx_eval_datasets(id);
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS dataset_fingerprint VARCHAR(64);
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS dataset_split TEXT CHECK(dataset_split IN ('DEV','HOLDOUT'));
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS dataset_offset INTEGER CHECK(dataset_offset>=0);
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS dataset_repeat INTEGER CHECK(dataset_repeat BETWEEN 1 AND 3);
CREATE INDEX IF NOT EXISTS acx_eval_batches_dataset_idx ON acx_eval_batches(dataset_id);

-- Repetition groups distinguish separate submissions of identical experimental settings.
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS dataset_group_id UUID;
CREATE UNIQUE INDEX IF NOT EXISTS acx_eval_batches_group_repeat_idx ON acx_eval_batches(dataset_group_id,dataset_repeat) WHERE dataset_group_id IS NOT NULL;

-- Immutable human review events; approval is for evidence only, never a deployment.
CREATE TABLE IF NOT EXISTS acx_eval_group_reviews (
 id UUID PRIMARY KEY,
 dataset_id UUID NOT NULL REFERENCES acx_eval_datasets(id),
 group_id UUID NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 decision TEXT NOT NULL CHECK(decision IN ('ACCEPT_EVIDENCE','REJECT_EVIDENCE')),
 note TEXT NOT NULL,
 snapshot JSONB NOT NULL CHECK(jsonb_typeof(snapshot)='object')
);
CREATE INDEX IF NOT EXISTS acx_eval_group_reviews_recent_idx ON acx_eval_group_reviews(dataset_id,group_id,created_at DESC,id DESC);

-- Versioned experimental output allocation; baseline remains the default.
CREATE TABLE IF NOT EXISTS acx_budget_policies (
 id UUID PRIMARY KEY,
 title VARCHAR(120) NOT NULL,
 low_tokens INTEGER NOT NULL CHECK(low_tokens BETWEEN 32 AND 2048),
 medium_tokens INTEGER NOT NULL CHECK(medium_tokens BETWEEN low_tokens AND 2048),
 high_tokens INTEGER NOT NULL CHECK(high_tokens BETWEEN medium_tokens AND 2048),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS acx_budget_policy_state (
 singleton INTEGER PRIMARY KEY CHECK(singleton=1),
 active_id UUID REFERENCES acx_budget_policies(id),
 revision INTEGER NOT NULL CHECK(revision>=1)
);
INSERT INTO acx_budget_policy_state(singleton,revision) VALUES(1,1) ON CONFLICT DO NOTHING;
CREATE TABLE IF NOT EXISTS acx_budget_policy_events (
 revision INTEGER PRIMARY KEY,
 previous_id UUID REFERENCES acx_budget_policies(id),
 active_id UUID REFERENCES acx_budget_policies(id),
 note VARCHAR(500) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS acx_budget_trial_runs (
 id UUID PRIMARY KEY,
 policy_id UUID NOT NULL REFERENCES acx_budget_policies(id),
 model_id TEXT NOT NULL,
 config_fingerprint VARCHAR(64) NOT NULL,
 protocol TEXT NOT NULL,
 question TEXT NOT NULL,
 expected TEXT NOT NULL,
 report JSONB NOT NULL CHECK(jsonb_typeof(report)='object'),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS acx_budget_trial_recent_idx ON acx_budget_trial_runs(policy_id,model_id,config_fingerprint,protocol,created_at DESC,id DESC);

-- Budget trials share the existing durable queue, with separate result provenance.
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS budget_policy_id UUID REFERENCES acx_budget_policies(id);
ALTER TABLE acx_eval_batch_items ADD COLUMN IF NOT EXISTS budget_trial_id UUID REFERENCES acx_budget_trial_runs(id);
CREATE UNIQUE INDEX IF NOT EXISTS acx_eval_batch_items_trial_idx ON acx_eval_batch_items(budget_trial_id) WHERE budget_trial_id IS NOT NULL;

-- Model/configuration-scoped supervised budget pilot; never a global promotion.
CREATE TABLE IF NOT EXISTS acx_budget_pilots (
 model_id TEXT PRIMARY KEY,
 policy_id UUID REFERENCES acx_budget_policies(id),
 fingerprint VARCHAR(64),
 revision INTEGER NOT NULL DEFAULT 1 CHECK(revision>=1),
 CHECK((policy_id IS NULL)=(fingerprint IS NULL))
);
CREATE TABLE IF NOT EXISTS acx_budget_pilot_events (
 model_id TEXT NOT NULL REFERENCES acx_budget_pilots(model_id),
 revision INTEGER NOT NULL,
 policy_id UUID REFERENCES acx_budget_policies(id),
 fingerprint VARCHAR(64),
 note VARCHAR(500) NOT NULL,
 evidence JSONB NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 PRIMARY KEY(model_id,revision)
);

-- Server-generated, bounded, immutable text deliverables.
CREATE TABLE IF NOT EXISTS acx_task_artifacts (
 task_id UUID PRIMARY KEY REFERENCES acx_tasks(id) ON DELETE CASCADE,
 step_no INTEGER NOT NULL,
 content BYTEA NOT NULL CHECK(octet_length(content) BETWEEN 1 AND 64000),
 sha256 CHAR(64) NOT NULL CHECK(sha256 ~ '^[a-f0-9]{64}$'),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 FOREIGN KEY(task_id,step_no) REFERENCES acx_task_steps(task_id,step_no) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS acx_task_artifacts_recent_idx ON acx_task_artifacts(created_at DESC,task_id DESC);

-- Durable remote execution suspension. This never expands the configured tool allowlist.
CREATE TABLE IF NOT EXISTS acx_mcp_runtime_policy (
 singleton INTEGER PRIMARY KEY CHECK(singleton=1),
 paused BOOLEAN NOT NULL,
 revision BIGINT NOT NULL CHECK(revision>=1)
);
INSERT INTO acx_mcp_runtime_policy(singleton,paused,revision) VALUES(1,FALSE,1) ON CONFLICT DO NOTHING;
CREATE TABLE IF NOT EXISTS acx_mcp_runtime_events (
 revision BIGINT PRIMARY KEY,
 paused BOOLEAN NOT NULL,
 note VARCHAR(200) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Durable task dispatch pause, independent of MCP and evaluation workers.
CREATE TABLE IF NOT EXISTS acx_task_dispatch_policy (
 singleton INTEGER PRIMARY KEY CHECK(singleton=1),
 paused BOOLEAN NOT NULL,
 revision BIGINT NOT NULL CHECK(revision>=1)
);
INSERT INTO acx_task_dispatch_policy(singleton,paused,revision) VALUES(1,FALSE,1) ON CONFLICT DO NOTHING;
CREATE TABLE IF NOT EXISTS acx_task_dispatch_events (
 revision BIGINT PRIMARY KEY,
 paused BOOLEAN NOT NULL,
 note VARCHAR(200) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS acx_budget_sweep_groups (
 id UUID PRIMARY KEY,
 dataset_id UUID NOT NULL REFERENCES acx_eval_datasets(id) ON DELETE CASCADE,
 model_id TEXT NOT NULL,
 fingerprint VARCHAR(64) NOT NULL,
 planned_batches INTEGER NOT NULL CHECK(planned_batches BETWEEN 2 AND 9),
 max_calls INTEGER NOT NULL CHECK(max_calls BETWEEN 4 AND 180),
 output_cap BIGINT NOT NULL CHECK(output_cap BETWEEN 1 AND 368640),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 started_at TIMESTAMPTZ
);
ALTER TABLE acx_eval_batches ADD COLUMN IF NOT EXISTS budget_sweep_id UUID REFERENCES acx_budget_sweep_groups(id);
CREATE INDEX IF NOT EXISTS acx_budget_sweep_groups_dataset_idx ON acx_budget_sweep_groups(dataset_id,created_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS acx_eval_batches_sweep_idx ON acx_eval_batches(budget_sweep_id);

-- Evaluation dispatch safety gate, independent of task and MCP.
CREATE TABLE IF NOT EXISTS acx_eval_dispatch_policy (
 singleton INTEGER PRIMARY KEY CHECK(singleton=1),
 paused BOOLEAN NOT NULL,
 revision BIGINT NOT NULL CHECK(revision>=1)
);
INSERT INTO acx_eval_dispatch_policy(singleton,paused,revision) VALUES(1,FALSE,1) ON CONFLICT DO NOTHING;
CREATE TABLE IF NOT EXISTS acx_eval_dispatch_events (
 revision BIGINT PRIMARY KEY,
 paused BOOLEAN NOT NULL,
 note VARCHAR(200) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Download journal stores intent before upstream I/O, and terminal evidence afterwards.
CREATE TABLE IF NOT EXISTS acx_ollama_pulls (
 id UUID PRIMARY KEY,
 owner UUID NOT NULL,
 model VARCHAR(120) NOT NULL,
 state VARCHAR(12) NOT NULL CHECK(state IN ('QUEUED','SUCCEEDED','FAILED')),
 error VARCHAR(500),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS acx_ollama_pulls_recent_idx ON acx_ollama_pulls(created_at DESC,id DESC);

-- Isolated exact-answer skill trials; the original proposal and evidence are retained.
CREATE TABLE IF NOT EXISTS acx_evolution_skill_trials (
 proposal_id UUID PRIMARY KEY REFERENCES acx_evolution_proposals(id),
 dataset_id UUID NOT NULL, dataset_fingerprint VARCHAR(64) NOT NULL,
 model_id TEXT NOT NULL, config_fingerprint VARCHAR(64) NOT NULL,
 state TEXT NOT NULL CHECK(state IN ('RUNNING','ELIGIBLE','NOT_ELIGIBLE','INTERRUPTED','PROMOTED','ROLLED_BACK')),
 baseline_pass INTEGER, candidate_pass INTEGER, wins INTEGER, losses INTEGER, invalid INTEGER,
 baseline_tokens BIGINT, candidate_tokens BIGINT, skill_id VARCHAR(63),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), finished_at TIMESTAMPTZ
);
CREATE TABLE IF NOT EXISTS acx_evolution_skill_trial_items (
 proposal_id UUID NOT NULL REFERENCES acx_evolution_skill_trials(proposal_id),
 item_no INTEGER NOT NULL, baseline_valid BOOLEAN NOT NULL, candidate_valid BOOLEAN NOT NULL,
 baseline_pass BOOLEAN NOT NULL, candidate_pass BOOLEAN NOT NULL,
 baseline_tokens BIGINT, candidate_tokens BIGINT, PRIMARY KEY(proposal_id,item_no)
);
