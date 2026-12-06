#!/usr/bin/env bash
set -Eeuo pipefail
# Report only source line and exit code, never commands or credentials.
trap 'printf "CI smoke failed at line %s (exit %s)\n" "$LINENO" "$?" >&2' ERR
# CI-only ephemeral project. Never run this cleanup against an existing deployment.
if [[ "${GITHUB_ACTIONS:-}" != "true" || -z "${GITHUB_RUN_ID:-}" ]]; then
  echo "This destructive fixture cleanup is restricted to GitHub Actions." >&2
  exit 1
fi
export COMPOSE_PROJECT_NAME="acx-ci-smoke-${GITHUB_RUN_ID}"
override="$(mktemp)"
cat > "$override" <<'YAML'
services:
  acx:
    image: acx-platform:ci
YAML
compose=(docker compose -f docker-compose.yml -f "$override")
cleanup(){
  "${compose[@]}" logs --no-color > container-runtime.log 2>&1 || true
  "${compose[@]}" down -v --remove-orphans || true
  rm -f "$override"
}
trap cleanup EXIT
"${compose[@]}" up -d --wait --wait-timeout 90 postgres
# Exercise the real application and database without downloading a model or requiring a provider key.
"${compose[@]}" up -d --no-deps --no-build acx
base=http://127.0.0.1:18790
admin=$(sed -n 's/^ACX_ADMIN_KEY=//p' .env)
[[ -n "$admin" ]]
auth=(-H "X-ACX-Key: $admin")
ready=false
for i in $(seq 1 60); do
  if curl -fsS --max-time 3 "$base/api/v1/models" "${auth[@]}" > /tmp/acx-ci-models.json; then
    ready=true; break
  fi
  sleep 2
done
[[ "$ready" == true ]]
jq -e 'type == "array" and length == 0' /tmp/acx-ci-models.json
# Ensure the capability comparison enforces authentication and explicit consent before dispatch.
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/capability-comparison" -H 'Content-Type: application/json' -d '{}')" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/capability-comparison" "${auth[@]}" -H 'Content-Type: application/json' -d '{"modelId":"local","question":"test","maxOutputTokens":256,"confirmed":false}')" == 400 ]]
# Ensure the production application registers exactly one enhanced-chat route.
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/acx/chat" "${auth[@]}" -H 'Content-Type: application/json' -d '{"modelId":"local","message":""}')" == 400 ]]
monitor=$(sed -n 's/^ACX_MONITOR_KEY=//p' .env)
[[ -n "$monitor" && "$monitor" != "$admin" ]]
mon=(-H "X-ACX-Key: $monitor")
curl -fsS --max-time 10 "$base/api/v1/security/access-overview" "${auth[@]}" | jq -e '.monitoringConfigured==true and (.monitoringPaths|length==9)'
curl -fsS --max-time 10 "$base/api/v1/tasks/queue-summary" "${mon[@]}" | jq -e '.total==0'
curl -fsS --max-time 10 "$base/api/v1/model-runtime" "${mon[@]}" | jq -e '.concurrencyLimit>0'
curl -fsS --max-time 10 "$base/api/v1/model-runtime/local" "${mon[@]}" | jq -e '.concurrencyLimit>0 and .activeRequests==0 and .inferenceSlots==0 and .maintenanceSlots==0 and .maintenanceActive==false'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/model-runtime/performance")" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/model-runtime/performance" "${mon[@]}")" == 403 ]]
curl -fsS --max-time 10 "$base/api/v1/model-runtime/performance" "${auth[@]}" | jq -e '.capacityPerGroup==128 and (.groups|length)==4 and all(.groups[];.count==0 and .p95Ms==null and .throughputSamples==0 and .outputTokensPerSecond==null and .firstTextSamples==0 and .firstTextP95Ms==null)'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/residency")" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/models/details?model=test")" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/models/details?model=test" "${mon[@]}")" == 403 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/models/details?model=.." "${auth[@]}")" == 400 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/pulls/active")" == 401 ]]
curl -fsS --max-time 10 "$base/api/v1/ollama/pulls/active" "${auth[@]}" | jq -e 'has("job") and .job==null'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/pulls")" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/pulls" "${mon[@]}")" == 403 ]]
curl -fsS --max-time 10 "$base/api/v1/ollama/pulls" "${auth[@]}" | jq -e 'type=="array" and length==0'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/residency/release" -H 'Content-Type: application/json' -d '{"model":"test","confirmed":true}')" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/residency/release" "${auth[@]}" -H 'Content-Type: application/json' -d '{"model":"test","confirmed":false}')" == 400 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/residency/release" "${mon[@]}" -H 'Content-Type: application/json' -d '{"model":"test","confirmed":true}')" == 403 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/models/delete" "${auth[@]}" -H 'Content-Type: application/json' -d '{"model":""}')" == 400 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/models/register" -H 'Content-Type: application/json' -d '{"model":"test"}')" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/models/register" "${mon[@]}" -H 'Content-Type: application/json' -d '{"model":"test"}')" == 403 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/ollama/models/register" "${auth[@]}" -H 'Content-Type: application/json' -d '{"model":".."}')" == 400 ]]
curl -fsS --max-time 10 "$base/api/v1/ollama/residency" "${auth[@]}" | jq -e '(.available|type)=="boolean" and (.models|type)=="array" and (.asOf|type)=="string" and (if .available then true else .models==[] end)'
for path in /api/v1/models /api/v1/tasks /api/v1/context /api/v1/tasks/dispatch-policy /api/v1/security/access-overview /api/v1/request-traces /api/v1/cognitive-evolution/overview /v1/models; do
  [[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base$path" "${mon[@]}")" == 403 ]]
