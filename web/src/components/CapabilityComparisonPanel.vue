<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import AcxSelect from './AcxSelect.vue'
type Model={id:string,name:string,type:string}
type Attempt={content:string,status:string,exactMatch:boolean|null,tokens:number|null,latencyMs:number,skills:string[],stages:string[],error:string|null,calls:number|null}
export type CapabilityReport={modelId:string,fingerprint:string,maxOutputTokens:number,attemptedPaths:number,baseline:Attempt,enhanced:Attempt,outcome:string,reflection:boolean,enhancedPerCallCap:number,maxCallAttempts:number,referenceModelId:string|null,reference:Attempt|null}
const props=defineProps<{models:Model[],initialModel:string,initialQuestion:string,busy:boolean,result:CapabilityReport|null,uncertain:boolean}>()
const emit=defineEmits<{(e:'run',p:{modelId:string,question:string,maxOutputTokens:number,expected:string|null,confirmed:boolean,reflection:boolean,referenceModelId:string|null}):void,(e:'models'):void}>()
const model=ref(props.initialModel),question=ref(props.initialQuestion),expected=ref(''),budget=ref('512'),confirmed=ref(false),reflection=ref(false),referenceModel=ref('')
const options=computed(()=>props.models.map(m=>({value:m.id,label:m.name,description:m.type==='LOCAL'?'本地模型':'云端模型'})))
const referenceOptions=computed(()=>[{value:'',label:'不使用参考模型'},...options.value.filter(m=>m.value!==model.value)])
watch(model,v=>{if(referenceModel.value===v)referenceModel.value=''})
watch([model,question,budget,expected,reflection,referenceModel],()=>{confirmed.value=false})
const maxCalls=computed(()=>(reflection.value?3:2)+(referenceModel.value?1:0))
const budgets=[128,256,512,1024].map(n=>({value:String(n),label:n+' 词元'}))
watch(()=>props.models,()=>{if(!props.models.some(m=>m.id===model.value))model.value=props.models[0]?.id||''},{immediate:true})
const labels:Record<string,string>={IMPROVED:'本题增强改善',REGRESSED:'本题增强退步',TIE:'本题评分相同',MANUAL_REVIEW:'请人工比较',INCONCLUSIVE:'结果无法比较'}
const cards=computed(()=>props.result?[{title:'原始模型',data:props.result.baseline},{title:'认知增强',data:props.result.enhanced},...(props.result.reference?[{title:'参考模型',data:props.result.reference}]:[])]:[])
const canRun=computed(()=>!props.busy&&!props.uncertain&&confirmed.value&&!!question.value.trim()&&props.models.some(m=>m.id===model.value)&&(!referenceModel.value||props.models.some(m=>m.id===referenceModel.value)))
function run(){if(!canRun.value)return;confirmed.value=false;emit('run',{modelId:model.value,question:question.value,maxOutputTokens:Number(budget.value),expected:expected.value.trim()?expected.value:null,confirmed:true,reflection:reflection.value,referenceModelId:referenceModel.value||null})}
</script>
<template>
<section class="capability-page">
 <div class="capability-intro"><div><h2>同一个模型，两种运行方式</h2><p>输入一个真实问题，直接观察基础模型与认知增强后的回答、技能、耗时及实际用量。</p></div><button v-if="!models.length" class="primary" @click="emit('models')">接入模型</button></div>
 <section class="panel capability-form">
  <div class="capability-fields"><label>测试模型<AcxSelect v-model="model" :options="options" aria-label="对照模型" placeholder="选择模型" :disabled="busy"/></label><label>每路径输出上限<AcxSelect v-model="budget" :options="budgets" aria-label="输出上限" :disabled="busy"/></label></div>
  <div class="capability-fields capability-extra"><label>参考模型（可选）<AcxSelect v-model="referenceModel" :options="referenceOptions" aria-label="参考模型" :disabled="busy"/></label><label class="reflect-option"><input type="checkbox" v-model="reflection" :disabled="busy"/>反思增强（生成、复核；两次分配同一路径预算）</label></div>
  <label for="capability-question">问题或任务</label><textarea id="capability-question" v-model="question" :disabled="busy" maxlength="8000" rows="4" placeholder="输入需要模型解决的问题"/>
  <details class="capability-expected"><summary>设置精确答案（可选）</summary><label for="capability-expected">仅服务端评分，不发送给模型</label><textarea id="capability-expected" v-model="expected" :disabled="busy" maxlength="2000" rows="2"/></details>
  <div class="capability-footer"><label><input type="checkbox" v-model="confirmed" :disabled="busy"/>确认向所选模型发送问题，最多 {{maxCalls}} 次调用，可能产生费用。</label><button class="primary" :disabled="!canRun" @click="run">运行能力对照</button></div>
  <p v-if="uncertain" class="capability-warning">上次请求结果不确定，请通过运行记录核实后再解除提交限制。</p>
 </section>
 <section class="capability-results" aria-label="能力对照结果">
  <header v-if="result" class="capability-summary"><h3>{{labels[result.outcome]||'待核实'}}</h3><span>{{result.modelId}}，每路径上限 {{result.maxOutputTokens}} 词元</span></header>
  <div class="capability-pair" :class="{'three-way':cards.length===3}">
   <article v-for="card in cards" :key="card.title" class="panel capability-answer"><header><h3>{{card.title}}</h3><span>{{card.data.status==='COMPLETE'?'已返回':'未完整返回'}}</span></header><p v-if="card.data.exactMatch!==null">{{card.data.exactMatch?'精确匹配通过':'精确匹配未通过'}}</p><div class="capability-output">{{card.data.content||card.data.error||'无可用输出'}}</div><div class="capability-metrics"><span>调用 <b>{{card.data.calls??'未知'}}</b></span><span>用量 <b>{{card.data.tokens??'未知'}}</b></span><span>耗时 <b>{{(card.data.latencyMs/1000).toFixed(2)}} 秒</b></span></div><details v-if="card.data.stages.length"><summary>执行过程</summary><p v-for="(stage,i) in card.data.stages" :key="i">{{stage}}</p></details><p v-if="card.data.skills.length">使用技能：{{card.data.skills.join('、')}}</p></article>
   <article v-if="!result" v-for="name in ['原始模型','认知增强']" :key="name" class="panel capability-answer"><header><h3>{{name}}</h3></header><div class="capability-placeholder">{{busy?'正在执行真实推理…':'运行后显示真实回答'}}</div></article>
  </div>
  <p class="capability-boundary">直接推理、技能增强及可选反思使用相同的每路径输出上限；反思时两次调用各使用一半上限。可选参考模型独立回答，不参与增强。输入用量、账单成本可能不同；单题表现不能证明普遍智能提升。</p>
 </section>
