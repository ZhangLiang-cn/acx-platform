<script setup lang="ts">
import {computed} from 'vue'
import type {LocalRuntimeSnapshot} from '../local-runtime'
import {localSlotView} from '../local-slot-view.mjs'
const props=defineProps<{snapshot:LocalRuntimeSnapshot|null}>()
const view=computed(()=>localSlotView(props.snapshot))
</script>
<template>
<section class="local-resource local-slot-panel" aria-label="本地模型资源池">
 <div class="local-resource-head"><div><b>本地模型资源池</b><small>独立本地额度，推理仍受全局并发限制</small></div><span v-if="view" class="slot-status" :class="{maintenance:view.maintenance}">{{view.status}}</span></div>
 <p v-if="!view" class="info">本地资源快照不可用。</p>
 <template v-else>
 <div class="slot-grid"><div><small>推理占用</small><strong>{{view.inference??'—'}}</strong></div><div><small>维护占用</small><strong>{{view.maintenanceSlots??'—'}}</strong></div><div><small>剩余槽位</small><strong>{{view.free}} / {{view.limit}}</strong></div></div>
 <div class="slot-meter" role="meter" aria-label="本地总槽位占用" :aria-valuemin="0" :aria-valuemax="view.limit" :aria-valuenow="view.occupied"><i :style="{width:view.occupied/view.limit*100+'%'}" :class="{maintenance:view.maintenance}"></i></div>
 <p>{{view.maintenance?'维护期间不接收新本地推理。':view.known?'当前数据为读取时刻的槽位快照。':'旧版响应未区分推理与维护。'}} 不代表 GPU 实际利用率。</p>
 </template>
</section>
</template>
<style scoped>
.local-slot-panel .local-resource-head{flex-wrap:wrap;gap:8px}.slot-status{font-size:12px;border:1px solid var(--border);padding:5px 9px;border-radius:6px;color:var(--muted)}.slot-status.maintenance{color:light-dark(#925c19,var(--night-amber));background:light-dark(#fff8ed,var(--night-amber-bg))}.slot-grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px;margin:12px 0}.slot-grid>div{padding:10px 12px;border:1px solid var(--border);border-radius:8px;min-width:0;background:light-dark(#fff,var(--night-surface))}.slot-grid small,.slot-grid strong{display:block}.slot-grid small{font-size:12px;color:var(--muted)}.slot-grid strong{font-size:20px;font-variant-numeric:tabular-nums}.slot-meter{height:7px;border-radius:6px;overflow:hidden;background:light-dark(#e4eaf2,var(--night-tint))}.slot-meter i{display:block;height:100%;background:#426fbb}.slot-meter i.maintenance{background:#bc832e}@media(max-width:550px){.slot-grid{grid-template-columns:1fr}}
</style>
