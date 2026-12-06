<script setup lang="ts">
import {ref,computed,watch,onUnmounted} from 'vue'
import type {BudgetPilotAccess,BudgetPilotState,BudgetPilotEvent} from '../budget-policy'
import type {DatasetSummary,BudgetBatchEvidence} from '../evaluation-dataset'
const props=defineProps<{models:{id:string,name:string}[],busy:boolean,access:BudgetPilotAccess}>()
const model=ref(''),state=ref<BudgetPilotState|null>(null),events=ref<BudgetPilotEvent[]>([]),datasets=ref<DatasetSummary[]>([]),dataset=ref(''),rows=ref<BudgetBatchEvidence[]>([]),first=ref(''),second=ref(''),note=ref(''),consent=ref(false),working=ref(false),issue=ref(''),notice=ref('')
let generation=0
onUnmounted(()=>generation++)
watch(model,()=>{generation++;working.value=false;state.value=null;events.value=[];rows.value=[];dataset.value='';first.value='';second.value='';consent.value=false;issue.value='';notice.value=''})
watch(dataset,()=>{rows.value=[];first.value='';second.value='';consent.value=false})
watch([first,second],()=>{consent.value=false})
const eligible=computed(()=>rows.value.filter(r=>r.holdoutReady&&r.modelId===model.value))
const matching=computed(()=>{const a=eligible.value.find(r=>r.batchId===first.value);return a?eligible.value.filter(r=>r.batchId!==a.batchId&&r.policyId===a.policyId&&r.fingerprint===a.fingerprint&&r.offset===a.offset&&r.planned===a.planned):[]})
async function work(fn:(ticket:number)=>Promise<void>){if(props.busy||working.value)return;const t=++generation;working.value=true;issue.value='';notice.value='';try{await fn(t)}catch(e){if(t===generation)issue.value=e instanceof Error?e.message:'试点操作失败'}finally{if(t===generation)working.value=false}}
function load(){if(!model.value)return;return work(async t=>{const [s,h,d]=await Promise.all([props.access.current(model.value),props.access.history(model.value),props.access.datasets()]);if(t===generation){state.value=s;events.value=h;datasets.value=d}})}
function loadReports(){if(!dataset.value)return;return work(async t=>{const data=await props.access.reports(dataset.value);if(t===generation)rows.value=data})}
function change(revoke:boolean){
 if(!state.value||!note.value.trim()||(!revoke&&(!consent.value||!matching.value.some(r=>r.batchId===second.value))))return
 if(!window.confirm(revoke?'撤回该模型的受限试点？后续恢复原有预算选择。':'启用受限试点？只影响指定配置的简单自动预算请求，尚不构成正式生产收益证明。'))return
 return work(async t=>{const saved=await props.access.change({modelId:model.value,expectedRevision:state.value!.revision,datasetId:revoke?null:dataset.value,firstBatch:revoke?null:first.value,secondBatch:revoke?null:second.value,consent:!revoke&&consent.value,note:note.value});if(t!==generation)return;state.value=saved;note.value='';consent.value=false;notice.value=revoke?'试点已撤回。':'受限试点已启用。';try{const h=await props.access.history(model.value);if(t===generation)events.value=h}catch{if(t===generation)issue.value='状态已保存，历史刷新失败。'}})
}
</script>
<template>
<section class="pilot-panel"><h3>受限模型策略试点</h3><p>两个同范围留出集批次均通过门槛才可启用。仅显式模型、无资料检索、技能、复核及升级的自动预算增强请求使用试点；配置变化回到基线。固定预算不变。</p>
<label>模型<select v-model="model" :disabled="busy||working"><option value="">请选择</option><option v-for="m in models.filter(m=>m.id!=='acx-auto')" :key="m.id" :value="m.id">{{m.name}}</option></select></label>
<button type="button" class="secondary" :disabled="busy||working||!model" @click="load">读取试点及数据集</button>
<p v-if="issue" role="alert" class="error">{{issue}}</p><p v-if="notice" role="status" class="info">{{notice}}</p>
<template v-if="state"><p class="info">状态版本 {{state.revision}} · {{state.policyId?'已启用 '+state.policyId:'未启用'}}<br>配置指纹 {{state.fingerprint??'—'}}</p>
<label>留出集来源<select v-model="dataset" :disabled="busy||working"><option value="">请选择</option><option v-for="d in datasets.filter(d=>d.holdoutCount>=10)" :key="d.id" :value="d.id">{{d.title}}</option></select></label>
<button type="button" class="secondary" :disabled="busy||working||!dataset" @click="loadReports">读取合格批次</button>
<label>第一次留出验证<select v-model="first" :disabled="busy||working"><option value="">请选择</option><option v-for="r in eligible" :key="r.batchId" :value="r.batchId">{{r.policyId.slice(0,8)}} · {{r.batchId.slice(0,8)}} · {{r.offset}}+{{r.planned}}</option></select></label>
<label>第二次同范围验证<select v-model="second" :disabled="busy||working||!first"><option value="">请选择</option><option v-for="r in matching" :key="r.batchId" :value="r.batchId">{{r.batchId}} </option></select></label>
<label>变更说明<textarea v-model="note" maxlength="500" rows="2" :disabled="busy||working"/></label>
<label class="consent"><input v-model="consent" type="checkbox" :disabled="busy||working">明确授权受限试点，不代表已证实生产收益</label>
<div class="actions"><button class="primary" type="button" :disabled="busy||working||!consent||!note.trim()||!matching.some(r=>r.batchId===second)" @click="change(false)">启用试点</button><button class="secondary" type="button" :disabled="busy||working||!state.policyId||!note.trim()" @click="change(true)">撤回试点</button></div>
<div v-if="events.length"><h4>最近变更</h4><article v-for="event in events" :key="event.revision"><strong>v{{event.revision}} · {{event.policyId?'启用':'撤回'}}</strong><small>{{event.createdAt}}</small><p>{{event.note}}</p></article></div></template>
</section>
</template>
<style scoped>
.pilot-panel{margin-top:16px;border:1px solid light-dark(#dce5f0,var(--night-border));background:light-dark(#f7f9fc,var(--night-subtle));padding:16px;border-radius:8px;overflow-wrap:anywhere}.consent{display:flex;gap:8px;align-items:center}.consent input{width:auto;margin:0}.pilot-panel article{padding:10px;border-bottom:1px solid light-dark(#dce5f0,var(--night-border))}.pilot-panel small{display:block;color:light-dark(#65758b,var(--night-muted))}
</style>