done
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/chat" "${mon[@]}" -H 'Content-Type: application/json' -d '{}')" == 403 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tasks/queue-summary" "${mon[@]}" -X POST)" == 403 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tools/history/summary")" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tools/history/summary?hours=0" "${auth[@]}")" == 400 ]]
curl -fsS --max-time 10 "$base/api/v1/tools/history/summary" "${auth[@]}" | jq -e '.hours==24 and (.buckets|length==2) and ([.buckets[].total]|add==0)'
curl -fsS --max-time 10 "$base/api/v1/tools/decimal-calculator/execute" "${auth[@]}" -H 'Content-Type: application/json' -d '{"operation":"ADD","left":"1","right":"2"}' | jq -e '.result.value=="3"'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tools/decimal-calculator/execute" "${auth[@]}" -H 'Content-Type: application/json' -d '{"operation":"DIVIDE","left":"1","right":"0"}')" == 400 ]]
curl -fsS --max-time 10 "$base/api/v1/tools/history/summary?hours=168" "${auth[@]}" | jq -e '.hours==168 and any(.buckets[]; .kind=="LOCAL" and .total==2 and .completed==1 and .failed==1 and .p95Ms>=0) and any(.buckets[]; .kind=="MCP" and .total==0 and .p95Ms==null)'
curl -fsS --max-time 10 "$base/" | grep -q 'ACX'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/mcp/runtime-policy")" == 401 ]]
curl -fsS --max-time 10 "$base/api/v1/mcp/runtime-policy" "${auth[@]}" | jq -e '.paused==false and .revision==1'
curl -fsS --max-time 10 "$base/api/v1/mcp/runtime-policy" "${auth[@]}" -H 'Content-Type: application/json' -d '{"paused":true,"expectedRevision":1,"confirmed":true,"note":"CI pause"}' | jq -e '.paused==true and .revision==2'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/mcp/execute" "${auth[@]}" -H 'Content-Type: application/json' -d '{"name":"fixture","arguments":{},"confirmed":true}')" == 423 ]]
curl -fsS --max-time 10 "$base/api/v1/mcp/status" "${auth[@]}" | jq -e '.runtimePaused==true and .executionEnabled==false'
curl -fsS --max-time 10 "$base/api/v1/mcp/runtime-policy" "${auth[@]}" -H 'Content-Type: application/json' -d '{"paused":false,"expectedRevision":2,"confirmed":true,"note":"CI resume"}' | jq -e '.paused==false and .revision==3'
curl -fsS --max-time 10 "$base/api/v1/mcp/runtime-policy/history" "${auth[@]}" | jq -e 'length==2 and .[0].revision==3'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/models")" == 401 ]]
curl -fsS --max-time 10 "$base/api/v1/model-evaluation-evidence" "${auth[@]}" | jq -e 'type == "array" and length == 0'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluations/equal-budget" "${auth[@]}" -H 'Content-Type: application/json' -d '{"modelId":"missing","question":"q","expected":"a","totalOutputBudget":128,"consent":false}')" == 400 ]]
curl -fsS --max-time 10 "$base/api/v1/evaluations/equal-budget" "${auth[@]}" | jq -e 'type == "array" and length == 0'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluations/equal-budget")" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluations/equal-budget/00000000-0000-0000-0000-000000000000" "${auth[@]}")" == 404 ]]
dataset=$(curl -fsS --max-time 10 "$base/api/v1/evaluation-datasets" "${auth[@]}" -H 'Content-Type: application/json' -d '{"title":"CI dataset","items":[{"split":"DEV","question":"1+1","expected":"2"},{"split":"HOLDOUT","question":"2+3","expected":"5"}]}' | jq -er '.id')
curl -fsS --max-time 10 "$base/api/v1/evaluation-datasets" "${auth[@]}" | jq -e --arg id "$dataset" 'any(.[]; .id == $id and .devCount == 1 and .holdoutCount == 1 and (has("expected")|not))'
curl -fsS --max-time 10 "$base/api/v1/evaluation-datasets/$dataset/groups" "${auth[@]}" | jq -e 'type == "array" and length == 0'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluation-datasets/$dataset/groups/00000000-0000-0000-0000-000000000000" "${auth[@]}")" == 404 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluation-datasets/$dataset/budget-batch" "${auth[@]}" -H 'Content-Type: application/json' -d '{"modelId":"local","split":"HOLDOUT","offset":0,"count":1}')" == 400 ]]
curl -fsS --max-time 10 "$base/api/v1/evaluation-datasets/$dataset/budget-batches" "${auth[@]}" | jq -e 'type == "array" and length == 0'
curl -fsS --max-time 10 "$base/api/v1/evaluation-datasets/$dataset/budget-recommendations?modelId=fixture&fingerprint=$(printf '%064d' 0)&offset=0&count=1" "${auth[@]}" | jq -e '.repeatSummaries==[] and .repeatPareto==[] and .truncated==false'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluation-datasets/$dataset/budget-sweep" "${auth[@]}" -H 'Content-Type: application/json' -d '{"policyIds":[],"modelId":"local","offset":0,"count":1}')" == 400 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluation-datasets/$dataset/budget-sweep/preview" "${auth[@]}" -H 'Content-Type: application/json' -d '{"policyIds":[],"modelId":"local","offset":0,"count":1}')" == 400 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluation-datasets/$dataset/budget-sweep/start" "${auth[@]}" -H 'Content-Type: application/json' -d '{"batchIds":[],"expectedCalls":0,"expectedOutputCap":0,"confirmed":false}')" == 400 ]]
curl -fsS --max-time 10 "$base/api/v1/evaluation-datasets/$dataset/budget-sweeps" "${auth[@]}" | jq -e '.==[]'
curl -fsS --max-time 10 "$base/api/v1/evaluation-datasets/$dataset/delete" "${auth[@]}" -H 'Content-Type: application/json' -d '{}' | jq -e '.deleted == true'
curl -fsS --max-time 10 "$base/api/v1/budget-policies/current" "${auth[@]}" | jq -e '.activeId == null and .revision == 1'
curl -fsS --max-time 10 "$base/api/v1/budget-policies/pilot?modelId=local" "${auth[@]}" | jq -e '.policyId == null and .revision == 1'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/budget-policies/pilot" "${auth[@]}" -H 'Content-Type: application/json' -d '{"modelId":"local","expectedRevision":1,"datasetId":"00000000-0000-0000-0000-000000000000","consent":false,"note":"CI"}')" == 400 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/budget-policies/activate" "${auth[@]}" -H 'Content-Type: application/json' -d '{"targetId":"00000000-0000-0000-0000-000000000000","expectedRevision":1,"experimentalConsent":false,"note":"CI"}')" == 400 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/budget-policies/trial" "${auth[@]}" -H 'Content-Type: application/json' -d '{"policyId":"00000000-0000-0000-0000-000000000000","modelId":"local","question":"q","expected":"a","consent":false}')" == 400 ]]
curl -fsS --max-time 10 "$base/api/v1/budget-policies/trials?policyId=00000000-0000-0000-0000-000000000000" "${auth[@]}" | jq -e 'type == "array" and length == 0'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/budget-policies/trials/00000000-0000-0000-0000-000000000000" "${auth[@]}")" == 404 ]]
# The public route reaches the Python StateGraph with no external provider or model credentials.
graph_request='{"modelId":"acx-auto","message":"2+3","maxOutputTokens":128,"skillIds":[],"useKnowledge":false,"useMemory":false,"review":false,"adaptiveReflection":false,"contextSharingConfirmed":false,"allowEscalation":false,"retrievalStrategy":"LOCAL","routingStrategy":"LOCAL_FIRST","embeddingConsent":false,"history":[]}'
if ! graph_reply=$(curl --fail-with-body -sS --max-time 10 "$base/api/v1/acx/chat" "${auth[@]}" -H 'Content-Type: application/json' -d "$graph_request"); then
  printf '%s\n' "$graph_reply" >&2
  exit 1
