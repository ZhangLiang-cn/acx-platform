<script setup lang="ts">
import {ref,onUnmounted} from 'vue'
import EvidenceReviewPanel from './EvidenceReviewPanel.vue'
import type {DatasetGroup,DatasetRepeatReport,EvidenceGate,EvidenceReview,EvidenceReviewRequest} from '../evaluation-dataset'
const props=defineProps<{datasetId:string,busy:boolean,list:(id:string)=>Promise<DatasetGroup[]>,read:(id:string,groupId:string)=>Promise<DatasetRepeatReport>,gate:(id:string,groupId:string)=>Promise<EvidenceGate>,reviewHistory:(id:string,groupId:string)=>Promise<EvidenceReview[]>,review:(id:string,groupId:string,input:EvidenceReviewRequest)=>Promise<EvidenceReview>}>()
const groups=ref<DatasetGroup[]|null>(null),selected=ref(''),report=ref<DatasetRepeatReport|null>(null),working=ref(false),error=ref('')
let generation=0
onUnmounted(()=>generation++)
async function work(fn:(ticket:number)=>Promise<void>){
 if(working.value||props.busy)return
 const ticket=++generation;working.value=true;error.value=''
 try{await fn(ticket)}catch(e){if(ticket===generation)error.value=e instanceof Error?e.message:'读取实验组失败'}
 finally{if(ticket===generation)working.value=false}
}
function load(){return work(async ticket=>{const data=await props.list(props.datasetId);if(ticket===generation){groups.value=data;if(!data.some(g=>g.id===selected.value)){selected.value='';report.value=null}}})}
function inspect(){return work(async ticket=>{const data=await props.read(props.datasetId,selected.value);if(ticket===generation)report.value=data})}
const delta=(n:number|null)=>n==null?'—':(n>0?'+':'')+(n*100).toFixed(1)+' pp'
const metric=(n:number|null)=>n==null?'—':n.toFixed(1)
</script>
<template>
<section class="repeat-evidence">
 <div class="section-head"><div><h3>重复实验结果分析</h3><p>按独立实验组统计，不合并不同提交；读取不触发模型调用。</p></div><button type="button" class="secondary" :disabled="busy||working" @click="load">读取实验组</button></div>
 <p v-if="error" class="error" role="alert">{{error}}</p>
 <p v-if="groups?.length===0">暂无带实验组标识的批次。旧批次仍可单独查看。</p>
 <template v-if="groups?.length">
  <label>实验组<select v-model="selected" :disabled="busy||working" @change="report=null"><option value="">请选择</option><option v-for="g in groups" :key="g.id" :value="g.id">{{g.modelName}} · {{g.split}} · {{g.batches}} 批 · {{g.budget}} Token · {{g.createdAt}}</option></select></label>
  <button type="button" class="secondary" :disabled="busy||working||!selected" @click="inspect">读取配对报告</button>
 </template>
 <div v-if="report" class="repeat-result">
  <div class="summary-grid"><div><small>有效配对 / 计划题次</small><strong>{{report.pooled.validPairs}} / {{report.pooled.runs}}</strong></div><div><small>完整重复题目 / 独立题目</small><strong>{{report.fullyObservedQuestions}} / {{report.distinctPlannedQuestions}}</strong></div><div><small>完整题目平均通过率差</small><strong>{{delta(report.questionMeanDelta)}}</strong></div></div>
  <p class="info">{{report.status==='COMPLETE'?'所有计划题次均有有效配对':'部分结果：未完成或无效题次仍计入计划数'}}。重复题次并非独立样本；不据此自动晋级策略。</p>
  <div class="repeat-table"><table><thead><tr><th>重复</th><th>批次状态</th><th>有效 / 计划</th><th>通过率差</th><th>平均 Token（增强 / 对照）</th></tr></thead><tbody><tr v-for="r in report.repeats" :key="r.batchId"><td>R{{r.repeat}}</td><td>{{r.state}}</td><td>{{r.paired.validPairs}} / {{r.planned}}</td><td>{{delta(r.paired.accuracyDelta)}}</td><td>{{metric(r.paired.enhancedMeanTokens)}} / {{metric(r.paired.controlMeanTokens)}}</td></tr></tbody></table></div>
  <p>全部有效题次通过率差 {{delta(report.pooled.accuracyDelta)}}；双侧 Token 已知 {{report.pooled.knownTokenPairs}} 对；每次成功 Token（含失败任务消耗） {{metric(report.pooled.enhancedTokensPerSuccess)}} / {{metric(report.pooled.controlTokensPerSuccess)}}。</p>
 </div>
 <EvidenceReviewPanel v-if="report" :key="report.groupId" :dataset-id="datasetId" :group-id="report.groupId" :busy="busy||working" :gate="gate" :history="reviewHistory" :review="review"/>
</section>
</template>
<style scoped>
.repeat-evidence{margin-top:20px;padding:16px;border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:8px;background:light-dark(#f7f9fc,var(--night-subtle))}.summary-grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px;margin:12px 0}.summary-grid>div{padding:12px;background:var(--acx-surface);border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:6px}.summary-grid strong,.summary-grid small{display:block}.summary-grid strong{font-size:20px;margin-top:6px}.repeat-table{overflow-x:auto}.repeat-table table{width:100%;border-collapse:collapse;white-space:nowrap;font-size:12px}.repeat-table td,.repeat-table th{padding:9px;text-align:left;border-bottom:1px solid light-dark(#dce5f0,var(--night-border))}@media(max-width:700px){.summary-grid{grid-template-columns:1fr}}
</style>
