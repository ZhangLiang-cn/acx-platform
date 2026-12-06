<script setup lang="ts">
import {ref,watch,onUnmounted} from 'vue'
import type {BudgetSweepGroup,BudgetDatasetAccess} from '../evaluation-dataset'
const props=defineProps<{datasetId:string,busy:boolean,revision:number,access:BudgetDatasetAccess}>()
const emit=defineEmits<{changed:[]}>()
const groups=ref<BudgetSweepGroup[]|null>(null),working=ref(false),issue=ref(''),selected=ref(''),confirmed=ref(false)
let generation=0,pending=true
onUnmounted(()=>generation++)
const uuid=(id:string)=>typeof id==='string'&&/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/.test(id)
function valid(g:BudgetSweepGroup){
 const counts=[g.draft,g.ready,g.running,g.paused,g.completed,g.failed,g.cancelled,g.missing]
 return uuid(g.id)&&typeof g.modelId==='string'&&/^[0-9a-f]{64}$/.test(g.fingerprint)&&Number.isSafeInteger(g.planned)&&g.planned>=2&&g.planned<=9&&counts.every(n=>Number.isSafeInteger(n)&&n>=0)&&counts.reduce((a,b)=>a+b,0)===g.planned&&Array.isArray(g.batchIds)&&g.batchIds.length===g.planned-g.missing&&g.batchIds.every(uuid)&&new Set(g.batchIds).size===g.batchIds.length&&Number.isSafeInteger(g.maxCallAttempts)&&g.maxCallAttempts>=4&&g.maxCallAttempts<=180&&Number.isSafeInteger(g.requestedOutputCap)&&g.requestedOutputCap>0&&g.requestedOutputCap<=368640&&typeof g.createdAt==='string'&&(g.startedAt===null||typeof g.startedAt==='string')
}
async function refresh(){
 if(props.busy||working.value){pending=true;return}
 pending=false;const id=++generation;working.value=true;issue.value='';selected.value='';confirmed.value=false
 try{const data=await props.access.groups(props.datasetId);if(!Array.isArray(data)||data.length>30||data.some(g=>!valid(g)))throw Error('实验组数据异常');if(id===generation)groups.value=data}
 catch(e){if(id===generation){groups.value=null;issue.value=e instanceof Error?e.message:'读取失败'}}
 finally{if(id===generation){working.value=false;if(pending&&!props.busy)void refresh()}}
}
watch(()=>[props.busy,props.revision],([busy],old)=>{if(!old||old[1]!==props.revision)pending=true;if(!busy&&pending)void refresh()},{immediate:true})
function launchable(g:BudgetSweepGroup){return !g.startedAt&&g.draft===g.planned&&!g.missing}
function state(g:BudgetSweepGroup){if(g.missing)return '成员缺失';if(g.completed===g.planned)return '全部完成';if(launchable(g))return '待授权';if(g.completed+g.failed+g.cancelled===g.planned)return '已结束（有异常）';return '执行或部分待处理'}
async function start(g:BudgetSweepGroup){
 if(props.busy||working.value||selected.value!==g.id||!confirmed.value||!launchable(g)||!window.confirm('启动实验组全部 '+g.planned+' 批？最多 '+g.maxCallAttempts+' 次模型调用，可能产生费用。'))return
 const id=++generation;working.value=true;issue.value='';selected.value='';confirmed.value=false
 try{const r=await props.access.start(props.datasetId,{batchIds:g.batchIds,expectedCalls:g.maxCallAttempts,expectedOutputCap:g.requestedOutputCap,confirmed:true});if(id!==generation)return;if(r.queued!==g.planned||r.maxCallAttempts!==g.maxCallAttempts||r.requestedOutputCap!==g.requestedOutputCap||!Array.isArray(r.batchIds)||r.batchIds.length!==g.planned||g.batchIds.some((b,i)=>b!==r.batchIds[i]))throw Error('启动结果异常，请核对实际批次');emit('changed')}
 catch(e){if(id===generation){groups.value=null;issue.value=(e instanceof Error?e.message:'启动结果未知')+'；不自动重试，请刷新核对。'}}
 finally{if(id===generation){working.value=false;if(!issue.value){pending=true;if(!props.busy)void refresh()}}}
}
</script>
<template>
<section class="sweep-history" aria-label="寻优实验组管理">
 <div class="section-head"><div><h3>寻优实验组管理</h3><p>持久化历史 · 最近30组 · 数据库实际批次状态</p></div><button class="secondary" type="button" :disabled="busy||working" @click="refresh">{{working?'读取中…':'刷新实验组'}}</button></div>
 <p v-if="issue" class="error" role="alert">{{issue}}</p>
 <p v-if="groups?.length===0" class="empty">暂无已保存的寻优实验组。</p>
 <article v-for="g in groups||[]" :key="g.id" class="group-card">
  <div class="group-head"><div><strong>{{g.modelId}}</strong><small>{{g.createdAt}} · {{g.id.slice(0,8)}}</small></div><span class="group-state">{{state(g)}}</span></div>
  <div class="group-track" aria-hidden="true"><i class="done" :style="{width:g.completed/g.planned*100+'%'}"></i><i class="active" :style="{width:(g.ready+g.running)/g.planned*100+'%'}"></i><i class="failed" :style="{width:(g.failed+g.cancelled+g.missing)/g.planned*100+'%'}"></i></div>
  <div class="group-counts"><span>完成 {{g.completed}} / {{g.planned}}</span><span>待执行 {{g.draft+g.ready}}</span><span>运行 {{g.running}}</span><span>暂停 {{g.paused}}</span><span>失败 {{g.failed}}</span><span>取消 {{g.cancelled}}</span><span>缺失 {{g.missing}}</span></div>
  <p class="group-budget">最多 {{g.maxCallAttempts}} 次调用 · 输出上限 {{g.requestedOutputCap.toLocaleString()}} Token</p>
  <details><summary>来源指纹与批次编号</summary><code>{{g.fingerprint}}</code><code v-for="id in g.batchIds" :key="id">{{id}}</code></details>
  <button v-if="launchable(g)&&selected!==g.id" class="secondary" type="button" :disabled="busy||working" @click="selected=g.id;confirmed=false">核对并授权启动</button>
  <div v-if="launchable(g)&&selected===g.id" class="group-confirm"><label><input type="checkbox" v-model="confirmed" :disabled="busy||working">我确认调用预算并授权模型调用，可能产生费用。</label><button class="primary" type="button" :disabled="busy||working||!confirmed" @click="start(g)">启动全部批次</button><button class="secondary" type="button" :disabled="busy||working" @click="selected='';confirmed=false">取消</button></div>
 </article>
 <p class="group-note">仅完整未执行实验组可整组启动。历史组成员缺失或已有部分运行时请到评测批次核对；不自动重试，不自动发布策略。旧版未分组草稿仍在评测批次内。</p>
