<script setup lang="ts">
import {computed} from 'vue'
const props=defineProps<{calls:number,cap:number,busy:boolean}>()
const emit=defineEmits<{(e:'update:calls',v:number):void,(e:'update:cap',v:number):void}>()
const max=computed(()=>768+(props.calls-1)*props.cap)
</script>
<template>
<fieldset class="resource-config" :disabled="busy">
 <legend>任务执行资源</legend>
 <div class="resource-fields"><label>总调用额度（含规划）<select :value="calls" @change="emit('update:calls',Number(($event.target as HTMLSelectElement).value))"><option v-for="n in [5,6,7,8,9]" :key="n" :value="n">{{n}} 次</option></select></label><label>单节点输出上限<select :value="cap" @change="emit('update:cap',Number(($event.target as HTMLSelectElement).value))"><option v-for="n in [256,512,1024,2048]" :key="n" :value="n">{{n.toLocaleString()}} Token</option></select></label></div>
 <div class="resource-summary"><div><small>规划输出上限</small><strong>768 Token</strong></div><div><small>最大请求输出合计</small><strong>{{max.toLocaleString()}} Token</strong></div></div>
 <p>规划占一次调用；最多四个节点，剩余次数可经人工批准重试。此为请求上限合计，不是实际总用量或账单保证。</p>
</fieldset>
</template>
<style scoped>
.resource-config{min-width:0;border:1px solid var(--border);border-radius:10px;padding:12px;margin:12px 0}.resource-config legend{padding:0 6px;font-size:13px;font-weight:600}.resource-fields,.resource-summary{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px}.resource-fields label{min-width:0}.resource-summary{margin-top:10px}.resource-summary>div{border-radius:7px;background:light-dark(#f7f9fc,var(--night-subtle));border:1px solid var(--border);padding:10px;min-width:0}.resource-summary small,.resource-summary strong{display:block;overflow-wrap:anywhere}.resource-summary small,.resource-config p{color:var(--muted);font-size:12px}.resource-summary strong{font-size:16px;font-variant-numeric:tabular-nums;margin-top:4px}.resource-config p{line-height:1.6;margin:10px 0 0}@media(max-width:650px){.resource-fields,.resource-summary{grid-template-columns:1fr}}
</style>
