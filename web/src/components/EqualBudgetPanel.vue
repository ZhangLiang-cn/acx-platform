<script setup lang="ts">
import {ref,computed,watch,onUnmounted} from 'vue'
import type {EqualBudgetRequest,EqualBudgetStored,EqualBudgetSummary,Stage} from '../equal-budget'
const props=defineProps<{models:{id:string,name:string}[],busy:boolean,run:(input:EqualBudgetRequest)=>Promise<EqualBudgetStored>,list:(page:number)=>Promise<EqualBudgetSummary[]>,read:(id:string)=>Promise<EqualBudgetStored>,remove:(id:string)=>Promise<unknown>}>()
const model=ref(''),question=ref(''),expected=ref(''),budget=ref(128),consent=ref(false),running=ref(false),error=ref(''),stored=ref<EqualBudgetStored|null>(null)
const result=computed(()=>stored.value?.report??null)
const history=ref<EqualBudgetSummary[]|null>(null),page=ref(0),historyBusy=ref(false),historyError=ref('')
let historyTicket=0
let generation=0
watch([model,question,expected,budget],()=>{generation++;stored.value=null;error.value='';consent.value=false})
onUnmounted(()=>{generation++;historyTicket++})
const valid=computed(()=>props.models.some(m=>m.id===model.value)&&!!question.value.trim()&&!!expected.value.trim()&&consent.value)
const cap=computed(()=>Math.floor(budget.value/2)+2*Math.ceil(budget.value/2))
async function execute(){
 if(running.value||historyBusy.value||props.busy||!valid.value)return
 const ticket=++generation;running.value=true;consent.value=false;error.value='';stored.value=null
 try{const data=await props.run({modelId:model.value,question:question.value,expected:expected.value,totalOutputBudget:budget.value,consent:true});if(ticket===generation){stored.value=data;history.value=null;page.value=0}}
 catch(e){if(ticket===generation)error.value=(e instanceof Error?e.message:'评测失败')+'；请求可能已经产生费用，请核实后再执行。'}
 finally{running.value=false}
}
const rows=computed<{label:string,stage:Stage|null}[]>(()=>result.value?[{label:'共享首次回答',stage:result.value.initial},{label:'验证反馈',stage:result.value.feedback},{label:'盲复核',stage:result.value.blind}]:[])
async function historyAction(work:(ticket:number)=>Promise<void>){
 if(historyBusy.value||running.value||props.busy)return
 const ticket=++historyTicket;historyBusy.value=true;historyError.value=''
 try{await work(ticket)}catch(e){if(ticket===historyTicket)historyError.value=e instanceof Error?e.message:'历史记录操作失败'}
 finally{if(ticket===historyTicket)historyBusy.value=false}
}
function loadHistory(target=0){
 if(target<0||target>200)return
 return historyAction(async ticket=>{const rows=await props.list(target);if(ticket===historyTicket){history.value=rows;page.value=target}})
}
function openHistory(id:string){
 return historyAction(async ticket=>{const data=await props.read(id);if(ticket===historyTicket)stored.value=data})
}
function removeHistory(id:string){
 if(!window.confirm('永久删除该实验记录？已导出的文件不会删除。'))return
 return historyAction(async ticket=>{
  await props.remove(id)
  if(ticket!==historyTicket)return
  if(stored.value?.id===id)stored.value=null
  history.value=history.value?.filter(row=>row.id!==id)??null
  const rows=await props.list(page.value)
  if(ticket===historyTicket)history.value=rows
 })
}
function exportReport(){
 if(!stored.value||!window.confirm('导出包含模型回答、配置指纹和用量的实验报告？请妥善保管。'))return
 const url=URL.createObjectURL(new Blob([JSON.stringify(stored.value,null,2)],{type:'application/json'}))
 const a=document.createElement('a');a.href=url;a.download='acx-equal-budget-'+stored.value.id+'.json';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000)
}
</script>
<template>
<section class="panel equal-budget"><div class="section-head"><div><h2>等输出预算对照实验</h2><p>共享首次回答，两条复核路径使用相同的输出预算。标准答案仅在服务端比对，反馈分支接收通过或未通过信号。</p></div><span class="tag">实验协议</span></div>
<label>实验模型<select v-model="model" :disabled="busy||running||historyBusy"><option value="">请选择模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label>
<label>测试题<textarea v-model="question" rows="3" maxlength="8000" :disabled="busy||running||historyBusy"/></label><label>标准答案<input v-model="expected" maxlength="2000" :disabled="busy||running||historyBusy"></label>
<label>每路径总输出预算<select v-model.number="budget" :disabled="busy||running||historyBusy"><option v-for="v in [64,128,256,512,1024]" :key="v" :value="v">{{v}} Token</option></select></label>
<div class="cap-grid"><div><small>首次回答上限</small><strong>{{Math.floor(budget/2)}}</strong></div><div><small>各分支复核上限</small><strong>{{Math.ceil(budget/2)}}</strong></div><div><small>整次实验输出上限</small><strong>{{cap}}</strong></div></div>
<p class="info">最多三次模型调用。等输出上限不等于实际 Token 或费用相同；标准答案反馈仅用于实验，不能视为生产环境的独立验证。</p>
<label class="consent"><input v-model="consent" type="checkbox" :disabled="busy||running||historyBusy">确认发送题目、授权模型调用，并将题目、标准答案及结果保存到服务器数据库（未加密，请勿输入敏感资料）</label>
<button type="button" class="primary" :disabled="busy||running||historyBusy||!valid" @click="execute">{{running?'实验执行中…':'执行等预算实验'}}</button>
<p v-if="error" class="error" role="alert">{{error}}</p>
<div class="history-area"><div class="section-head"><div><h3>实验历史</h3><p>独立协议归档，按时间倒序，每页最多 50 条。读取历史不调用模型。</p></div><button type="button" class="secondary" :disabled="busy||running||historyBusy" @click="loadHistory(0)">读取实验历史</button></div>
<p v-if="historyError" class="error" role="alert">{{historyError}}</p>
<template v-if="history!==null"><p v-if="!history.length">当前页无实验记录。</p><div v-for="row in history" :key="row.id" class="history-row"><div><strong>{{row.modelId}} · {{row.perPathOutputCap}} Token</strong><small>{{row.createdAt}} · {{row.status}} · {{row.attemptedCalls??'未知'}} 次尝试</small></div><div class="actions"><button type="button" class="secondary" :disabled="busy||running||historyBusy" @click="openHistory(row.id)">查看</button><button type="button" class="text-danger" :disabled="busy||running||historyBusy" @click="removeHistory(row.id)">删除</button></div></div><div class="actions"><button type="button" class="secondary" :disabled="busy||running||historyBusy||page===0" @click="loadHistory(page-1)">上一页</button><span>第 {{page+1}} 页</span><button type="button" class="secondary" :disabled="busy||running||historyBusy||history.length<50||page===200" @click="loadHistory(page+1)">下一页</button></div></template></div>
<div v-if="result&&stored" class="result-area"><div class="section-head"><div><h3>{{result.status==='COMPARABLE'?'两条复核路径均返回有效结果':'实验无法完整比较'}}</h3><p>尝试调用 {{result.attemptedCalls}} 次 · 整体实际 Token {{result.experimentTokens??'未知'}} · {{result.protocol}}</p></div><button type="button" class="secondary" @click="exportReport">导出实验 JSON</button></div>
<div class="info"><strong>实验 {{stored.id}}</strong><p>{{stored.createdAt}} · {{result.modelId}} · {{result.perPathOutputCap}} Token</p><p>题目：{{stored.question}}</p><p>标准答案：{{stored.expected}}</p></div><div class="result-grid"><article v-for="row in rows" :key="row.label"><h4>{{row.label}}</h4><template v-if="row.stage"><span class="tag">{{row.stage.outcome==='PASSED'?'通过':row.stage.outcome==='ANSWER_MISMATCH'?'答案不匹配':row.stage.outcome}}</span><p>Token {{row.stage.tokens??'未知'}} · 输出 {{row.stage.completionTokens??'未知'}}</p><pre>{{row.stage.output||'无输出'}}</pre><p v-if="row.stage.error" class="error">{{row.stage.error}}</p></template><p v-else>未执行</p></article></div>
<p>路径累计 Token（含共享首次回答）：验证反馈 {{result.feedbackPathTokens??'未知'}} / 盲复核 {{result.blindPathTokens??'未知'}}。两路径不可相加当作整次实际消耗。</p><p class="gateway-note">本结果已保存至独立实验历史，不混入旧协议统计；可导出或删除。</p></div>
</section>
</template>
<style scoped>
.cap-grid,.result-grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px;margin:12px 0}.cap-grid>div,.result-grid article{border:1px solid light-dark(#dce5f0,var(--night-border));padding:12px;border-radius:8px;background:light-dark(#f7f9fc,var(--night-subtle));min-width:0}.cap-grid small,.cap-grid strong{display:block}.cap-grid strong{font-size:22px}.consent{display:flex;align-items:center;gap:8px}.consent input{width:auto;margin:0}.result-area{margin-top:18px}.result-grid pre{white-space:pre-wrap;overflow-wrap:anywhere;max-height:240px;overflow:auto}.result-grid h4{margin:0 0 8px}@media(max-width:850px){.cap-grid,.result-grid{grid-template-columns:1fr}}
.history-area{border-top:1px solid light-dark(#dce5f0,var(--night-border));margin-top:20px;padding-top:16px}.history-row{display:flex;justify-content:space-between;align-items:center;gap:12px;border-bottom:1px solid light-dark(#e6ebf1,var(--night-border));padding:10px 0;flex-wrap:wrap}.history-row small{display:block;color:light-dark(#66758a,var(--night-muted));margin-top:4px}
</style>
