<script setup lang="ts">
import type {EvidenceProfile} from '../model-evidence'
defineProps<{profiles:EvidenceProfile[],readAt:string,issue:string,busy:boolean}>()
const emit=defineEmits<{refresh:[]}>()
const strategies=['直接推理','ACX 增强','盲重试对照']
function evidencePercent(v:number|null){return v==null||!Number.isFinite(v)?'—':(v*100).toFixed(1)+'%'}
</script>

<template>
<section class="evaluation-evidence"><div class="section-head"><div><h3>历史评测证据</h3><p>最近 30 天，每个模型最多 100 次同配置、同协议、512 Token 单次输出预算的精确答案实验。</p></div><button class="secondary" :disabled="busy" @click="emit('refresh')">刷新证据</button></div><p v-if="issue" class="error">{{issue}}</p><p v-else-if="!readAt" class="gateway-note">尚未读取评测数据。</p><div v-else class="evidence-table-wrap"><table class="evidence-table"><thead><tr><th>模型 / 策略</th><th>有效 / 总样本</th><th>通过率</th><th>95% Wilson 下限</th><th>平均 Token</th><th>样本状态</th></tr></thead><tbody><template v-for="m in profiles" :key="m.modelId"><tr v-for="(s,i) in [m.direct,m.enhanced,m.retryControl]" :key="i"><td><strong>{{m.modelName}}</strong><small>{{strategies[i]}}</small></td><td>{{s.valid}} / {{s.total}}<small>排除 {{s.excluded}}</small></td><td>{{evidencePercent(s.passRate)}}</td><td>{{evidencePercent(s.wilsonLower95)}}</td><td>{{s.meanTokens==null?'—':s.meanTokens.toFixed(1)}}<small>已知 {{s.knownTokens}} / {{s.valid}}</small></td><td>{{s.evidenceLevel==='NONE'?'无有效样本':s.evidenceLevel==='LIMITED'?'样本不足':'描述性统计'}}</td></tr></template></tbody></table><p v-if="!profiles.length" class="empty">暂无配置模型。</p></div><p class="gateway-note">读取于 {{readAt||'—'}}。旧版无配置指纹的记录仍可在实验历史查看，但不纳入此表。相同配置不保证供应商权重版本或账号一致；各策略实际调用次数可能不同，区间仅作描述，不用于自动路由或能力保证。</p></section>
</template>

<style scoped>

.evaluation-evidence{margin:20px 0;border:1px solid var(--border);padding:16px;background:#fff;border-radius:6px}.evidence-table-wrap{overflow-x:auto}.evidence-table{width:100%;border-collapse:collapse;font-size:12px;white-space:nowrap}.evidence-table th,.evidence-table td{padding:10px 12px;text-align:left;border-bottom:1px solid #e6ebf1}.evidence-table th{background:#f5f7fa;color:#53657b}.evidence-table td small{display:block;color:#77869a;font-size:11px;margin-top:3px}.evidence-table tbody tr:hover{background:#f7fafc}
.section-head{display:flex;align-items:flex-start;justify-content:space-between;gap:12px;margin-bottom:14px}
.section-head h3{margin:0;color:#29394c;font-size:14px;font-weight:650}
.section-head p,.gateway-note{font-size:12px;color:#66758a;line-height:1.6;margin:4px 0}
</style>
