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
 calls INTEGER NOT NULL CHECK (calls BETWEEN 1 AND 2),
 tokens BIGINT,
 latency_ms BIGINT NOT NULL,
 error_code TEXT,
 PRIMARY KEY(run_id,mode)
);
CREATE INDEX IF NOT EXISTS acx_eval_runs_created_idx ON acx_eval_runs(created_at DESC);