fi
jq -e '.content=="5" and .calls==0 and (.stages | index("LangGraph: CALCULATE") != null)' <<< "$graph_reply"
echo "ACX LangGraph public API smoke passed (zero model calls)"

# Seed a finished legacy task in the disposable fixture only; no provider call or claimed model output.
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tasks/queue-summary")" == 401 ]]
curl -fsS --max-time 10 "$base/api/v1/tasks/queue-summary" "${auth[@]}" | jq -e '.total==0 and .activeNodes==0 and .expiredNodes==0 and .nodeLimit==2'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tasks" "${auth[@]}" -H 'Content-Type: application/json' -d '{"title":"bad budget","goal":"test","modelId":"fixture","maxCalls":4,"nodeOutputTokens":256}')" == 400 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tasks/dispatch-policy")" == 401 ]]
curl -fsS --max-time 10 "$base/api/v1/tasks/dispatch-policy" "${auth[@]}" | jq -e '.paused==false and .revision==1'
curl -fsS --max-time 10 "$base/api/v1/tasks/dispatch-policy" "${auth[@]}" -H 'Content-Type: application/json' -d '{"paused":true,"expectedRevision":1,"confirmed":true,"note":"CI maintenance"}' | jq -e '.paused==true and .revision==2'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tasks/dispatch-policy" "${auth[@]}" -H 'Content-Type: application/json' -d '{"paused":false,"expectedRevision":1,"confirmed":true,"note":"stale"}')" == 409 ]]
curl -fsS --max-time 10 "$base/api/v1/tasks/dispatch-policy" "${auth[@]}" -H 'Content-Type: application/json' -d '{"paused":false,"expectedRevision":2,"confirmed":true,"note":"CI resume"}' | jq -e '.paused==false and .revision==3'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluation-batches/dispatch-policy")" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluation-batches/dispatch-policy" "${mon[@]}")" == 403 ]]
curl -fsS --max-time 10 "$base/api/v1/evaluation-batches/dispatch-policy" "${auth[@]}" | jq -e '.paused==false and .revision==1'
curl -fsS --max-time 10 "$base/api/v1/evaluation-batches/dispatch-policy" "${auth[@]}" -H 'Content-Type: application/json' -d '{"paused":true,"expectedRevision":1,"confirmed":true,"note":"CI eval pause"}' | jq -e '.paused==true and .revision==2'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/evaluation-batches/dispatch-policy" "${auth[@]}" -H 'Content-Type: application/json' -d '{"paused":false,"expectedRevision":1,"confirmed":true,"note":"stale"}')" == 409 ]]
curl -fsS --max-time 10 "$base/api/v1/evaluation-batches/dispatch-policy" "${auth[@]}" -H 'Content-Type: application/json' -d '{"paused":false,"expectedRevision":2,"confirmed":true,"note":"CI eval resume"}' | jq -e '.paused==false and .revision==3'
artifact_task=00000000-0000-0000-0000-000000000042
"${compose[@]}" exec -T postgres psql -v ON_ERROR_STOP=1 -U acx -d acx <<'SQL'
INSERT INTO acx_tasks(id,title,goal,model_id,model_name,state,expected,calls,tokens)
VALUES ('00000000-0000-0000-0000-000000000042','CI artifact fixture','Synthetic delivery fixture','fixture','fixture','COMPLETED','CI artifact content',3,0);
INSERT INTO acx_task_steps(task_id,step_no,instruction,dependencies,state,output)
VALUES ('00000000-0000-0000-0000-000000000042',1,'fixture','','DONE','analysis'),
       ('00000000-0000-0000-0000-000000000042',2,'fixture','1','DONE','CI artifact content');
