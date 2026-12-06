<script setup lang="ts">
import {ref,computed,onUnmounted} from 'vue'
import type {BudgetBatchEvidence,BudgetRecommendations,BudgetDatasetAccess} from '../evaluation-dataset'
import type {BudgetPolicy} from '../budget-policy'
import {validBudgetEfficiency} from '../budget-efficiency.mjs'
import BudgetPairDiagnostics from './BudgetPairDiagnostics.vue'
import {validRepeatRecommendation} from '../budget-repeat-validation.mjs'
const props=defineProps<{datasetId:string,busy:boolean,policies:BudgetPolicy[],access:BudgetDatasetAccess}>()
const rows=ref<BudgetBatchEvidence[]|null>(null),recommend=ref<BudgetRecommendations|null>(null),busyLocal=ref(false),issue=ref(''),scope=ref('')
let generation=0
onUnmounted(()=>generation++)
const labels=computed(()=>new Map(props.policies.map(p=>[p.id,p.title])))
const metric=(n:number|null)=>n==null?'—':n.toFixed(1)
const gateLabels:Record<string,string>={HOLDOUT:'独立留出集',MIN_QUESTIONS:'完整10题范围',COMPLETE:'批次全部有效完成',KNOWN_USAGE:'Token 全量已知',BASELINE_PASS:'基线至少一题通过',NO_REGRESSION:'无基线成功题退化',TOKEN_SAVINGS:'实际 Token 节省至少5%'}
const selectedGate=ref<string|null>(null)
const selectedReport=computed(()=>rows.value?.find(r=>r.batchId===selectedGate.value))
const efficiency=computed(()=>{const row=selectedReport.value;return row&&validBudgetEfficiency(row)?row.diagnostics.efficiency:null})
const exclusionLabels:Record<string,string>={incomplete:'未完整结束',missingUsage:'用量缺失',regression:'出现退化',noSuccess:'无成功题',invalidMetrics:'指标异常'}
const repeatFrontIds=computed(()=>new Set(recommend.value?.repeatPareto.map(r=>r.policyId)||[]))
async function work(fn:(ticket:number)=>Promise<void>){if(props.busy||busyLocal.value)return;const t=++generation;busyLocal.value=true;issue.value='';try{await fn(t)}catch(e){if(t===generation)issue.value=e instanceof Error?e.message:'读取证据失败'}finally{if(t===generation)busyLocal.value=false}}
function load(){return work(async t=>{const data=await props.access.reports(props.datasetId);if(t===generation){rows.value=data;recommend.value=null;scope.value='';selectedGate.value=null}})}
function compare(r:BudgetBatchEvidence){return work(async t=>{
 recommend.value=null;scope.value=''
 const data=await props.access.recommend(props.datasetId,r.modelId,r.fingerprint,r.offset,r.planned)
 if(!validRepeatRecommendation(data,r.planned))throw Error('重复实验响应不完整或计数不一致，请检查服务端版本')
 if(t===generation){recommend.value=data;scope.value=r.modelId+' / '+r.fingerprint.slice(0,12)+' / '+r.offset+'+'+r.planned}
})}
</script>
<template>
<section class="budget-evidence">
 <div class="section-head"><div><h3>预算专项证据与候选筛选</h3><p>开发集候选比较与留出集验证分离，不自动改变活动策略。</p></div><button type="button" class="secondary" :disabled="busy||busyLocal" @click="load">读取专项证据</button></div>
 <p v-if="issue" role="alert" class="error">{{issue}}</p>
 <p class="info">留出集门槛：至少10题、全部完成且有效、Token 全部已知、基线至少一题通过、候选无基线成功题退化、实测总 Token 至少降低5%。仅为初版描述性门槛。</p>
 <p v-if="rows?.length===0">暂无专项批次。</p>
 <div v-if="rows?.length" class="table-wrap"><table><thead><tr><th>候选版本 / 范围</th><th>覆盖</th><th>通过题数</th><th>平均 Token</th><th>证据状态</th><th>操作</th></tr></thead><tbody>
 <tr v-for="r in rows" :key="r.batchId"><td><strong>{{labels.get(r.policyId)||r.policyId.slice(0,8)}}</strong><small>{{r.modelId}} · {{r.split}} · {{r.offset}}+{{r.planned}}</small></td><td>{{r.valid}} / {{r.planned}}<small>用量 {{r.knownTokens}}</small></td><td>{{r.baselinePass}} → {{r.candidatePass}}<small>退化 {{r.regressions}}</small></td><td>{{metric(r.meanBaselineTokens)}} → {{metric(r.meanCandidateTokens)}}</td><td>{{r.split==='HOLDOUT'?(r.holdoutReady?'满足留出集门槛':'证据不足'):(r.complete?'开发集已完成':'未完成')}}</td><td><button type="button" class="secondary" :aria-expanded="selectedGate===r.batchId" @click="selectedGate=selectedGate===r.batchId?null:r.batchId">验收诊断</button> <button v-if="r.split==='DEV'" type="button" class="secondary" :disabled="busy||busyLocal||!r.fingerprint" @click="compare(r)">比较候选</button></td></tr>
 </tbody></table></div>
 <div v-if="selectedReport" class="gate-diagnostics" aria-label="专项验收诊断">
  <div class="section-head"><div><h4>专项验收诊断</h4><p>{{labels.get(selectedReport.policyId)||selectedReport.policyId}} · {{selectedReport.split}} · {{selectedReport.valid}} / {{selectedReport.planned}} 有效配对</p></div><button class="secondary" type="button" @click="selectedGate=null">关闭</button></div>
  <div class="gate-metrics"><div><small>候选改善题数</small><strong>{{selectedReport.diagnostics.improvements}}</strong></div><div><small>候选退化题数</small><strong>{{selectedReport.diagnostics.regressions}}</strong></div><div><small>实测 Token 节省</small><strong>{{!selectedReport.complete||selectedReport.diagnostics.tokenSavingsPercent==null?'—':metric(selectedReport.diagnostics.tokenSavingsPercent)+'%'}}</strong></div></div>
  <div v-if="efficiency" class="efficiency-summary" aria-label="单位成功任务效率">
   <div class="section-head"><div><h4>单位成功任务效率</h4><p>全部配对尝试的 Token（包括错误答案）除以各自成功题数</p></div></div>
   <div class="gate-metrics"><div><small>基线 Token / 成功题</small><strong>{{metric(efficiency.baselineTokensPerSuccess)}}</strong></div><div><small>候选 Token / 成功题</small><strong>{{metric(efficiency.candidateTokensPerSuccess)}}</strong></div><div><small>单位成功 Token 节省</small><strong>{{efficiency.unitSuccessSavingsPercent==null?'—':metric(efficiency.unitSuccessSavingsPercent)+'%'}}</strong></div></div>
   <p class="gate-note">有效耗时配对 {{efficiency.latencyPairs}} / {{selectedReport.valid}} · 候选平均耗时差 {{efficiency.latencyPairs?metric(selectedReport.meanLatencyDelta)+' ms':'—'}}。正值表示候选较慢。缺失用量或没有成功题时不推算对应指标。</p>
  </div>
  <p v-else class="gate-note">当前报告无有效单位成功效率数据，请刷新或升级服务端。</p>
  <BudgetPairDiagnostics :report="selectedReport"/>
  <div class="gate-checks"><div v-for="c in selectedReport.diagnostics.checks" :key="c.code"><span>{{gateLabels[c.code]||c.code}}</span><b :class="c.passed?'gate-pass':'gate-fail'">{{c.passed?'通过':'未通过'}}</b></div></div>
  <p class="gate-note">配对精确检验 p = {{selectedReport.diagnostics.exactPairedP==null?'未知':selectedReport.diagnostics.exactPairedP.toFixed(4)}}。仅为单批描述性指标，不是晋级门槛；题量较小，不能据此证明通用能力提升或实际费用节省。</p>
 </div>
 <div v-if="recommend" class="repeat-comparison" aria-label="重复实验稳健性比较">
  <div class="section-head"><div><h4>重复实验稳健性比较</h4><p>同模型、配置及题目范围，按策略汇总全部批次。</p></div><span>{{recommend.repeatPareto.length}} 个非支配策略</span></div>
  <p v-if="recommend.truncated" class="info">历史超出100批窗口，暂停稳健候选筛选，避免遗漏早期失败记录。</p>
  <div v-if="recommend.repeatSummaries.length" class="repeat-grid">
   <article v-for="r in recommend.repeatSummaries" :key="r.policyId"><div class="repeat-head"><strong>{{labels.get(r.policyId)||r.policyId}}</strong><span :class="r.comparable?'gate-pass':'gate-fail'">{{repeatFrontIds.has(r.policyId)?'非支配候选':r.comparable?'可比较':'证据不足'}}</span></div>
    <div class="repeat-meter" aria-hidden="true"><i :style="{width:(r.eligibleBatches/r.batches*100)+'%'}"></i></div>
    <small>有效批次 {{r.eligibleBatches}} / {{r.batches}}</small>
    <div v-if="r.exclusions" class="exclusion-list"><span v-for="(count,key) in r.exclusions" v-show="count>0" :key="key">{{exclusionLabels[key]||key}} <b>{{count}}</b></span><small v-if="r.batches===r.eligibleBatches">无被排除批次</small></div>
    <p v-if="recommend.truncated||r.batches<2" class="gate-note">{{recommend.truncated?'历史窗口不完整，暂停排名。':'至少需要两次重复实验。'}}</p>
    <div class="repeat-values"><div><small>有效批次最低通过题数</small><b>{{r.worstPass??'—'}}</b></div><div><small>有效批次最高平均 Token</small><b>{{metric(r.worstMeanTokens)}}</b></div></div>
   </article>
  </div><p v-else>暂无可汇总策略。</p>
  <p class="gate-note">至少两次完整合格批次，且窗口内无失败、未完成或缺失用量批次才参与筛选；以最差通过数和最高平均 Token 作保守比较。重复运行同一题目不等于独立样本，不替代留出集或真实成本验证。</p>
 </div>
 <div v-if="recommend" class="pareto"><h4>单批 Pareto 探索结果</h4><p>{{scope}} · {{recommend.candidates.length}} 个有效批次 · {{recommend.pareto.length}} 个非支配批次。{{recommend.truncated?'仅使用最近100批。':''}}</p><p v-if="!recommend.pareto.length">当前证据不足。</p><article v-for="r in recommend.pareto" :key="r.batchId"><strong>{{labels.get(r.policyId)||r.policyId}}</strong><small>通过 {{r.candidatePass}} / {{r.planned}} · 平均 {{metric(r.meanCandidateTokens)}} Token · 批次 {{r.batchId}}</small></article><p>筛选只使用同模型配置、同开发集题目范围。结果仍需独立留出集验证，不能证明硬件或账单节省。</p></div>
