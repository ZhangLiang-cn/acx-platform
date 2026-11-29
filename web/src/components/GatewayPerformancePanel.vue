<script setup lang="ts">
import {ref,onUnmounted,watch} from 'vue'
import type {PerformanceSnapshot} from '../gateway-performance'
import {validPerformance} from '../gateway-performance.mjs'
const props=defineProps<{busy:boolean,load:()=>Promise<PerformanceSnapshot>}>()
const snapshot=ref<PerformanceSnapshot|null>(null),working=ref(false),issue=ref('')
let generation=0,attempted=false
async function refresh(){
 if(working.value||props.busy)return
 attempted=true;working.value=true;const id=++generation
 try{const data=await props.load();if(id!==generation)return;if(!validPerformance(data))throw Error('性能采样响应异常');snapshot.value=data;issue.value=''}
 catch(e){if(id===generation)issue.value=e instanceof Error?e.message:'读取失败'}
 finally{if(id===generation)working.value=false}
}
watch(()=>props.busy,b=>{if(!b&&!attempted)void refresh()},{immediate:true})
onUnmounted(()=>generation++)
</script>
<template>
<section class="performance-panel" aria-label="推理性能采样" :aria-busy="working">
 <div class="section-head"><div><h3>推理性能采样</h3><p>每组最近 128 次实际结束的网关调用</p></div><button class="secondary" type="button" :disabled="busy||working" @click="refresh">{{working?'读取中…':'刷新性能'}}</button></div>
 <p v-if="issue" class="info" role="status">{{issue}}{{snapshot?' · 下方为上次成功快照。':''}}</p>
 <div v-if="snapshot" class="performance-grid" :class="{stale:!!issue}"><article v-for="g in snapshot.groups" :key="g.location+g.mode">
  <div class="performance-title"><strong>{{g.location==='LOCAL'?'本地':'云端'}} · {{g.mode==='SYNC'?'同步':'流式'}}</strong><small>{{g.count}} 条</small></div>
  <div v-if="g.count" class="performance-result"><div><small>成功耗时 P50</small><b>{{g.p50Ms==null?'—':g.p50Ms+' ms'}}</b></div><div><small>成功耗时 P95</small><b>{{g.p95Ms==null?'—':g.p95Ms+' ms'}}</b></div></div>
  <p v-else class="performance-empty">暂无请求样本</p>
  <div class="performance-count"><span>成功 {{g.succeeded}}</span><span>失败 {{g.failed}}</span></div>
  <div v-if="g.count" class="efficiency-metrics"><div><small>端到端输出吞吐</small><b>{{g.outputTokensPerSecond==null?'—':g.outputTokensPerSecond.toLocaleString('zh-CN',{maximumFractionDigits:2})+' Token/s'}}</b><small>有效样本 {{g.throughputSamples}} / {{g.succeeded}}</small></div><div v-if="g.mode==='STREAM'"><small>首段文本 P95</small><b>{{g.firstTextP95Ms==null?'—':g.firstTextP95Ms+' ms'}}</b><small>有效样本 {{g.firstTextSamples}} / {{g.succeeded}}</small></div></div>
 </article></div>
 <p v-if="snapshot" class="performance-note">快照时间：{{new Date(snapshot.asOf).toLocaleString('zh-CN',{hour12:false})}} · 进程重启清零。</p>
 <p class="performance-note">P50/P95 仅统计成功请求的端到端耗时；不含缓存命中或未接纳请求。输出吞吐为已知用量样本的输出 Token 总量除以对应端到端耗时总和；不是 GPU 解码速度。首段文本耗时不是严格首 Token 延迟。</p>
</section>
</template>
<style scoped>
.performance-panel{border:1px solid var(--border);border-radius:10px;padding:14px;margin:14px 0;min-width:0}.performance-panel .section-head{flex-wrap:wrap;gap:10px}.performance-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px}.performance-grid article{padding:12px;border:1px solid var(--border);border-radius:8px;background:#f7f9fc;min-width:0}.performance-grid.stale{opacity:.7}.performance-title,.performance-count{display:flex;flex-wrap:wrap;justify-content:space-between;gap:8px}.performance-title small,.performance-result small,.performance-count,.performance-note,.performance-empty{font-size:12px;color:var(--muted)}.performance-result{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px;margin:12px 0}.performance-result b{display:block;font-size:18px;font-variant-numeric:tabular-nums;overflow-wrap:anywhere}.performance-note{line-height:1.6;margin-top:8px}.efficiency-metrics{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px;border-top:1px solid var(--border);padding-top:10px;margin-top:10px}.efficiency-metrics small,.efficiency-metrics b{display:block;overflow-wrap:anywhere}.efficiency-metrics small{font-size:12px;color:var(--muted)}.efficiency-metrics b{font-size:16px;font-variant-numeric:tabular-nums;margin:4px 0}@media(max-width:650px){.performance-grid{grid-template-columns:1fr}}
</style>