SQL
curl -fsS --max-time 10 "$base/api/v1/tasks/queue-summary" "${auth[@]}" | jq -e '.total==1 and .completed==1 and .activeNodes==0 and .expiredNodes==0'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tasks/$artifact_task/artifact/download")" == 401 ]]
artifact_sha=$(printf 'CI artifact content' | sha256sum | cut -d' ' -f1)
curl -fsS --max-time 10 "$base/api/v1/tasks/$artifact_task/artifact" "${auth[@]}" -H 'Content-Type: application/json' -d '{}' | jq -e --arg sha "$artifact_sha" '.sha256 == $sha and .bytes == 19'
curl -fsS --max-time 10 "$base/api/v1/tasks/$artifact_task/artifact/download" "${auth[@]}" | cmp - <(printf 'CI artifact content')
curl -fsS --max-time 10 "$base/api/v1/tasks/artifacts?search=CI%20artifact" "${auth[@]}" | jq -e '.items|length==1'
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tasks/artifacts")" == 401 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tasks/artifacts?page=-1" "${auth[@]}")" == 400 ]]
word_sha=$(curl -fsS --max-time 10 "$base/api/v1/tasks/$artifact_task/artifact/variant?format=DOCX" "${auth[@]}" | jq -er '.sha256')
[[ "$(curl -fsS --max-time 10 "$base/api/v1/tasks/$artifact_task/artifact/download?format=DOCX" "${auth[@]}" | sha256sum | cut -d' ' -f1)" == "$word_sha" ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/tasks/$artifact_task/artifact/download?format=HTML" "${auth[@]}")" == 400 ]]
excel_sha=$(curl -fsS --max-time 10 "$base/api/v1/tasks/$artifact_task/artifact/variant?format=XLSX" "${auth[@]}" | jq -er '.sha256')
[[ "$(curl -fsS --max-time 10 "$base/api/v1/tasks/$artifact_task/artifact/download?format=XLSX" "${auth[@]}" | sha256sum | cut -d' ' -f1)" == "$excel_sha" ]]
for format in MD ZIP PPTX PDF; do
  derived_sha=$(curl -fsS --max-time 10 "$base/api/v1/tasks/$artifact_task/artifact/variant?format=$format" "${auth[@]}" | jq -er '.sha256')
  [[ "$(curl -fsS --max-time 10 "$base/api/v1/tasks/$artifact_task/artifact/download?format=$format" "${auth[@]}" | sha256sum | cut -d' ' -f1)" == "$derived_sha" ]]
