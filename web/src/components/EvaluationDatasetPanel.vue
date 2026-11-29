<script setup lang="ts">
import {ref,computed,onUnmounted,watch} from 'vue'
import DatasetRepeatPanel from './DatasetRepeatPanel.vue'
import BudgetBatchEvidencePanel from './BudgetBatchEvidencePanel.vue'
import type {BudgetPolicy} from '../budget-policy'
import type {DatasetItem,DatasetSummary,DatasetBatchRequest,DatasetBatchResult,DatasetGroup,DatasetRepeatReport,EvidenceGate,EvidenceReview,EvidenceReviewRequest,BudgetDatasetBatchRequest,BudgetDatasetBatchResult,BudgetDatasetAccess,BudgetSweepResult,BudgetSweepPreview} from '../evaluation-dataset'
const props=defineProps<{models:{id:string,name:string}[],busy:boolean,list:()=>Promise<DatasetSummary[]>,create:(input:{title:string,items:DatasetItem[]})=>Promise<DatasetSummary>,makeBatches:(id:string,input:DatasetBatchRequest)=>Promise<DatasetBatchResult>,remove:(id:string)=>Promise<unknown>,budgetPolicies:()=>Promise<BudgetPolicy[]>,budgetBatch:(id:string,input:BudgetDatasetBatchRequest)=>Promise<BudgetDatasetBatchResult>,budgetAccess:BudgetDatasetAccess,groups:(id:string)=>Promise<DatasetGroup[]>,report:(id:string,groupId:string)=>Promise<DatasetRepeatReport>,gate:(id:string,groupId:string)=>Promise<EvidenceGate>,reviewHistory:(id:string,groupId:string)=>Promise<EvidenceReview[]>,review:(id:string,groupId:string,input:EvidenceReviewRequest)=>Promise<EvidenceReview>}>()
const emit=defineEmits<{batches:[]}>()
const title=ref(''),source=ref(''),rows=ref<DatasetSummary[]|null>(null),selected=ref(''),model=ref(''),partition=ref<'DEV'|'HOLDOUT'>('HOLDOUT'),offset=ref(0),count=ref(1),repeats=ref(1),budget=ref(128),working=ref(false),error=ref(''),result=ref<DatasetBatchResult|null>(null)
const policies=ref<BudgetPolicy[]|null>(null),policyId=ref(''),budgetResult=ref<BudgetDatasetBatchResult|null>(null)
const sweepIds=ref<string[]>([]),sweepRepeats=ref(2),sweepPreview=ref<BudgetSweepPreview|null>(null),sweepResult=ref<BudgetSweepResult|null>(null),sweepStartState=ref<'DRAFT'|'QUEUED'|'UNKNOWN'>('DRAFT'),sweepConsent=ref(false),evidenceRevision=ref(0)
watch([selected,model,partition,offset,count,repeats,budget,policyId],()=>{result.value=null;budgetResult.value=null;sweepResult.value=null})
watch([selected,model,partition,offset,count,sweepIds,sweepRepeats],()=>{sweepPreview.value=null;sweepResult.value=null},{deep:true})
let generation=0
onUnmounted(()=>generation++)
const dataset=computed(()=>rows.value?.find(r=>r.id===selected.value))
const available=computed(()=>partition.value==='DEV'?dataset.value?.devCount??0:dataset.value?.holdoutCount??0)
const valid=computed(()=>!!dataset.value&&props.models.some(m=>m.id===model.value)&&Number.isInteger(offset.value)&&Number.isInteger(count.value)&&offset.value>=0&&count.value>=1&&count.value<=10&&offset.value+count.value<=available.value)
async function work(task:(ticket:number)=>Promise<void>){
 if(working.value||props.busy)return
 const ticket=++generation;working.value=true;error.value=''
 try{await task(ticket)}catch(e){if(ticket===generation)error.value=e instanceof Error?e.message:'测试集操作失败'}
 finally{if(ticket===generation)working.value=false}
}
function load(){return work(async ticket=>{const data=await props.list();if(ticket===generation){rows.value=data;if(!data.some(d=>d.id===selected.value))selected.value=''}})}
function create(){
 return work(async ticket=>{
  const parsed:unknown=JSON.parse(source.value)
  if(!Array.isArray(parsed)||parsed.length<1||parsed.length>100)throw Error('请输入包含1至100条题目的 JSON 数组')
  const items:DatasetItem[]=parsed.map(item=>{if(!item||!['DEV','HOLDOUT'].includes(item.split)||typeof item.question!=='string'||typeof item.expected!=='string')throw Error('每题必须包含 split、question、expected 三个字段');return {split:item.split,question:item.question,expected:item.expected}})
  const saved=await props.create({title:title.value,items})
  if(ticket!==generation)return
  rows.value=[saved,...(rows.value??[]).filter(r=>r.id!==saved.id)];selected.value=saved.id;source.value='';title.value='';offset.value=0;count.value=1;result.value=null
  try{const data=await props.list();if(ticket===generation)rows.value=data}catch{if(ticket===generation)error.value='测试集已保存，列表刷新失败，请重新读取，不必重复提交。'}
 })
}
function generate(){
 if(!valid.value||!window.confirm('创建重复实验草稿？本操作不会调用模型，启动批次后才可能产生费用。'))return
 return work(async ticket=>{const data=await props.makeBatches(selected.value,{modelId:model.value,maxOutputTokens:budget.value,split:partition.value,offset:offset.value,count:count.value,repeats:repeats.value});if(ticket===generation){result.value=data;emit('batches')}})
}
function loadPolicies(){return work(async ticket=>{const data=await props.budgetPolicies();if(ticket===generation){policies.value=data;if(!data.some(p=>p.id===policyId.value))policyId.value=''}})}
function generateBudget(){
 if(!valid.value||!policies.value?.some(p=>p.id===policyId.value)||!window.confirm('创建预算专项批次草稿？启动后每题最多两次可能计费的模型调用。'))return
 return work(async ticket=>{const saved=await props.budgetBatch(selected.value,{policyId:policyId.value,modelId:model.value,split:partition.value,offset:offset.value,count:count.value});if(ticket===generation){budgetResult.value=saved;emit('batches')}})
}
const sweepValid=computed(()=>valid.value&&partition.value==='DEV'&&sweepIds.value.length>=2&&sweepIds.value.length<=3&&sweepIds.value.every(id=>policies.value?.some(p=>p.id===id))&&[1,2,3].includes(sweepRepeats.value))
function sweepInput(){return {policyIds:[...sweepIds.value],modelId:model.value,offset:offset.value,count:count.value,repeats:sweepRepeats.value}}
function previewSweep(){
 if(!sweepValid.value)return
 return work(async ticket=>{sweepPreview.value=null;sweepResult.value=null;const data=await props.budgetAccess.preview(selected.value,sweepInput());if(ticket===generation){
  if(data.repeats!==sweepRepeats.value||data.batches!==sweepIds.value.length*sweepRepeats.value||data.maxCallAttempts!==data.batches*count.value*2||!Number.isSafeInteger(data.requestedOutputCap)||data.requestedOutputCap<1||!Array.isArray(data.candidates)||data.candidates.length!==sweepIds.value.length||data.candidates.some((c,i)=>c.policyId!==sweepIds.value[i]||c.batches!==data.repeats||c.maxCallAttempts!==data.repeats*count.value*2||!Number.isSafeInteger(c.requestedOutputCap)||c.requestedOutputCap<1)||data.candidates.reduce((n,c)=>n+c.requestedOutputCap,0)!==data.requestedOutputCap)throw Error('预算预览响应不合法')
  sweepPreview.value=data
 }})
}
function generateSweep(){
 const preview=sweepPreview.value
 if(!sweepValid.value||!preview||!window.confirm('创建 '+preview.batches+' 个开发集草稿？创建不调用模型，分别启动后最多发起 '+preview.maxCallAttempts+' 次调用。'))return
 return work(async ticket=>{const data=await props.budgetAccess.sweep(selected.value,sweepInput());if(ticket===generation){sweepResult.value=data;sweepPreview.value=null;sweepStartState.value='DRAFT';sweepConsent.value=false;evidenceRevision.value++;emit('batches')}})
}
function startSweep(){
 const draft=sweepResult.value
 if(!draft||sweepStartState.value!=='DRAFT'||!sweepConsent.value||!window.confirm('确认启动全部 '+draft.batches.length+' 批实验？最多 '+draft.maxCallAttempts+' 次模型调用，可能产生费用。'))return
 return work(async ticket=>{
  const ids=draft.batches.map(b=>b.batchId)
  try{
   const result=await props.budgetAccess.start(selected.value,{batchIds:ids,expectedCalls:draft.maxCallAttempts,expectedOutputCap:draft.requestedOutputCap,confirmed:true})
   if(ticket!==generation)return
   if(result.queued!==ids.length||result.maxCallAttempts!==draft.maxCallAttempts||result.requestedOutputCap!==draft.requestedOutputCap||!Array.isArray(result.batchIds)||result.batchIds.length!==ids.length||ids.some((id,i)=>id!==result.batchIds[i]))throw Error('启动响应异常，请核对批次状态')
   sweepStartState.value='QUEUED'
  }catch(e){
   if(ticket===generation){sweepStartState.value='UNKNOWN';throw e}
  }finally{if(ticket===generation){sweepConsent.value=false;emit('batches')}}
 })
}
function remove(){
 if(!dataset.value||!window.confirm('永久删除未关联实验的测试集？'))return
 return work(async ticket=>{const id=selected.value;await props.remove(id);if(ticket===generation){rows.value=rows.value?.filter(r=>r.id!==id)??[];selected.value='';result.value=null}})
}
</script>
<template>
<section class="panel dataset-panel">
 <div class="section-head"><div><h2>标准化评测数据集</h2><p>不可变快照 · 开发集与留出集分离 · 重复实验来源追踪</p></div><button type="button" class="secondary" :disabled="busy||working" @click="load">读取测试集</button></div>
 <details><summary>导入新测试集（JSON）</summary>
 <label>测试集名称<input v-model="title" maxlength="120" :disabled="busy||working"></label>
 <label>题目数组<textarea v-model="source" rows="6" :disabled="busy||working" placeholder='[{"split":"DEV","question":"1+1","expected":"2"},{"split":"HOLDOUT","question":"2+3","expected":"5"}]'/></label>
 <p class="info">题目与标准答案保存在服务器数据库，未加密。留出集仅用于最终评估，不应参与策略调优；管理员仍可读取批次答案。创建后不可编辑，需要新版本请重新导入。</p>
 <button type="button" class="primary" :disabled="busy||working||!title.trim()||!source.trim()" @click="create">保存测试集快照</button></details>
 <p v-if="error" class="error" role="alert">{{error}}</p>
 <p v-if="rows?.length===0">暂无测试集，请导入 JSON。</p>
 <template v-if="rows?.length">
 <label>选择数据集<select v-model="selected" :disabled="busy||working" @change="offset=0;count=1;result=null"><option value="">请选择</option><option v-for="row in rows" :key="row.id" :value="row.id">{{row.title}} · 开发 {{row.devCount}} / 留出 {{row.holdoutCount}}</option></select></label>
 <template v-if="dataset">
 <div class="dataset-meta"><small>快照指纹 SHA-256</small><code>{{dataset.fingerprint}}</code><button type="button" class="text-danger" :disabled="busy||working" @click="remove">删除未关联快照</button></div>
 <div class="fields"><label>分区<select v-model="partition" :disabled="busy||working" @change="offset=0;count=1"><option value="DEV">开发集</option><option value="HOLDOUT">留出集</option></select></label><label>模型<select v-model="model" :disabled="busy||working"><option value="">请选择</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label><label>起始偏移（从0开始）<input v-model.number="offset" type="number" min="0" :max="Math.max(0,available-1)" :disabled="busy||working"></label><label>每批题数<input v-model.number="count" type="number" min="1" max="10" :disabled="busy||working"></label><label>重复次数<select v-model.number="repeats" :disabled="busy||working"><option v-for="n in [1,2,3]" :key="n" :value="n">{{n}}</option></select></label><label>单次输出上限<select v-model.number="budget" :disabled="busy||working"><option v-for="n in [32,64,128,256,512]" :key="n" :value="n">{{n}} Token</option></select></label></div>
 <p>所选分区 {{available}} 题 · 最多 {{count*repeats*6}} 次模型调用 · 请求输出上限 {{count*repeats*6*budget}} Token（不含输入）。</p>
 <button type="button" class="primary" :disabled="busy||working||!valid" @click="generate">生成重复实验草稿</button>
 <div v-if="result" class="info"><strong>已创建 {{result.batchIds.length}} 个草稿</strong><p>实验组 {{result.groupId}}</p><p>请在评测批次中分别启动。来源指纹与分区已保存。</p><small v-for="id in result.batchIds" :key="id" class="batch-id">{{id}}</small></div>
 <details><summary>预算策略专项批次</summary><p>复用上方模型、分区与题目范围。每题最多两次调用，不启用候选策略。常规实验的固定预算和重复次数不适用于此处。</p>
 <button type="button" class="secondary" :disabled="busy||working" @click="loadPolicies">读取候选预算版本</button>
 <label v-if="policies!==null">候选策略<select v-model="policyId" :disabled="busy||working"><option value="">请选择</option><option v-for="p in policies" :key="p.id" :value="p.id">{{p.title}} · {{p.low}} / {{p.medium}} / {{p.high}}</option></select></label>
 <p v-if="policies?.length===0">请先创建实验预算版本。</p>
 <button type="button" class="primary" :disabled="busy||working||!valid||!policyId" @click="generateBudget">生成专项批次草稿（最多 {{count*2}} 次调用）</button>
 <div v-if="budgetResult" class="info"><strong>专项草稿已创建</strong><p>{{budgetResult.count}} 题 · 最多 {{budgetResult.maxCallAttempts}} 次调用 · 请求输出上限 {{budgetResult.requestedOutputCap}} Token（不含输入）。请在服务端批次列表启动。</p><small class="batch-id">{{budgetResult.batchId}}</small></div>
 <div v-if="partition==='DEV'&&policies?.length" class="sweep-panel">
  <div class="section-head"><div><h3>开发集多候选寻优</h3><p>同范围重复运行，创建草稿不触发模型调用。</p></div><span class="sweep-step">配置 → 预览 → 创建</span></div>
  <div class="sweep-options"><label>候选版本（多选）<select multiple v-model="sweepIds" :disabled="busy||working"><option v-for="p in policies" :key="p.id" :value="p.id">{{p.title}}</option></select></label><label>每个候选重复次数<select v-model.number="sweepRepeats" :disabled="busy||working"><option v-for="n in [1,2,3]" :key="n" :value="n">{{n}} 次</option></select><small>建议至少2次，用于稳健比较。</small></label></div>
  <button type="button" class="secondary" :disabled="busy||working||!sweepValid" @click="previewSweep">预览实验预算</button>
  <div v-if="sweepPreview" class="sweep-preview">
   <div class="sweep-metrics"><div><small>实验草稿</small><strong>{{sweepPreview.batches}}</strong></div><div><small>调用上限</small><strong>{{sweepPreview.maxCallAttempts}}</strong></div><div><small>输出 Token 上限</small><strong>{{sweepPreview.requestedOutputCap.toLocaleString()}}</strong></div></div>
   <div v-for="c in sweepPreview.candidates" :key="c.policyId" class="sweep-candidate"><b>{{c.title}}</b><span>{{c.batches}} 批 · {{c.maxCallAttempts}} 次 · {{c.requestedOutputCap.toLocaleString()}} Token</span></div>
   <p>不含输入 Token、实际费用及重试；预览不保证模型可用。草稿需分别启动，不会自动启用策略。</p>
   <button type="button" class="primary" :disabled="busy||working||!sweepValid" @click="generateSweep">确认创建 {{sweepPreview.batches}} 个草稿</button>
  </div>
  <div v-if="sweepResult" class="sweep-launch">
   <div class="section-head"><div><h4>{{sweepStartState==='QUEUED'?'已提交调度队列':sweepStartState==='UNKNOWN'?'请核对实际批次状态':'实验草稿已创建'}}</h4><p>{{sweepResult.batches.length}} 批 · 最多 {{sweepResult.maxCallAttempts}} 次调用 · 输出上限 {{sweepResult.requestedOutputCap.toLocaleString()}} Token</p></div><span>{{sweepStartState==='DRAFT'?'待授权':sweepStartState==='QUEUED'?'已入队':'结果待确认'}}</span></div>
   <template v-if="sweepStartState==='DRAFT'"><label class="sweep-consent"><input type="checkbox" v-model="sweepConsent" :disabled="busy||working">我已核对调用预算，授权启动这些草稿，模型服务可能计费。</label><button type="button" class="primary" :disabled="busy||working||!sweepConsent" @click="startSweep">授权并启动全部批次</button></template>
   <p v-else class="info">{{sweepStartState==='QUEUED'?'已进入队列，不代表实验完成。请在评测批次查看执行状态。':'不自动重试启动，请在评测批次核对现有草稿，防止重复调用。'}}</p>
  </div>
 </div>
 </details>
 <BudgetBatchEvidencePanel :key="dataset.id+'-'+evidenceRevision" :dataset-id="dataset.id" :busy="busy||working" :policies="policies??[]" :access="budgetAccess"/>
 <DatasetRepeatPanel :key="dataset.id" :dataset-id="dataset.id" :busy="busy||working" :list="groups" :read="report" :gate="gate" :review-history="reviewHistory" :review="review"/>
 </template></template>