</section>
</template>
<style scoped>
.budget-evidence{margin-top:16px;border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:8px;padding:14px;background:light-dark(#f7f9fc,var(--night-subtle))}.table-wrap{overflow-x:auto}.table-wrap table{border-collapse:collapse;width:100%;font-size:12px;text-align:left;white-space:nowrap}.table-wrap th,.table-wrap td{padding:9px;border-bottom:1px solid light-dark(#dce5f0,var(--night-border))}.table-wrap small,.pareto small{display:block;color:light-dark(#65758b,var(--night-muted));margin-top:4px}.pareto{padding:12px;background:var(--acx-surface);border-radius:8px;margin-top:12px}.pareto article{border-bottom:1px solid light-dark(#dce5f0,var(--night-border));padding:10px 0;overflow-wrap:anywhere}
 .efficiency-summary{border-top:1px solid light-dark(#e1e7f0,var(--night-border));border-bottom:1px solid light-dark(#e1e7f0,var(--night-border));padding:12px 0;margin:12px 0}.efficiency-summary .gate-metrics{margin:8px 0}.gate-diagnostics{margin-top:14px;padding:16px;background:var(--acx-surface);border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:10px}.gate-diagnostics .section-head{flex-wrap:wrap}.gate-metrics{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px;margin:12px 0}.gate-metrics>div{padding:12px;background:light-dark(#f7f9fc,var(--night-subtle));border-radius:8px;border:1px solid light-dark(#e1e7f0,var(--night-border));min-width:0}.gate-metrics small{display:block;color:light-dark(#65758b,var(--night-muted));font-size:12px}.gate-metrics strong{display:block;font-size:22px;line-height:1.5;font-variant-numeric:tabular-nums;overflow-wrap:anywhere}.gate-checks{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px 16px}.gate-checks>div{display:flex;justify-content:space-between;gap:8px;border-bottom:1px solid light-dark(#e1e7f0,var(--night-border));padding:8px 0;font-size:13px;flex-wrap:wrap}.gate-pass{color:light-dark(#28745e,var(--night-green))}.gate-fail{color:light-dark(#995b26,var(--night-amber))}.gate-note{font-size:12px;color:light-dark(#65758b,var(--night-muted));line-height:1.6;margin:12px 0 0}@media(max-width:650px){.gate-metrics,.gate-checks{grid-template-columns:1fr}}
.repeat-comparison{margin-top:14px;padding:16px;background:var(--acx-surface);border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:10px}.repeat-comparison .section-head{flex-wrap:wrap}.repeat-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px;margin-top:12px}.repeat-grid article{padding:14px;border:1px solid light-dark(#e1e7f0,var(--night-border));border-radius:9px;min-width:0}.repeat-head{display:flex;justify-content:space-between;gap:8px;flex-wrap:wrap;overflow-wrap:anywhere;font-size:13px}.exclusion-list{display:flex;flex-wrap:wrap;gap:6px;margin:10px 0}.exclusion-list span{font-size:12px;color:light-dark(#815323,var(--night-amber));background:light-dark(#fff7ed,var(--night-amber-bg));border:1px solid light-dark(#f1ddc6,var(--night-amber-border));border-radius:5px;padding:4px 7px}.repeat-meter{height:6px;border-radius:8px;background:light-dark(#e9edf3,var(--night-tint));overflow:hidden;margin:12px 0 5px}.repeat-meter i{display:block;height:100%;background:#397d66}.repeat-grid small{display:block;color:light-dark(#65758b,var(--night-muted));font-size:12px}.repeat-values{display:grid;grid-template-columns:1fr 1fr;gap:10px;margin-top:12px}.repeat-values b{font-size:20px;font-variant-numeric:tabular-nums;overflow-wrap:anywhere}@media(max-width:650px){.repeat-grid{grid-template-columns:1fr}}
</style>