done
memory='{"kind":"MEMORY","title":"CI fixture","source":"CI only","content":"ACX CI persistence fixture"}'
id=$(curl -fsS --max-time 10 "$base/api/v1/context" "${auth[@]}" -H 'Content-Type: application/json' -d "$memory" | jq -er '.id')
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/context" "${auth[@]}" -H 'Content-Type: application/json' -d "$memory")" == 409 ]]
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/context/memory-extraction" "${auth[@]}" -H 'Content-Type: application/json' -d '{"modelId":"missing","text":"fixture","consent":false}')" == 400 ]]
review='{"title":"CI fixture","content":"ACX CI persistence fixture"}'
curl -fsS --max-time 10 "$base/api/v1/context/memory-review" "${auth[@]}" -H 'Content-Type: application/json' -d "$review" | jq -e --arg id "$id" '.matches[0].id == $id and .matches[0].reason == "EXACT_BODY" and .matching == 1'
edit='{"title":"CI fixture","source":"CI only","content":"Updated CI fixture","revision":1}'
curl -fsS --max-time 10 "$base/api/v1/context/$id/update" "${auth[@]}" -H 'Content-Type: application/json' -d "$edit" | jq -e '.revision == 2'
curl -fsS --max-time 10 "$base/api/v1/context/$id/revisions" "${auth[@]}" | jq -e 'length == 1 and .[0].revision == 1'
curl -fsS --max-time 10 "$base/api/v1/context/$id/restore" "${auth[@]}" -H 'Content-Type: application/json' -d '{"targetRevision":1,"expectedRevision":2}' | jq -e '.revision == 3 and .content == "ACX CI persistence fixture"'
curl -fsS --max-time 10 "$base/api/v1/context/$id/lifecycle" "${auth[@]}" | jq -e '.status == "ACTIVE" and .revision == 1'
curl -fsS --max-time 10 "$base/api/v1/context/$id/lifecycle" "${auth[@]}" -H 'Content-Type: application/json' -d '{"enabled":false,"expectedRevision":1}' | jq -e '.status == "DISABLED"'
curl -fsS --max-time 10 "$base/api/v1/context/search" "${auth[@]}" -H 'Content-Type: application/json' -d '{"query":"ACX CI persistence fixture","knowledge":false,"memory":true}' | jq -e 'length == 0'
curl -fsS --max-time 10 "$base/api/v1/context/$id/lifecycle" "${auth[@]}" -H 'Content-Type: application/json' -d '{"enabled":true,"ttlDays":0,"expectedRevision":2}' | jq -e '.status == "ACTIVE"'
# Isolated restore rehearsal: restore a verified archive into a NEW database only.
[[ "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/storage/overview")" == 401 ]]
curl -fsS --max-time 10 "$base/api/v1/storage/overview" "${auth[@]}" | jq -e '.databaseBytes>0 and (.groups|length==4)'
backup_tmp="$(mktemp -d)"
COMPOSE_FILE="docker-compose.yml:$override" pwsh -NoProfile -File backup.ps1 -OutputDirectory "$backup_tmp"
archive="$(find "$backup_tmp" -name acx.dump -type f)"
[[ -f "$archive" ]]
(cd "$(dirname "$archive")" && sha256sum -c manifest-sha256.txt)
"${compose[@]}" exec -T postgres createdb -U acx acx_ci_restore
"${compose[@]}" cp "$archive" postgres:/tmp/acx-ci-restore.dump
"${compose[@]}" exec -T postgres pg_restore -U acx -d acx_ci_restore --exit-on-error --no-owner --no-privileges /tmp/acx-ci-restore.dump
restored=$("${compose[@]}" exec -T postgres psql -U acx -d acx_ci_restore -At -v ON_ERROR_STOP=1 -c "SELECT convert_from(content,'UTF8') FROM acx_task_artifacts WHERE task_id='$artifact_task'")
[[ "$restored" == "CI artifact content" ]]
"${compose[@]}" exec -T postgres psql -U acx -d acx_ci_restore -At -v ON_ERROR_STOP=1 -c "SELECT revision FROM acx_task_dispatch_policy" | grep -qx 3
"${compose[@]}" exec -T postgres dropdb -U acx acx_ci_restore
"${compose[@]}" exec -T postgres rm -f /tmp/acx-ci-restore.dump
rm -rf "$backup_tmp"
"${compose[@]}" restart acx
ready=false
for i in $(seq 1 60); do
  if curl -fsS --max-time 3 "$base/api/v1/context/$id" "${auth[@]}" | jq -e '.revision == 3 and .content == "ACX CI persistence fixture"' >/dev/null; then
    ready=true; break
  fi
  sleep 2
done
[[ "$ready" == true ]]
curl -fsS --max-time 10 "$base/api/v1/tasks/$artifact_task/artifact/download" "${auth[@]}" | cmp - <(printf 'CI artifact content')
echo "ACX container runtime smoke test passed: authenticated startup, no-key configuration, memory duplicate guard and restart persistence."
ACX_SMOKE_BASE="$base" ACX_SMOKE_ADMIN_KEY="$admin" python3 scripts/ci-browser-smoke.py
