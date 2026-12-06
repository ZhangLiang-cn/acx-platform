<script setup lang="ts">
import {computed} from 'vue'
import type {TaskAttempt} from '../task-attempt'
import {validTaskAttempts} from '../task-attempt-validation.mjs'
const props=defineProps<{attempts?:TaskAttempt[],calls:number,steps:number}>()
const valid=computed(()=>validTaskAttempts(props.attempts,props.calls,props.steps))
const rows=computed(()=>valid.value?props.attempts??[]:[])
const labels={RESERVED:'已预占',DONE:'完成',FAILED:'未通过',UNKNOWN:'结果未知'}
const fmt=(n:number|null)=>n==null?'—':n.toLocaleString('zh-CN')
</script>
<template>
<section class="attempt-history" aria-label="节点执行尝试记录">
 <div class="section-head"><div><h3>节点执行尝试记录</h3><p>独立于当前检查点，重试不会清除旧测量。</p></div><small v-if="valid">{{rows.length}} / {{Math.max(0,calls-1)}} 次记录</small></div>
 <p v-if="!valid" class="attempt-note">当前服务未提供可核验的尝试历史。</p>
 <template v-else>
  <p v-if="rows.length<calls-1" class="attempt-note">部分早期尝试未记录，不补造历史用量。规划调用不在此表。</p>
  <div v-if="rows.length" class="attempt-table"><table><thead><tr><th>节点 / 尝试</th><th>结果</th><th>总 Token</th><th>输出 Token</th><th>耗时</th></tr></thead><tbody><tr v-for="a in rows" :key="a.step_no+':'+a.attempt_no"><td>{{a.step_no}} / {{a.attempt_no}}</td><td><span :class="a.state.toLowerCase()">{{a.state==='RESERVED'&&a.dispatched_at?'已获派发许可':labels[a.state]}}</span></td><td>{{fmt(a.tokens)}}</td><td>{{fmt(a.completion_tokens)}}</td><td>{{a.latency_ms==null?'—':fmt(a.latency_ms)+' ms'}}</td></tr></tbody></table></div>
  <p v-else class="attempt-note">尚无节点尝试记录。</p>
  <p class="attempt-note">已获派发许可只代表服务端取得一次性派发权限，不证明供应商收到请求；未知结果仍可能产生费用。此记录不等于供应商账单。</p>
 </template>
</section>
</template>
<style scoped>
.attempt-history{border:1px solid var(--border);border-radius:10px;padding:12px;margin:14px 0;min-width:0}.attempt-history .section-head{flex-wrap:wrap;gap:8px}.attempt-history .section-head small,.attempt-note{color:var(--muted);font-size:12px;line-height:1.6}.attempt-table{overflow-x:auto}.attempt-table table{border-collapse:collapse;width:100%;text-align:left;font-size:12px;white-space:nowrap;font-variant-numeric:tabular-nums}.attempt-table th,.attempt-table td{padding:9px;border-bottom:1px solid var(--border)}.attempt-table th{color:var(--muted);background:light-dark(#f7f9fc,var(--night-subtle))}.attempt-table .done{color:light-dark(#28745e,var(--night-green))}.attempt-table .failed,.attempt-table .unknown{color:light-dark(#995b26,var(--night-amber))}
</style>
