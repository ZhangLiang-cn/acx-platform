<script setup lang="ts">
import {ref,computed,watch,onUnmounted} from 'vue'
import BudgetTrialHistory from './BudgetTrialHistory.vue'
import type {BudgetPolicy,BudgetTrialRequest,BudgetTrialStored,BudgetTrialAccess} from '../budget-policy'
const props=defineProps<{policies:BudgetPolicy[],models:{id:string,name:string}[],busy:boolean,trial:(input:BudgetTrialRequest)=>Promise<BudgetTrialStored>,access:BudgetTrialAccess}>()
const policy=ref(''),model=ref(''),question=ref(''),expected=ref(''),consent=ref(false),running=ref(false),error=ref(''),stored=ref<BudgetTrialStored|null>(null)
const report=computed(()=>stored.value?.report??null)
const historyRevision=ref(0)
let generation=0
watch([policy,model,question,expected],()=>{generation++;stored.value=null;consent.value=false;error.value=''})
onUnmounted(()=>generation++)
const valid=computed(()=>props.policies.some(p=>p.id===policy.value)&&props.models.some(m=>m.id===model.value)&&!!question.value.trim()&&!!expected.value.trim()&&consent.value)
async function run(){
 if(!valid.value||running.value||props.busy)return
 const ticket=++generation;running.value=true;consent.value=false;stored.value=null;error.value=''
 try{const result=await props.trial({policyId:policy.value,modelId:model.value,question:question.value,expected:expected.value,consent:true});if(ticket===generation){stored.value=result;historyRevision.value++}}
 catch(e){if(ticket===generation)error.value=(e instanceof Error?e.message:'实验失败')+'；可能已产生费用，请核实后再运行。'}
 finally{running.value=false}
}
const stages=computed(()=>report.value?[{title:'默认基线',cap:report.value.baselineCap,result:report.value.baseline},{title:'候选版本',cap:report.value.candidateCap,result:report.value.candidate}]:[])
function download(){
 if(!stored.value||!window.confirm('导出包含题目、标准答案、回答及配置指纹的报告？'))return
 const url=URL.createObjectURL(new Blob([JSON.stringify(stored.value,null,2)],{type:'application/json'}))
 const link=document.createElement('a');link.href=url;link.download='acx-budget-trial-'+stored.value.id+'.json';link.click();setTimeout(()=>URL.revokeObjectURL(url),1000)
}
</script>
<template>
<section class="budget-trial" aria-label="预算策略专项对照">
 <div class="section-head"><div><h3>预算策略专项对照</h3><p>不修改活动策略。同一模型、配置及题目，两次独立调用，仅改变输出上限，随机决定调用顺序。</p></div></div>
 <label>候选版本<select v-model="policy" :disabled="busy||running"><option value="">请选择</option><option v-for="p in policies" :key="p.id" :value="p.id">{{p.title}} · {{p.low}} / {{p.medium}} / {{p.high}}</option></select></label>
 <label>模型<select v-model="model" :disabled="busy||running"><option value="">请选择</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label>
 <label>题目<textarea v-model="question" rows="3" maxlength="8000" :disabled="busy||running"/></label>
 <label>标准答案<input v-model="expected" maxlength="2000" :disabled="busy||running"></label>
 <p class="info">每次实验最多两次调用。只验证单次生成预算，不使用检索、技能或二次审查；单题结果不能证明整体收益。</p>
 <label class="consent"><input type="checkbox" v-model="consent" :disabled="busy||running">授权发送题目及两次可能计费的模型调用，并保存题目、标准答案和报告到未加密的服务器数据库</label>
 <button type="button" class="primary" :disabled="busy||running||!valid" @click="run">{{running?'实验运行中…':'运行专项实验'}}</button>
 <p v-if="error" class="error" role="alert">{{error}}</p>
 <div v-if="report&&stored"><p><strong>实验 {{stored.id}}</strong> · {{stored.createdAt}}</p><p>原始题目：{{stored.question}}</p><p>标准答案：{{stored.expected}}</p>
  <div class="section-head"><div><h4>{{report.status==='OBSERVED_PAIR'?'已取得配对观测':'结果不可比较'}}</h4><p>复杂度 {{report.complexity.level}} · {{report.order==='CANDIDATE_FIRST'?'候选先执行':'基线先执行'}} · {{report.protocol}}</p></div><button type="button" class="secondary" @click="download">导出 JSON</button></div>
  <div class="pair-grid"><article v-for="s in stages" :key="s.title"><strong>{{s.title}} · 上限 {{s.cap}} Token</strong><p>{{s.result.outcome}} · {{s.result.tokens??'未知'}} Token · {{s.result.latencyMs}} ms</p><pre>{{s.result.output||'无有效输出'}}</pre><p v-if="s.result.error" class="error">{{s.result.error}}</p></article></div>
  <p>候选减去基线的实际 Token 差：{{report.tokenDelta??'未知'}}；整次用量：{{report.totalTokens??'未知'}}。截断不是通过，未知用量不是零。</p>
  <p>报告已独立归档，不构成自动晋级依据。</p>
 </div>
 <BudgetTrialHistory :key="policy+'-'+historyRevision" :policy-id="policy" :busy="busy||running" :access="access" @open="stored=$event" @removed="stored?.id===$event&&(stored=null)"/>
</section>
</template>
<style scoped>
.budget-trial{margin-top:20px;padding:16px;border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:8px;background:light-dark(#f7f9fc,var(--night-subtle))}.consent{display:flex;gap:8px;align-items:center}.consent input{width:auto;margin:0}.pair-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}.pair-grid article{background:var(--acx-surface);border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:8px;padding:12px;min-width:0}.pair-grid pre{white-space:pre-wrap;overflow-wrap:anywhere;max-height:240px;overflow:auto}@media(max-width:700px){.pair-grid{grid-template-columns:1fr}}
</style>
