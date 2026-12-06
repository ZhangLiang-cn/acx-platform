<script setup lang="ts">
import {ref,watch,onUnmounted} from 'vue'
import type {BudgetTrialAccess,BudgetTrialStored,BudgetTrialSummary,BudgetTrialEvidence} from '../budget-policy'
const props=defineProps<{policyId:string,busy:boolean,access:BudgetTrialAccess}>()
const emit=defineEmits<{open:[stored:BudgetTrialStored],removed:[id:string]}>()
const rows=ref<BudgetTrialSummary[]|null>(null),page=ref(0),working=ref(false),error=ref(''),evidence=ref<BudgetTrialEvidence|null>(null),scope=ref('')
let generation=0
function reset(){generation++;rows.value=null;page.value=0;working.value=false;error.value='';evidence.value=null;scope.value=''}
watch(()=>props.policyId,reset)
onUnmounted(reset)
async function work(fn:(ticket:number)=>Promise<void>){
 if(!props.policyId||working.value||props.busy)return
 const ticket=++generation;working.value=true;error.value=''
 try{await fn(ticket)}catch(e){if(ticket===generation)error.value=e instanceof Error?e.message:'实验历史操作失败'}
 finally{if(ticket===generation)working.value=false}
}
function load(target=0){if(target<0||target>200)return;return work(async ticket=>{const data=await props.access.list(props.policyId,target);if(ticket===generation){rows.value=data;page.value=target;evidence.value=null;scope.value=''}})}
function open(id:string){return work(async ticket=>{const data=await props.access.read(id);if(ticket===generation)emit('open',data)})}
function analyze(row:BudgetTrialSummary){return work(async ticket=>{const data=await props.access.evidence(props.policyId,row.modelId,row.configurationFingerprint);if(ticket===generation){evidence.value=data;scope.value=row.modelId+' · '+row.configurationFingerprint.slice(0,12)}})}
function remove(id:string){if(!window.confirm('永久删除这条实验？已导出的文件不会删除。'))return;return work(async ticket=>{await props.access.remove(id);if(ticket!==generation)return;emit('removed',id);rows.value=rows.value?.filter(r=>r.id!==id)??null;evidence.value=null;scope.value='';try{const data=await props.access.list(props.policyId,page.value);if(ticket===generation)rows.value=data}catch{if(ticket===generation)error.value='删除已完成，列表刷新失败，请重新读取。'}})}
const metric=(n:number|null)=>n==null?'—':n.toFixed(1)
</script>
<template>
<section class="trial-history">
 <div class="section-head"><div><h3>专项实验历史与证据</h3><p>按候选版本读取，选择记录可分析同一模型及配置的最近100次实验。</p></div><button type="button" class="secondary" :disabled="busy||working||!policyId" @click="load(0)">读取历史</button></div>
 <p v-if="!policyId">请先选择候选版本。</p><p v-if="error" class="error" role="alert">{{error}}</p>
 <template v-if="rows!==null">
 <p v-if="!rows.length">当前页没有实验记录。</p>
 <article v-for="row in rows" :key="row.id"><div><strong>{{row.modelId}} · {{row.baselineCap}} / {{row.candidateCap}} Token</strong><small>{{row.createdAt}} · {{row.status}} · {{row.configurationFingerprint.slice(0,12)}}</small></div><div class="actions"><button type="button" class="secondary" :disabled="busy||working" @click="open(row.id)">查看</button><button type="button" class="secondary" :disabled="busy||working" @click="analyze(row)">聚合</button><button type="button" class="text-danger" :disabled="busy||working" @click="remove(row.id)">删除</button></div></article>
 <div class="actions"><button type="button" class="secondary" :disabled="busy||working||page===0" @click="load(page-1)">上一页</button><span>第 {{page+1}} 页</span><button type="button" class="secondary" :disabled="busy||working||rows.length<50||page===200" @click="load(page+1)">下一页</button></div>
 </template>
 <div v-if="evidence" class="metrics">
 <h4>{{scope}}</h4><p>有效配对 {{evidence.observedPairs}} / {{evidence.attempts}} · 排除 {{evidence.inconclusive}} · 不同有效题目 {{evidence.distinctQuestions}} · 答案冲突题目 {{evidence.conflictingQuestions}}</p>
 <div class="metric-grid"><div><small>通过率差（百分点）</small><strong>{{metric(evidence.accuracyDelta==null?null:evidence.accuracyDelta*100)}}</strong></div><div><small>平均实际 Token 差</small><strong>{{metric(evidence.meanTokenDelta)}}</strong></div><div><small>平均延迟差（ms）</small><strong>{{metric(evidence.meanLatencyDelta)}}</strong></div></div>
 <p>候选独赢 {{evidence.candidateWins}} · 基线独赢 {{evidence.baselineWins}} · 双侧用量已知 {{evidence.knownTokenPairs}} 对。{{evidence.windowTruncated?'仅统计最近100条。':''}} 相同题目重复计入题次；自选题不是严格留出集，不作为自动晋级依据。</p>
 </div>
</section>
</template>
<style scoped>
.trial-history{margin-top:18px;padding-top:16px;border-top:1px solid light-dark(#dce5f0,var(--night-border))}.trial-history article{display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap;padding:10px 0;border-bottom:1px solid light-dark(#dce5f0,var(--night-border))}.trial-history article small{display:block;color:light-dark(#65758b,var(--night-muted))}.metrics{padding:12px;border:1px solid light-dark(#dce5f0,var(--night-border));background:var(--acx-surface);border-radius:8px;margin-top:12px}.metric-grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px}.metric-grid>div{padding:10px;background:light-dark(#f7f9fc,var(--night-subtle));border-radius:6px}.metric-grid small,.metric-grid strong{display:block}.metric-grid strong{font-size:20px;margin-top:4px}@media(max-width:700px){.metric-grid{grid-template-columns:1fr}}
</style>