</section>
</template>
<style scoped>
.sweep-history{margin-top:16px;border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:10px;background:light-dark(#f7f9fc,var(--night-subtle));padding:16px}.sweep-history .section-head{flex-wrap:wrap}.group-card{background:var(--acx-surface);border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:9px;padding:14px;margin-top:10px}.group-head{display:flex;justify-content:space-between;align-items:flex-start;gap:8px;flex-wrap:wrap}.group-head strong,.group-head small{display:block;overflow-wrap:anywhere}.group-head small,.group-note,.group-budget{font-size:12px;color:light-dark(#64748b,var(--night-muted))}.group-state{font-size:12px;color:light-dark(#31588d,var(--night-muted))}.group-track{height:7px;border-radius:7px;background:light-dark(#e7edf5,var(--night-tint));display:flex;overflow:hidden;margin:12px 0 8px}.group-track i{display:block}.group-track .done{background:#397d66}.group-track .active{background:#5983be}.group-track .failed{background:#b97a45}.group-counts{display:flex;flex-wrap:wrap;gap:6px 14px;font-size:12px;color:light-dark(#52657e,var(--night-muted))}.group-card details{margin:8px 0}.group-card summary{font-size:12px;cursor:pointer}.group-card code{display:block;font-size:11px;overflow-wrap:anywhere}.group-confirm{display:flex;align-items:center;gap:8px;flex-wrap:wrap;margin-top:10px}.group-confirm label{display:flex;align-items:flex-start;gap:6px;font-size:12px;flex-basis:100%}.group-confirm input{width:auto;margin:3px 0 0}.group-note{line-height:1.6;margin-bottom:0}
</style>
