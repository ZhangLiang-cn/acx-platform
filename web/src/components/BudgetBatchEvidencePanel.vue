<script setup lang="ts">
import {ref,computed,onUnmounted} from 'vue'
import type {BudgetBatchEvidence,BudgetRecommendations,BudgetDatasetAccess} from '../evaluation-dataset'
import type {BudgetPolicy} from '../budget-policy'
const props=defineProps<{datasetId:string,busy:boolean,policies:BudgetPolicy[],access:BudgetDatasetAccess}>()
const rows=ref<BudgetBatchEvidence[]|null>(null),recommend=ref<BudgetRecommendations|null>(null),busyLocal=ref(false),issue=ref(''),scope=ref('')
let generation=0
onUnmounted(()=>generation++)
const labels=computed(()=>new Map(props.policies.map(p=>[p.id,p.title])))
const metric=(n:number|null)=>n==null?'—':n.toFixed(1)
async function work(fn:(ticket:number)=>Promise<void>){if(props.busy||busyLocal.value)return;const t=++generation;busyLocal.value=true;issue.value='';try{await fn(t)}catch(e){if(t===generation)issue.value=e instanceof Error?e.message:'读取证据失败'}finally{if(t===generation)busyLocal.value=false}}
function load(){return work(async t=>{const data=await props.access.reports(props.datasetId);if(t===generation){rows.value=data;recommend.value=null;scope.value=''}})}
function compare(r:BudgetBatchEvidence){return work(async t=>{const data=await props.access.recommend(props.datasetId,r.modelId,r.fingerprint,r.offset,r.planned);if(t===generation){recommend.value=data;scope.value=r.modelId+' / '+r.fingerprint.slice(0,12)+' / '+r.offset+'+'+r.planned}})}
</script>
<template>
<section class="budget-evidence">
 <div class="section-head"><div><h3>预算专项证据与候选筛选</h3><p>开发集候选比较与留出集验证分离，不自动改变活动策略。</p></div><button type="button" class="secondary" :disabled="busy||busyLocal" @click="load">读取专项证据</button></div>
 <p v-if="issue" role="alert" class="error">{{issue}}</p>
 <p class="info">留出集门槛：至少10题、全部完成且有效、Token 全部已知、基线至少一题通过、候选无基线成功题退化、实测总 Token 至少降低5%。仅为初版描述性门槛。</p>
 <p v-if="rows?.length===0">暂无专项批次。</p>
 <div v-if="rows?.length" class="table-wrap"><table><thead><tr><th>候选版本 / 范围</th><th>覆盖</th><th>通过题数</th><th>平均 Token</th><th>证据状态</th><th>操作</th></tr></thead><tbody>
 <tr v-for="r in rows" :key="r.batchId"><td><strong>{{labels.get(r.policyId)||r.policyId.slice(0,8)}}</strong><small>{{r.modelId}} · {{r.split}} · {{r.offset}}+{{r.planned}}</small></td><td>{{r.valid}} / {{r.planned}}<small>用量 {{r.knownTokens}}</small></td><td>{{r.baselinePass}} → {{r.candidatePass}}<small>退化 {{r.regressions}}</small></td><td>{{metric(r.meanBaselineTokens)}} → {{metric(r.meanCandidateTokens)}}</td><td>{{r.split==='HOLDOUT'?(r.holdoutReady?'满足留出集门槛':'证据不足'):(r.complete?'开发集已完成':'未完成')}}</td><td><button v-if="r.split==='DEV'" type="button" class="secondary" :disabled="busy||busyLocal||!r.fingerprint" @click="compare(r)">比较候选</button></td></tr>
 </tbody></table></div>
 <div v-if="recommend" class="pareto"><h4>开发集 Pareto 非支配候选</h4><p>{{scope}} · {{recommend.candidates.length}} 个有效批次 · {{recommend.pareto.length}} 个非支配批次。{{recommend.truncated?'仅使用最近100批。':''}}</p><p v-if="!recommend.pareto.length">当前证据不足。</p><article v-for="r in recommend.pareto" :key="r.batchId"><strong>{{labels.get(r.policyId)||r.policyId}}</strong><small>通过 {{r.candidatePass}} / {{r.planned}} · 平均 {{metric(r.meanCandidateTokens)}} Token · 批次 {{r.batchId}}</small></article><p>筛选只使用同模型配置、同开发集题目范围。结果仍需独立留出集验证，不能证明硬件或账单节省。</p></div>
</section>
</template>
<style scoped>
.budget-evidence{margin-top:16px;border:1px solid #dce5f0;border-radius:8px;padding:14px;background:#f7f9fc}.table-wrap{overflow-x:auto}.table-wrap table{border-collapse:collapse;width:100%;font-size:12px;text-align:left;white-space:nowrap}.table-wrap th,.table-wrap td{padding:9px;border-bottom:1px solid #dce5f0}.table-wrap small,.pareto small{display:block;color:#65758b;margin-top:4px}.pareto{padding:12px;background:white;border-radius:8px;margin-top:12px}.pareto article{border-bottom:1px solid #dce5f0;padding:10px 0;overflow-wrap:anywhere}
</style>