</section>
</template>
<style scoped>
.capability-page{display:grid;gap:16px;min-width:0}.capability-intro{display:flex;align-items:center;justify-content:space-between;gap:16px;padding:6px 0}.capability-intro h2{font-size:20px;color:light-dark(#172b47,var(--night-ink));letter-spacing:0}.capability-intro p{font-size:14px;color:light-dark(#64748b,var(--night-muted));margin-top:6px;line-height:1.7}.capability-form,.capability-answer{margin:0;padding:20px}.capability-fields{display:grid;grid-template-columns:minmax(0,2fr) minmax(160px,1fr);gap:16px}.capability-fields label{margin:0}.capability-expected{margin:12px 0}.capability-expected summary{cursor:pointer;color:light-dark(#526783,var(--night-muted))}.capability-footer{display:flex;align-items:center;justify-content:space-between;gap:14px;border-top:1px solid var(--border);padding-top:12px}.capability-footer label{display:flex;align-items:flex-start;gap:8px;font-size:13px;font-weight:400;margin:0}.capability-footer input{width:auto;margin:4px 0 0}.capability-results{display:grid;gap:12px}.capability-summary{display:flex;justify-content:space-between;gap:8px;align-items:center}.capability-summary span{font-size:13px;color:light-dark(#64748b,var(--night-muted));overflow-wrap:anywhere}.capability-pair{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px}.capability-answer header{display:flex;justify-content:space-between;align-items:center;gap:8px;border-bottom:1px solid var(--border);padding-bottom:12px}.capability-answer header span{color:light-dark(#64748b,var(--night-muted));font-size:12px}.capability-output{white-space:pre-wrap;overflow-wrap:anywhere;font-size:15px;line-height:1.85;min-height:180px;padding:16px 0}.capability-placeholder{display:grid;place-items:center;min-height:200px;color:light-dark(#718096,var(--night-muted))}.capability-metrics{display:flex;gap:20px;border-top:1px solid var(--border);padding:12px 0;font-size:13px;color:light-dark(#64748b,var(--night-muted));flex-wrap:wrap}.capability-metrics b{color:light-dark(#24364e,var(--night-ink))}.capability-answer details summary{cursor:pointer;color:light-dark(#425776,var(--night-muted));font-size:13px}.capability-answer details p{margin:5px 0;overflow-wrap:anywhere}.capability-boundary,.capability-warning{font-size:13px;color:light-dark(#64748b,var(--night-muted));line-height:1.65}.capability-warning{color:light-dark(#a04435,var(--night-red))}@media(max-width:850px){.capability-pair,.capability-fields{grid-template-columns:1fr}.capability-footer,.capability-summary{align-items:stretch;flex-direction:column}.capability-intro{align-items:flex-start;flex-direction:column}}
.capability-extra{margin-top:14px}.capability-extra .reflect-option{display:flex;align-items:center;gap:8px;line-height:1.65;font-weight:500}.reflect-option input{width:auto;margin:0}.capability-pair.three-way{grid-template-columns:repeat(3,minmax(0,1fr))}@media(max-width:1150px){.capability-pair.three-way{grid-template-columns:1fr}} 
</style>