</section>
</template>
<style scoped>
.dataset-panel details{border:1px solid #dce5f0;padding:12px;border-radius:8px;margin:12px 0}.dataset-panel summary{cursor:pointer;font-weight:600;margin-bottom:8px}.dataset-meta{padding:12px;background:#f7f9fc;border-radius:8px;display:grid;gap:6px}.dataset-meta code{overflow-wrap:anywhere;font-size:12px}.fields{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px 16px}.batch-id{display:block;overflow-wrap:anywhere}@media(max-width:700px){.fields{grid-template-columns:1fr}}
.sweep-panel{margin-top:16px;border:1px solid #dce5f0;border-radius:12px;padding:16px;background:#fff}.sweep-panel h3{margin:0;font-size:16px}.sweep-step{font-size:12px;color:#64748b}.sweep-options{display:grid;grid-template-columns:2fr 1fr;gap:16px}.sweep-options small,.sweep-preview p{display:block;font-size:12px;color:#64748b}.sweep-preview{margin-top:14px;padding:14px;background:#f5f8fc;border-radius:10px}.sweep-metrics{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px}.sweep-metrics>div{padding:10px;background:#fff;border:1px solid #dce5f0;border-radius:8px}.sweep-metrics small{display:block;color:#64748b;font-size:11px}.sweep-metrics strong{font-size:22px;font-variant-numeric:tabular-nums;overflow-wrap:anywhere}.sweep-candidate{display:flex;justify-content:space-between;gap:8px;flex-wrap:wrap;padding:9px 0;border-bottom:1px solid #dce5f0;font-size:12px}.sweep-preview p{line-height:1.6}@media(max-width:650px){.sweep-options,.sweep-metrics{grid-template-columns:1fr}}
.sweep-launch{margin-top:14px;border:1px solid #dce5f0;border-radius:10px;padding:14px;background:#f8fafc}.sweep-launch h4{margin:0;font-size:15px}.sweep-launch .section-head{flex-wrap:wrap}.sweep-consent{display:flex!important;align-items:flex-start;gap:8px;font-size:13px;line-height:1.6;margin:12px 0}.sweep-consent input{width:auto!important;flex-shrink:0;margin:4px 0 0!important}
</style>
