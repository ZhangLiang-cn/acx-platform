<script setup lang="ts">
import {ref,computed,watch,onUnmounted} from 'vue'
import type {ToolAuditSummary} from '../tool-audit'
const props=defineProps<{busy:boolean,revision:unknown,load:(hours:number)=>Promise<ToolAuditSummary>}>()
const hours=ref(24),report=ref<ToolAuditSummary|null>(null),working=ref(false),issue=ref('')
let ticket=0,pending=true
onUnmounted(()=>ticket++)
const total=computed(()=>report.value?.buckets.reduce((n,b)=>n+b.total,0)??0)
const failed=computed(()=>report.value?.buckets.reduce((n,b)=>n+b.failed,0)??0)
const fmt=(n:number)=>n.toLocaleString('zh-CN')
const valid=(r:ToolAuditSummary,h:number)=>r&&r.hours===h&&typeof r.asOf==='string'&&Number.isFinite(Date.parse(r.asOf))&&Array.isArray(r.buckets)&&r.buckets.length===2&&new Set(r.buckets.map(b=>b.kind)).size===2&&r.buckets.every(b=>['LOCAL','MCP'].includes(b.kind)&&[b.total,b.completed,b.failed].every(n=>Number.isSafeInteger(n)&&n>=0)&&b.completed+b.failed===b.total&&(b.total===0?b.p95Ms==null:Number.isSafeInteger(b.p95Ms)&&Number(b.p95Ms)>=0))
async function refresh(){
 if(props.busy||working.value){pending=true;return}
 pending=false;const id=++ticket,h=hours.value;working.value=true;issue.value=''
 try{
  const data=await props.load(h)
  if(!valid(data,h))throw Error('统计响应不合法')
  if(id===ticket)report.value=data
 }catch(e){if(id===ticket)issue.value=e instanceof Error?e.message:'读取失败'}
 finally{if(id===ticket){working.value=false;if(pending&&!props.busy)void refresh()}}
}
watch(()=>[props.busy,props.revision],([busy],previous)=>{if(!previous||previous[1]!==props.revision)pending=true;if(!busy&&pending)void refresh()},{immediate:true})
function change(){report.value=null;void refresh()}
</script>
<template>
<section class="panel audit-overview" aria-label="工具运行统计">
 <div class="section-head audit-head"><div><h2>工具运行统计</h2><p>服务端时间范围统计 · 不受最近100条列表限制</p></div><div class="audit-controls"><select v-model.number="hours" aria-label="工具统计时间范围" :disabled="busy||working" @change="change"><option :value="24">最近24小时</option><option :value="168">最近7天</option></select><button type="button" class="secondary" :disabled="busy||working" @click="refresh">{{working?'读取中…':'刷新统计'}}</button></div></div>
 <p v-if="issue" class="info" role="status">{{report?'刷新失败，保留上次快照：':'统计读取失败：'}}{{issue}}</p>
 <div v-if="report" class="audit-body">
  <div class="audit-kpis"><div><small>已记录调用</small><strong>{{fmt(total)}}</strong></div><div><small>执行成功</small><strong>{{fmt(total-failed)}}</strong></div><div><small>执行失败</small><strong>{{fmt(failed)}}</strong></div><div><small>记录内成功率</small><strong>{{total?((total-failed)/total*100).toFixed(1)+'%':'—'}}</strong></div></div>
  <div class="audit-groups"><article v-for="b in report.buckets" :key="b.kind"><div class="group-head"><b>{{b.kind==='LOCAL'?'本地工具':'MCP 远程工具'}}</b><span>{{fmt(b.total)}} 次</span></div><div class="audit-track" aria-hidden="true"><span v-if="b.total" class="audit-ok" :style="{width:b.completed/b.total*100+'%'}"></span><span v-if="b.total" class="audit-failed" :style="{width:b.failed/b.total*100+'%'}"></span></div><div class="group-foot"><span>成功 {{fmt(b.completed)}} · 失败 {{fmt(b.failed)}}</span><span>P95 {{b.p95Ms==null?'—':fmt(b.p95Ms)+' ms'}}</span></div></article></div>
  <small class="audit-time">快照时间：{{new Date(report.asOf).toLocaleString('zh-CN',{hour12:false})}}</small>
 </div>
 <div v-else class="empty">{{working?'读取统计中…':'暂无统计快照'}}</div>
 <p class="audit-note">成功率及耗时仅基于已落库记录；审计写入失败、未授权或未执行请求不计入。P95 为工具执行耗时，不含客户端网络耗时。</p>
</section>
</template>
<style scoped>
.audit-head{align-items:flex-start;flex-wrap:wrap}.audit-controls{display:flex;gap:8px;align-items:center;flex-wrap:wrap}.audit-controls select{width:auto;margin:0;min-height:39px;padding:7px 10px;font-size:13px}.audit-kpis{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:12px;margin:16px 0}.audit-kpis>div{border:1px solid var(--border);background:light-dark(#f8fafc,var(--night-surface));border-radius:9px;padding:14px;min-width:0}.audit-kpis small,.audit-time{color:var(--muted);font-size:12px}.audit-kpis strong{display:block;font-size:25px;line-height:1.5;font-variant-numeric:tabular-nums;overflow-wrap:anywhere}.audit-groups{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}.audit-groups article{padding:16px;border:1px solid var(--border);border-radius:10px;min-width:0}.group-head,.group-foot{display:flex;justify-content:space-between;gap:8px;flex-wrap:wrap}.group-head span,.group-foot{font-size:12px;color:var(--muted)}.audit-track{height:8px;display:flex;overflow:hidden;border-radius:8px;background:light-dark(#e9edf3,var(--night-tint));margin:14px 0 10px}.audit-ok{background:#397d66}.audit-failed{background:#ba6260}.audit-time{display:block;margin-top:12px}.audit-overview .audit-note{font-size:12px;margin:10px 0 0;line-height:1.6}@media(max-width:750px){.audit-kpis{grid-template-columns:repeat(2,minmax(0,1fr))}.audit-groups{grid-template-columns:1fr}}@media(prefers-reduced-motion:reduce){.audit-overview *{transition:none}}
</style>
