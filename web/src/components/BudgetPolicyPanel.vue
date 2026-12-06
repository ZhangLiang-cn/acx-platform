<script setup lang="ts">
import {ref,computed,onUnmounted} from 'vue'
import BudgetTrialPanel from './BudgetTrialPanel.vue'
import BudgetPilotPanel from './BudgetPilotPanel.vue'
import type {BudgetPolicy,BudgetCreate,BudgetSelection,BudgetSwitch,BudgetEvent,BudgetTrialRequest,BudgetTrialStored,BudgetTrialAccess,BudgetPilotAccess} from '../budget-policy'
const props=defineProps<{busy:boolean,list:()=>Promise<BudgetPolicy[]>,current:()=>Promise<BudgetSelection>,history:()=>Promise<BudgetEvent[]>,create:(data:BudgetCreate)=>Promise<BudgetPolicy>,activate:(data:BudgetSwitch)=>Promise<BudgetSelection>,models:{id:string,name:string}[],trial:(input:BudgetTrialRequest)=>Promise<BudgetTrialStored>,trialAccess:BudgetTrialAccess,pilotAccess:BudgetPilotAccess}>()
const policies=ref<BudgetPolicy[]|null>(null),state=ref<BudgetSelection|null>(null),events=ref<BudgetEvent[]>([]),title=ref(''),low=ref(256),medium=ref(768),high=ref(1536),target=ref(''),note=ref(''),consent=ref(false),working=ref(false),error=ref(''),notice=ref('')
let generation=0
onUnmounted(()=>generation++)
const valid=computed(()=>!!title.value.trim()&&[low.value,medium.value,high.value].every(Number.isInteger)&&low.value>=32&&low.value<=medium.value&&medium.value<=high.value&&high.value<=2048)
async function work(task:(ticket:number)=>Promise<void>){if(working.value||props.busy)return;const ticket=++generation;working.value=true;error.value='';notice.value='';try{await task(ticket)}catch(e){if(ticket===generation)error.value=e instanceof Error?e.message:'策略操作失败'}finally{if(ticket===generation)working.value=false}}
function refresh(){return work(async ticket=>{const [p,s,h]=await Promise.all([props.list(),props.current(),props.history()]);if(ticket===generation){policies.value=p;state.value=s;events.value=h;target.value=s.activeId??'';consent.value=false}})}
function create(){if(!valid.value)return;return work(async ticket=>{const saved=await props.create({title:title.value,low:low.value,medium:medium.value,high:high.value});if(ticket!==generation)return;policies.value=[saved,...(policies.value??[])];title.value='';notice.value='实验版本已创建，未启用。'})}
function change(){if(!state.value||!note.value.trim()||(target.value&&!consent.value)||!window.confirm(target.value?'启用未验证的实验策略？将影响后续所有选择自动预算的增强请求。':'恢复默认预算基线？'))return;return work(async ticket=>{const saved=await props.activate({targetId:target.value||null,expectedRevision:state.value!.revision,experimentalConsent:consent.value,note:note.value});if(ticket!==generation)return;state.value=saved;note.value='';consent.value=false;notice.value=saved.activeId?'实验策略已启用；不代表收益已验证。':'默认基线已恢复。';try{const h=await props.history();if(ticket===generation)events.value=h}catch{if(ticket===generation)error.value='状态已更新，历史刷新失败。'}})}
</script>
<template>
<section class="panel budget-policy">
<div class="section-head"><div><h2>自适应预算策略版本</h2><p>不可变策略 · 手动实验启用 · 原子回滚</p></div><button class="secondary" type="button" :disabled="busy||working" @click="refresh">读取策略状态</button></div>
<p class="info">仅影响增强模式中选择自动预算的请求；固定预算不变。低、中、高分别分配单次输出上限，二次审查可能追加一次调用。实验版本未经独立验证，不自动依据旧评测上线。</p>
<p v-if="error" role="alert" class="error">{{error}}</p><p v-if="notice" role="status" class="info">{{notice}}</p>
<template v-if="state">
<div class="active-summary"><strong>{{state.policy?.title||'默认基线'}}</strong><small>状态版本 {{state.revision}} · {{state.activeId?'实验中':'基线'}}</small><span>{{state.policy?.low??512}} / {{state.policy?.medium??1024}} / {{state.policy?.high??2048}} Token</span></div>
<details><summary>创建实验版本</summary><label>版本名称<input v-model="title" maxlength="120" :disabled="busy||working"></label><div class="budget-fields"><label>低复杂度<input type="number" min="32" max="2048" v-model.number="low" :disabled="busy||working"></label><label>中复杂度<input type="number" min="32" max="2048" v-model.number="medium" :disabled="busy||working"></label><label>高复杂度<input type="number" min="32" max="2048" v-model.number="high" :disabled="busy||working"></label></div><button type="button" class="secondary" :disabled="busy||working||!valid" @click="create">保存不可变版本</button></details>
<label>切换目标<select v-model="target" :disabled="busy||working" @change="consent=false"><option value="">默认基线（回滚）</option><option v-for="p in policies??[]" :key="p.id" :value="p.id">{{p.title}} · {{p.low}} / {{p.medium}} / {{p.high}}</option></select></label><label>变更原因<input v-model="note" maxlength="500" :disabled="busy||working"></label><label v-if="target" class="consent"><input type="checkbox" v-model="consent" :disabled="busy||working">我确认这是未经收益验证的实验策略，并授权全局自动预算切换。</label><button type="button" class="primary" :disabled="busy||working||!note.trim()||!!target&&!consent||(target||null)===state.activeId" @click="change">{{target?'启用实验版本':'回滚至默认基线'}}</button>
<div v-if="events.length" class="events"><h3>策略变更历史</h3><article v-for="event in events" :key="event.revision"><strong>v{{event.revision}} · {{event.activeId?'实验策略':'默认基线'}}</strong><small>{{event.createdAt}} · {{event.activeId??'baseline'}}</small><p>{{event.note}}</p></article></div>
<BudgetPilotPanel :models="models" :busy="busy||working" :access="pilotAccess"/>
<BudgetTrialPanel :policies="policies??[]" :models="models" :busy="busy||working" :trial="trial" :access="trialAccess"/>
</template>
</section>
</template>
<style scoped>
.active-summary{display:grid;gap:6px;background:light-dark(#f7f9fc,var(--night-subtle));border:1px solid light-dark(#dce5f0,var(--night-border));padding:14px;border-radius:8px;margin:12px 0}.active-summary small,.events small{color:light-dark(#65758b,var(--night-muted))}.budget-fields{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px}.budget-policy details{padding:12px;border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:8px;margin-bottom:12px}.budget-policy summary{cursor:pointer;font-weight:600}.consent{display:flex;align-items:center;gap:8px}.consent input{width:auto;margin:0}.events article{padding:10px;border-bottom:1px solid light-dark(#dce5f0,var(--night-border));overflow-wrap:anywhere}.events small{display:block}@media(max-width:700px){.budget-fields{grid-template-columns:1fr}}
</style>
