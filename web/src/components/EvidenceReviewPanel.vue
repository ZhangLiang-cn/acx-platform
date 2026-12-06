<script setup lang="ts">
import {ref,onUnmounted} from 'vue'
import type {EvidenceGate,EvidenceReview,EvidenceReviewRequest} from '../evaluation-dataset'
const props=defineProps<{datasetId:string,groupId:string,busy:boolean,gate:(id:string,group:string)=>Promise<EvidenceGate>,history:(id:string,group:string)=>Promise<EvidenceReview[]>,review:(id:string,group:string,input:EvidenceReviewRequest)=>Promise<EvidenceReview>}>()
const data=ref<EvidenceGate|null>(null),events=ref<EvidenceReview[]|null>(null),working=ref(false),error=ref(''),note=ref('')
let generation=0
onUnmounted(()=>generation++)
const labels:Record<string,string>={CONSISTENT_HOLDOUT:'同配置留出集',TEN_DISTINCT_QUESTIONS:'至少10道不同题目',TWO_REPEATS:'至少2轮重复',FULL_VALID_COVERAGE:'计划题次全部有效',FIVE_POINT_GAIN:'平均通过率提升至少5个百分点',FULL_TOKEN_COVERAGE:'双侧 Token 完整记录',TOKEN_PER_SUCCESS_NOT_HIGHER:'单位成功 Token 不高于对照'}
async function work(fn:(ticket:number)=>Promise<void>){
 if(working.value||props.busy)return
 const ticket=++generation;working.value=true;error.value=''
 try{await fn(ticket)}catch(e){if(ticket===generation)error.value=e instanceof Error?e.message:'审核操作失败'}
 finally{if(ticket===generation)working.value=false}
}
function refresh(){return work(async ticket=>{
 const [g,h]=await Promise.all([props.gate(props.datasetId,props.groupId),props.history(props.datasetId,props.groupId)])
 if(ticket===generation){data.value=g;events.value=h}
})}
function decide(decision:EvidenceReviewRequest['decision']){
 if(!note.value.trim()||!data.value||(decision==='ACCEPT_EVIDENCE'&&!data.value.eligible)||!window.confirm('保存不可变审核记录？这不会发布或修改生产策略。'))return
 return work(async ticket=>{
  const saved=await props.review(props.datasetId,props.groupId,{decision,note:note.value})
  if(ticket!==generation)return
  data.value=saved.snapshot;events.value=[saved,...(events.value??[])].slice(0,20);note.value=''
  try{const h=await props.history(props.datasetId,props.groupId);if(ticket===generation)events.value=h}catch{if(ticket===generation)error.value='审核已保存，历史刷新失败，请重新读取。'}
 })
}
</script>
<template>
<section class="review-panel" aria-label="留出集证据审核">
 <div class="section-head"><div><h3>留出集证据审核</h3><p>版本化门禁与人工审核；仅评价实验资料，不改变生产配置。</p></div><button type="button" class="secondary" :disabled="busy||working" @click="refresh">读取审核门禁</button></div>
 <p v-if="error" role="alert" class="error">{{error}}</p>
 <template v-if="data">
 <p class="info">{{data.eligible?'符合本版描述性证据审核门槛':'证据不足，禁止通过'}} · {{data.policy}}。门槛不代表统计显著性或生产收益。</p>
 <div class="checks"><div v-for="check in data.checks" :key="check.code"><span>{{labels[check.code]||check.code}}</span><strong :class="check.passed?'pass':'blocked'">{{check.passed?'满足':'未满足'}}</strong></div></div>
 <label>人工审核意见<textarea v-model="note" rows="2" maxlength="1000" :disabled="busy||working"/></label>
 <div class="actions"><button class="primary" type="button" :disabled="busy||working||!data.eligible||!note.trim()" @click="decide('ACCEPT_EVIDENCE')">接受证据</button><button class="secondary" type="button" :disabled="busy||working||!note.trim()" @click="decide('REJECT_EVIDENCE')">驳回证据</button></div>
 </template>
 <div v-if="events?.length"><h4>最近审核记录</h4><article v-for="event in events" :key="event.id"><strong>{{event.decision==='ACCEPT_EVIDENCE'?'接受证据':'驳回证据'}}</strong><small>{{event.createdAt}} · {{event.snapshot.policy}}</small><p>{{event.note}}</p></article></div>
</section>
</template>
<style scoped>
.review-panel{border-top:1px solid light-dark(#dce5f0,var(--night-border));padding-top:16px;margin-top:18px}.checks{display:grid;gap:6px;margin:12px 0}.checks>div{display:flex;justify-content:space-between;gap:10px;padding:8px 12px;background:var(--acx-surface);border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:6px}.pass{color:light-dark(#15803d,var(--night-green))}.blocked{color:light-dark(#9a3412,var(--night-red))}.review-panel article{padding:10px;border-bottom:1px solid light-dark(#dce5f0,var(--night-border));overflow-wrap:anywhere}.review-panel article small{display:block;color:light-dark(#65758b,var(--night-muted))}.review-panel article p{white-space:pre-wrap}
</style>
