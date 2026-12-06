<script setup lang="ts">
import type {EvidenceProfile} from '../model-evidence'
defineProps<{profiles:EvidenceProfile[],readAt:string,issue:string,busy:boolean}>()
const emit=defineEmits<{refresh:[]}>()
const strategies=['直接推理','ACX 增强','盲重试对照']
function evidencePercent(v:number|null){return v==null||!Number.isFinite(v)?'—':(v*100).toFixed(1)+'%'}
function metric(v:number|null|undefined){return v==null||!Number.isFinite(v)?'—':v.toFixed(1)}
function delta(v:number|null|undefined){return v==null||!Number.isFinite(v)?'—':(v>0?'+':'')+(v*100).toFixed(1)+' pp'}
</script>

<template>
<section class="evaluation-evidence"><div class="section-head"><div><h3>历史评测证据</h3><p>最近 30 天，每个模型最多 100 次同配置、同协议、512 Token 单次输出预算的精确答案实验。</p></div><button class="secondary" :disabled="busy" @click="emit('refresh')">刷新证据</button></div><p v-if="issue" class="error">{{issue}}</p><p v-else-if="!readAt" class="gateway-note">尚未读取评测数据。</p><div v-else class="evidence-table-wrap"><table class="evidence-table"><thead><tr><th>模型 / 策略</th><th>有效 / 总样本</th><th>通过率</th><th>95% Wilson 下限</th><th>平均 Token</th><th>样本状态</th></tr></thead><tbody><template v-for="m in profiles" :key="m.modelId"><tr v-for="(s,i) in [m.direct,m.enhanced,m.retryControl]" :key="i"><td><strong>{{m.modelName}}</strong><small>{{strategies[i]}}</small></td><td>{{s.valid}} / {{s.total}}<small>排除 {{s.excluded}}</small></td><td>{{evidencePercent(s.passRate)}}</td><td>{{evidencePercent(s.wilsonLower95)}}</td><td>{{s.meanTokens==null?'—':s.meanTokens.toFixed(1)}}<small>已知 {{s.knownTokens}} / {{s.valid}}</small></td><td>{{s.evidenceLevel==='NONE'?'无有效样本':s.evidenceLevel==='LIMITED'?'样本不足':'描述性统计'}}</td></tr></template></tbody></table><p v-if="!profiles.length" class="empty">暂无配置模型。</p></div><div v-if="!issue&&readAt&&profiles.some(m=>m.paired)" class="paired-evidence">
<h3>同实验配对增益与资源效率</h3><p>同一配置与协议内配对 ACX 与盲重试对照；等调用次数子集不是随机对照，也不代表实际 Token 或费用相同。</p>
<div class="evidence-table-wrap"><table class="evidence-table"><thead><tr><th>模型</th><th>有效配对 / 实验</th><th>通过率差</th><th>等调用次数子集</th><th>平均 Token（增强 / 对照）</th><th>每次成功 Token（增强 / 对照）</th><th>平均调用次数差</th></tr></thead><tbody><template v-for="m in profiles" :key="m.modelId"><tr v-if="m.paired"><td><strong>{{m.modelName}}</strong></td><td>{{m.paired.validPairs}} / {{m.paired.runs}}<small>排除 {{m.paired.excluded}} · 增强独赢 {{m.paired.enhancedOnly}} · 对照独赢 {{m.paired.controlOnly}}</small></td><td>{{delta(m.paired.accuracyDelta)}}</td><td>{{m.paired.equalCallPairs}} 对 · {{delta(m.paired.equalCallAccuracyDelta)}}</td><td>{{metric(m.paired.enhancedMeanTokens)}} / {{metric(m.paired.controlMeanTokens)}}<small>用量均已知 {{m.paired.knownTokenPairs}} 对</small></td><td>{{metric(m.paired.enhancedTokensPerSuccess)}} / {{metric(m.paired.controlTokensPerSuccess)}}</td><td>{{metric(m.paired.meanCallDelta)}}</td></tr></template></tbody></table></div>
<p>每次成功 Token = 用量均已知配对中的总消耗 ÷ 成功次数，包含该子集失败任务的消耗。无成功时不可计算；不代表账单成本、延迟或硬件节省。重复题不代表独立样本。</p></div><p class="gateway-note">读取于 {{readAt||'—'}}。旧版无配置指纹的记录仍可在实验历史查看，但不纳入此表。相同配置不保证供应商权重版本或账号一致；各策略实际调用次数可能不同，区间仅作描述，不用于自动路由或能力保证。</p></section>
</template>

<style scoped>

.evaluation-evidence{margin:20px 0;border:1px solid var(--border);padding:16px;background:light-dark(#fff,var(--night-surface));border-radius:6px}.evidence-table-wrap{overflow-x:auto}.evidence-table{width:100%;border-collapse:collapse;font-size:12px;white-space:nowrap}.evidence-table th,.evidence-table td{padding:10px 12px;text-align:left;border-bottom:1px solid light-dark(#e6ebf1,var(--night-border))}.evidence-table th{background:light-dark(#f5f7fa,var(--night-subtle));color:light-dark(#53657b,var(--night-muted))}.evidence-table td small{display:block;color:light-dark(#77869a,var(--night-muted));font-size:11px;margin-top:3px}.evidence-table tbody tr:hover{background:light-dark(#f7fafc,var(--night-subtle))}
.section-head{display:flex;align-items:flex-start;justify-content:space-between;gap:12px;margin-bottom:14px}
.section-head h3{margin:0;color:light-dark(#29394c,var(--night-ink));font-size:14px;font-weight:650}
.section-head p,.gateway-note{font-size:12px;color:light-dark(#66758a,var(--night-muted));line-height:1.6;margin:4px 0}
.paired-evidence{margin-top:18px;padding-top:16px;border-top:1px solid light-dark(#e6ebf1,var(--night-border))}.paired-evidence h3{font-size:14px}.paired-evidence p{font-size:12px;color:light-dark(#66758a,var(--night-muted));line-height:1.6}
</style>
