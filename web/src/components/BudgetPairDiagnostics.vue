<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import type {BudgetBatchEvidence} from '../evaluation-dataset'
import {validateBudgetPairs} from '../budget-pairs.mjs'
const props=defineProps<{report:BudgetBatchEvidence}>()
const filter=ref('ALL')
watch(()=>props.report.batchId,()=>filter.value='ALL')
const labels:Record<string,string>={BOTH_PASS:'双方成功',BOTH_FAIL:'双方失败',IMPROVEMENT:'候选改善',REGRESSION:'候选退化',UNVERIFIED:'待核实'}
const valid=computed(()=>validateBudgetPairs(props.report))
const pairs=computed(()=>valid.value?props.report.diagnostics.pairs||[]:[])
const filtered=computed(()=>pairs.value.filter(p=>filter.value==='ALL'||p.outcome===filter.value))
const token=(n:string|null)=>n===null?'—':BigInt(n).toLocaleString('zh-CN')
</script>
<template>
<section class="pair-diagnostics" aria-label="逐题配对诊断">
 <div class="section-head"><div><h4>逐题配对诊断</h4><p>仅显示已核验的配对指标，不展示题目或答案正文。</p></div><label v-if="valid">结果筛选<select v-model="filter" aria-label="筛选配对结局"><option value="ALL">全部结果</option><option v-for="(label,key) in labels" :key="key" :value="key">{{label}}</option></select></label></div>
 <p v-if="!valid" class="pair-note">逐题证据缺失或与聚合报告不一致，请重新读取。</p>
 <template v-else>
 <div class="pair-grid"><article v-for="p in filtered" :key="p.ordinal"><div class="pair-head"><strong>配对记录 {{String(p.ordinal).padStart(2,'0')}}</strong><span :class="p.outcome==='REGRESSION'?'regression':p.outcome==='IMPROVEMENT'?'improvement':''">{{labels[p.outcome]}}</span></div><dl><div><dt>基线 Token</dt><dd>{{token(p.baselineTokens)}}</dd></div><div><dt>候选 Token</dt><dd>{{token(p.candidateTokens)}}</dd></div><div><dt>Token 差值</dt><dd>{{token(p.tokenDelta)}}</dd></div><div><dt>耗时差</dt><dd>{{p.baselineLatencyMs===null||p.candidateLatencyMs===null?'—':(p.candidateLatencyMs-p.baselineLatencyMs).toLocaleString()+' ms'}}</dd></div></dl></article></div>
 <p v-if="!filtered.length" class="pair-note">没有符合条件的配对记录。</p>
 <p class="pair-note">候选减基线，负值表示消耗或耗时降低。待核实记录不计为成功或失败。</p>
 </template>
</section>
</template>
<style scoped>
.pair-diagnostics{border-top:1px solid light-dark(#e1e7f0,var(--night-border));padding-top:12px;margin:14px 0}.pair-diagnostics .section-head{flex-wrap:wrap;gap:10px}.pair-diagnostics label{font-size:12px;color:light-dark(#65758b,var(--night-muted))}.pair-diagnostics select{display:block;margin-top:4px;min-width:110px}.pair-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px}.pair-grid article{border:1px solid light-dark(#e1e7f0,var(--night-border));border-radius:8px;padding:12px;min-width:0}.pair-head{display:flex;flex-wrap:wrap;justify-content:space-between;gap:8px;font-size:13px}.pair-head span{color:light-dark(#65758b,var(--night-muted))}.pair-head .regression{color:light-dark(#995b26,var(--night-amber))}.pair-head .improvement{color:light-dark(#28745e,var(--night-green))}.pair-grid dl{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px;margin:10px 0 0}.pair-grid dt,.pair-note{font-size:12px;color:light-dark(#65758b,var(--night-muted))}.pair-grid dd{margin:4px 0 0;font-weight:600;font-variant-numeric:tabular-nums;overflow-wrap:anywhere}.pair-note{line-height:1.6}@media(max-width:650px){.pair-grid{grid-template-columns:1fr}}
</style>
