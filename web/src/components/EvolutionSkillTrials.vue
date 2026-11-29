<script setup lang="ts">
import {computed,ref} from 'vue'
import AcxSelect from './AcxSelect.vue'
type Proposal={id:string,revision:number,state:string,change_type?:string,title:string}
type Trial={proposal_id:string,state:string,baseline_pass:number|null,candidate_pass:number|null,wins:number|null,losses:number|null,invalid:number|null,baseline_tokens:number|null,candidate_tokens:number|null,skill_id:string|null}
const props=defineProps<{proposals:Proposal[],models:{id:string,name:string}[],datasets:{id:string,title:string,holdoutCount:number}[],trials:Trial[],busy:boolean}>()
const emit=defineEmits<{(e:'load'):void,(e:'run',p:{id:string,revision:number,datasetId:string,modelId:string}):void,(e:'decision',p:{id:string,operation:'promote'|'rollback'}):void}>()
const candidate=ref(''),dataset=ref(''),model=ref(''),consent=ref(false)
const options=computed(()=>props.proposals.filter(p=>p.state==='APPROVED'&&p.change_type==='SKILL'&&!props.trials.some(t=>t.proposal_id===p.id)).map(p=>({value:p.id,label:p.title})))
const datasets=computed(()=>props.datasets.filter(d=>d.holdoutCount>=3).map(d=>({value:d.id,label:d.title})))
const models=computed(()=>props.models.map(m=>({value:m.id,label:m.name})))
const labels:Record<string,string>={RUNNING:'运行中或未确认中断',ELIGIBLE:'符合试点门槛',NOT_ELIGIBLE:'未通过门槛',INTERRUPTED:'执行中断',PROMOTED:'已创建实验技能',ROLLED_BACK:'已停用'}
function start(){const p=props.proposals.find(p=>p.id===candidate.value);if(!p||!consent.value||!datasets.value.some(d=>d.value===dataset.value)||!models.value.some(m=>m.value===model.value))return;consent.value=false;emit('run',{id:p.id,revision:p.revision,datasetId:dataset.value,modelId:model.value})}
function decide(t:Trial,operation:'promote'|'rollback'){if(window.confirm(operation==='promote'?'创建默认停用的实验技能？需在技能中心人工检查再启用。':'停用该实验技能？已发出的请求不能撤回。'))emit('decision',{id:t.proposal_id,operation})}
</script>
<template>
<section class="panel evolution-trials">
 <div class="section-head"><div><h2>隔离测试与技能晋级</h2><p>固定同一模型、每次256词元输出上限，比较留出集前三题。标准答案仅用于服务端评分。</p></div><button class="secondary" :disabled="busy" @click="emit('load')">读取测试集与记录</button></div>
 <div class="trial-fields"><label>已批准技能候选<AcxSelect v-model="candidate" :options="options" placeholder="选择候选" :disabled="busy"/></label><label>留出测试集<AcxSelect v-model="dataset" :options="datasets" placeholder="选择至少三题的测试集" :disabled="busy"/></label><label>测试模型<AcxSelect v-model="model" :options="models" placeholder="选择模型" :disabled="busy"/></label></div>
 <p v-if="!datasets.length">请在评测实验室创建含至少三道留出题的测试集，再读取记录。</p>
 <label class="trial-consent"><input type="checkbox" v-model="consent" :disabled="busy"/>确认最多六次真实模型调用，可能产生费用；题目与候选指令将发送至所选模型。</label>
 <button class="primary" :disabled="busy||!consent||!options.some(o=>o.value===candidate)||!datasets.some(o=>o.value===dataset)||!models.some(o=>o.value===model)" @click="start">执行隔离对照测试</button>
 <p>试点门槛：三对结果有效、至少一题改善、无退步。小样本不证明普遍能力或同账单成本。每个候选只允许一次实验，不自动重试。</p>
 <article v-for="t in trials" :key="t.proposal_id" class="trial-result"><div class="section-head"><h3>{{proposals.find(p=>p.id===t.proposal_id)?.title||t.proposal_id}}</h3><span>{{labels[t.state]||'待核实'}}</span></div><div class="trial-fields"><span>基线通过：{{t.baseline_pass??'未知'}} / 3</span><span>候选通过：{{t.candidate_pass??'未知'}} / 3</span><span>改善 {{t.wins??'未知'}} · 退步 {{t.losses??'未知'}} · 异常 {{t.invalid??'未知'}}</span></div><p>实际词元：基线 {{t.baseline_tokens??'未知'}}；候选 {{t.candidate_tokens??'未知'}}</p><button v-if="t.state==='ELIGIBLE'" class="primary" :disabled="busy" @click="decide(t,'promote')">创建实验技能</button><button v-if="t.state==='PROMOTED'" class="secondary" :disabled="busy" @click="decide(t,'rollback')">回滚并停用</button></article>
</section>
</template>
<style scoped>
.trial-fields{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:16px}.trial-fields label{margin:6px 0}.trial-consent{display:flex;align-items:center;gap:8px;line-height:1.6}.trial-consent input{width:auto;margin:0}.trial-result{border-top:1px solid var(--border);padding-top:18px;margin-top:18px}.trial-result p{margin:12px 0}@media(max-width:850px){.trial-fields{grid-template-columns:1fr}}
</style>
