<script setup lang="ts">
import {ref,watch,onUnmounted} from 'vue'
import type {TaskQueueSummary} from '../task-queue'
const props=defineProps<{busy:boolean,revision:string,load:()=>Promise<TaskQueueSummary>}>()
const report=ref<TaskQueueSummary|null>(null),working=ref(false),issue=ref('')
let generation=0,pending=true
onUnmounted(()=>generation++)
const fmt=(n:number)=>n.toLocaleString('zh-CN')
function valid(r:TaskQueueSummary){
 return r&&[r.total,r.draft,r.ready,r.running,r.reviewRequired??0,r.completed,r.failed,r.cancelled,r.activeNodes,r.expiredNodes,r.nodeLimit].every(n=>Number.isSafeInteger(n)&&n>=0)&&r.nodeLimit>0&&r.draft+r.ready+r.running+(r.reviewRequired??0)+r.completed+r.failed+r.cancelled===r.total&&typeof r.asOf==='string'&&!!r.asOf
}
async function refresh(){
 if(props.busy||working.value){pending=true;return}
 pending=false;const id=++generation;working.value=true;issue.value=''
 try{const data=await props.load();if(!valid(data))throw Error('队列响应格式异常');if(id===generation)report.value=data}
 catch(e){if(id===generation)issue.value=e instanceof Error?e.message:'读取失败'}
 finally{if(id===generation){working.value=false;if(pending&&!props.busy)void refresh()}}
}
watch(()=>[props.busy,props.revision],([busy],previous)=>{if(!previous||previous[1]!==props.revision)pending=true;if(!busy&&pending)void refresh()},{immediate:true})
</script>
<template>
<section class="panel queue-overview" aria-label="全量任务队列">
 <div class="section-head"><div><h2>全量任务队列</h2><p>数据库快照 · 覆盖全部任务，不受列表100条限制</p></div><button type="button" class="secondary" :disabled="busy||working" @click="refresh">{{working?'读取中…':'刷新队列统计'}}</button></div>
 <p v-if="issue" class="info" role="status">{{report?'刷新失败，保留上次快照：':'读取队列失败：'}}{{issue}}</p>
 <div v-if="report">
  <div class="queue-kpis"><div><small>任务总数</small><strong>{{fmt(report.total)}}</strong></div><div><small>等待调度</small><strong>{{fmt(report.ready)}}</strong></div><div><small>执行中</small><strong>{{fmt(report.running)}}</strong></div><div><small>已完成</small><strong>{{fmt(report.completed)}}</strong></div></div>
  <div class="queue-secondary"><div><span>待审批</span><b>{{fmt(report.draft)}}</b></div><div><span>待验收</span><b>{{fmt(report.reviewRequired??0)}}</b></div><div><span>失败</span><b>{{fmt(report.failed)}}</b></div><div><span>取消</span><b>{{fmt(report.cancelled)}}</b></div><div><span>有效执行租约</span><b>{{fmt(report.activeNodes)}}</b></div></div>
  <p v-if="report.expiredNodes>0" class="queue-alert" role="status">发现 {{fmt(report.expiredNodes)}} 个过期或状态异常的执行租约。请核对任务详情；统计不触发重试，也不代表供应商请求已停止。</p>
  <div class="lease-capacity"><div><b>共享数据库调度容量</b><small>有效节点租约 · 不含外部请求或评测</small></div><strong>{{fmt(report.activeNodes)}} / {{fmt(report.nodeLimit)}}</strong><progress :value="Math.min(report.activeNodes,report.nodeLimit)" :max="report.nodeLimit" aria-label="任务节点租约容量"></progress><small v-if="report.activeNodes>report.nodeLimit">现有租约超过新版容量，不再新增派发，等待释放。</small><small v-else-if="report.activeNodes===report.nodeLimit">容量已满，等待节点释放。</small></div>
  <small class="queue-time">快照：{{report.asOf}}</small>
 </div>
 <div v-else class="empty">{{working?'读取队列统计中…':'暂无队列快照'}}</div>
</section>
</template>
<style scoped>
.queue-overview .section-head{flex-wrap:wrap}.queue-kpis{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:12px}.queue-kpis>div{border:1px solid var(--border);background:light-dark(#f7f9fc,var(--night-subtle));border-radius:10px;padding:14px;min-width:0}.queue-kpis small{font-size:12px;color:var(--muted)}.queue-kpis strong{display:block;font-size:26px;line-height:1.5;font-variant-numeric:tabular-nums;overflow-wrap:anywhere}.queue-secondary{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:12px;margin:12px 0}.queue-secondary>div{display:flex;align-items:center;justify-content:space-between;gap:6px;flex-wrap:wrap;padding:10px 12px;border:1px solid var(--border);border-radius:8px;font-size:12px;color:var(--muted)}.queue-secondary b{font-variant-numeric:tabular-nums;color:light-dark(#31588d,var(--night-muted))}.lease-capacity{display:grid;grid-template-columns:1fr auto;gap:6px 12px;border:1px solid var(--border);border-radius:8px;padding:12px;margin:12px 0}.lease-capacity small{display:block;font-size:12px;color:var(--muted);line-height:1.6}.lease-capacity strong{font-size:18px;font-variant-numeric:tabular-nums}.lease-capacity progress{grid-column:1/-1;width:100%;height:8px;accent-color:#426fbb}.queue-time{font-size:12px;color:var(--muted)}.queue-overview .queue-alert{padding:10px 12px;background:light-dark(#fff8ed,var(--night-amber-bg));border:1px solid light-dark(#e8d7b8,var(--night-amber-border));border-radius:8px;color:light-dark(#805b24,var(--night-amber));font-size:13px}@media(max-width:780px){.queue-kpis,.queue-secondary{grid-template-columns:repeat(2,minmax(0,1fr))}}
</style>
