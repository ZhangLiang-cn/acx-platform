<script setup lang="ts">
import {ref,computed,watch,onUnmounted} from 'vue'
import type {EqualBudgetRequest,EqualBudgetReport,Stage} from '../equal-budget'
const props=defineProps<{models:{id:string,name:string}[],busy:boolean,run:(input:EqualBudgetRequest)=>Promise<EqualBudgetReport>}>()
const model=ref(''),question=ref(''),expected=ref(''),budget=ref(128),consent=ref(false),running=ref(false),error=ref(''),result=ref<EqualBudgetReport|null>(null)
let generation=0
watch([model,question,expected,budget],()=>{generation++;result.value=null;error.value='';consent.value=false})
onUnmounted(()=>{generation++})
const valid=computed(()=>props.models.some(m=>m.id===model.value)&&!!question.value.trim()&&!!expected.value.trim()&&consent.value)
const cap=computed(()=>Math.floor(budget.value/2)+2*Math.ceil(budget.value/2))
async function execute(){
 if(running.value||props.busy||!valid.value)return
 const ticket=++generation;running.value=true;consent.value=false;error.value='';result.value=null
 try{const data=await props.run({modelId:model.value,question:question.value,expected:expected.value,totalOutputBudget:budget.value,consent:true});if(ticket===generation)result.value=data}
 catch(e){if(ticket===generation)error.value=(e instanceof Error?e.message:'评测失败')+'；请求可能已经产生费用，请核实后再执行。'}
 finally{running.value=false}
}
const rows=computed<{label:string,stage:Stage|null}[]>(()=>result.value?[{label:'共享首次回答',stage:result.value.initial},{label:'验证反馈',stage:result.value.feedback},{label:'盲复核',stage:result.value.blind}]:[])
function exportReport(){
 if(!result.value||!window.confirm('导出包含模型回答、配置指纹和用量的实验报告？请妥善保管。'))return
 const url=URL.createObjectURL(new Blob([JSON.stringify({request:{modelId:model.value,question:question.value,expected:expected.value,totalOutputBudget:budget.value},report:result.value},null,2)],{type:'application/json'}))
 const a=document.createElement('a');a.href=url;a.download='acx-equal-budget.json';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000)
}
</script>
<template>
<section class="panel equal-budget"><div class="section-head"><div><h2>等输出预算对照实验</h2><p>共享首次回答，两条复核路径使用相同的输出预算。标准答案仅在服务端比对，反馈分支接收通过或未通过信号。</p></div><span class="tag">实验协议</span></div>
<label>实验模型<select v-model="model" :disabled="busy||running"><option value="">请选择模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label>
<label>测试题<textarea v-model="question" rows="3" maxlength="8000" :disabled="busy||running"/></label><label>标准答案<input v-model="expected" maxlength="2000" :disabled="busy||running"></label>
<label>每路径总输出预算<select v-model.number="budget" :disabled="busy||running"><option v-for="v in [64,128,256,512,1024]" :key="v" :value="v">{{v}} Token</option></select></label>
<div class="cap-grid"><div><small>首次回答上限</small><strong>{{Math.floor(budget/2)}}</strong></div><div><small>各分支复核上限</small><strong>{{Math.ceil(budget/2)}}</strong></div><div><small>整次实验输出上限</small><strong>{{cap}}</strong></div></div>
<p class="info">最多三次模型调用。等输出上限不等于实际 Token 或费用相同；标准答案反馈仅用于实验，不能视为生产环境的独立验证。</p>
<label class="consent"><input v-model="consent" type="checkbox" :disabled="busy||running">确认发送题目并授权本次模型调用</label>
<button type="button" class="primary" :disabled="busy||running||!valid" @click="execute">{{running?'实验执行中…':'执行等预算实验'}}</button>
<p v-if="error" class="error" role="alert">{{error}}</p>
<div v-if="result" class="result-area"><div class="section-head"><div><h3>{{result.status==='COMPARABLE'?'两条复核路径均返回有效结果':'实验无法完整比较'}}</h3><p>尝试调用 {{result.attemptedCalls}} 次 · 整体实际 Token {{result.experimentTokens??'未知'}} · {{result.protocol}}</p></div><button type="button" class="secondary" @click="exportReport">导出实验 JSON</button></div>
<div class="result-grid"><article v-for="row in rows" :key="row.label"><h4>{{row.label}}</h4><template v-if="row.stage"><span class="tag">{{row.stage.outcome==='PASSED'?'通过':row.stage.outcome==='ANSWER_MISMATCH'?'答案不匹配':row.stage.outcome}}</span><p>Token {{row.stage.tokens??'未知'}} · 输出 {{row.stage.completionTokens??'未知'}}</p><pre>{{row.stage.output||'无输出'}}</pre><p v-if="row.stage.error" class="error">{{row.stage.error}}</p></template><p v-else>未执行</p></article></div>
<p>路径累计 Token（含共享首次回答）：验证反馈 {{result.feedbackPathTokens??'未知'}} / 盲复核 {{result.blindPathTokens??'未知'}}。两路径不可相加当作整次实际消耗。</p><p class="gateway-note">本结果仅保留于当前页面，可导出独立报告，不混入历史协议统计。</p></div>
</section>
</template>
<style scoped>
.cap-grid,.result-grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px;margin:12px 0}.cap-grid>div,.result-grid article{border:1px solid #dce5f0;padding:12px;border-radius:8px;background:#f7f9fc;min-width:0}.cap-grid small,.cap-grid strong{display:block}.cap-grid strong{font-size:22px}.consent{display:flex;align-items:center;gap:8px}.consent input{width:auto;margin:0}.result-area{margin-top:18px}.result-grid pre{white-space:pre-wrap;overflow-wrap:anywhere;max-height:240px;overflow:auto}.result-grid h4{margin:0 0 8px}@media(max-width:850px){.cap-grid,.result-grid{grid-template-columns:1fr}}
</style>
