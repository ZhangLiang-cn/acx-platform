<script setup lang="ts">
import {ref,watch,onUnmounted,computed} from 'vue'
import type {OllamaResidency,ResidentModel} from '../ollama-residency'
const props=defineProps<{busy:boolean,load:()=>Promise<OllamaResidency>}>()
const snapshot=ref<OllamaResidency|null>(null),working=ref(false),issue=ref('')
let generation=0,attempted=false
onUnmounted(()=>generation++)
const integer=(n:number|null)=>typeof n==='number'&&Number.isSafeInteger(n)&&n>=0
function valid(m:ResidentModel){return typeof m.name==='string'&&m.name.length>0&&m.name.length<=120&&integer(m.bytes)&&(m.vramBytes===null||integer(m.vramBytes))&&(m.contextLength===null||integer(m.contextLength))&&(m.expiresAt===null||Number.isFinite(Date.parse(m.expiresAt)))}
const total=computed(()=>snapshot.value?.available?snapshot.value.models.reduce((sum,m)=>sum+m.bytes,0):null)
const vram=computed(()=>snapshot.value?.available&&snapshot.value.models.every(m=>m.vramBytes!==null)?snapshot.value.models.reduce((sum,m)=>sum+(m.vramBytes??0),0):null)
function size(n:number|null){if(n===null||!Number.isSafeInteger(n))return '—';return n>=1024**3?(n/1024**3).toFixed(2)+' GiB':n>=1024**2?(n/1024**2).toFixed(1)+' MiB':n.toLocaleString()+' B'}
async function refresh(){
 if(props.busy||working.value)return
 attempted=true;const id=++generation;working.value=true;issue.value=''
 try{
  const data=await props.load()
  if(!data||typeof data.available!=='boolean'||!Number.isFinite(Date.parse(data.asOf))||!Array.isArray(data.models)||data.models.length>128||data.models.some(m=>!valid(m))||new Set(data.models.map(m=>m.name)).size!==data.models.length||!data.available&&data.models.length)throw Error('驻留状态响应异常')
  if(id===generation)snapshot.value=data
 }catch(e){if(id===generation){snapshot.value=null;issue.value=e instanceof Error?e.message:'读取失败'}}
 finally{if(id===generation)working.value=false}
}
watch(()=>props.busy,b=>{if(!b&&!attempted)void refresh()},{immediate:true})
</script>
<template>
<section class="panel residency-panel" aria-label="本地模型驻留监控">
 <div class="section-head"><div><h2>本地模型驻留监控</h2><p>Ollama 实际加载状态 · 不触发推理</p></div><button type="button" class="secondary" :disabled="busy||working" @click="refresh">{{working?'读取中…':'刷新驻留状态'}}</button></div>
 <p v-if="issue" class="info" role="status">{{issue}}</p>
 <p v-else-if="snapshot&&!snapshot.available" class="info" role="status">{{snapshot.message||'本地运行时不可用'}}</p>
 <div class="residency-kpis"><div><small>当前驻留模型</small><strong>{{snapshot?.available?snapshot.models.length:'—'}}</strong></div><div><small>报告的模型驻留容量</small><strong>{{size(total)}}</strong></div><div><small>报告的显存占用</small><strong>{{size(vram)}}</strong></div></div>
 <p v-if="snapshot?.available&&!snapshot.models.length" class="empty">当前没有驻留模型，不代表本地模型库为空。</p>
 <div v-if="snapshot?.available&&snapshot.models.length" class="resident-list">
  <article v-for="m in snapshot.models" :key="m.name"><div><strong>{{m.name}}</strong><small>上下文：{{m.contextLength===null?'未知':m.contextLength.toLocaleString()+' Token'}}</small></div><div><small>驻留</small><b>{{size(m.bytes)}}</b></div><div><small>显存</small><b>{{size(m.vramBytes)}}</b></div><div class="resident-expiry"><small>预计释放时间</small><b>{{m.expiresAt?new Date(m.expiresAt).toLocaleString('zh-CN',{hour12:false}):'未知'}}</b></div></article>
 </div>
 <p v-if="snapshot" class="residency-note">快照时间：{{new Date(snapshot.asOf).toLocaleString('zh-CN',{hour12:false})}}</p>
 <p class="residency-note">容量由 Ollama 报告，不是宿主机总内存或显卡总容量，也不代表实际功耗、利用率或费用。缺失指标显示未知；外部云端与非内置 Ollama 模型不在此范围。</p>
</section>
</template>
<style scoped>
.residency-panel .section-head{flex-wrap:wrap}.residency-kpis{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:12px;margin:12px 0}.residency-kpis>div{padding:14px;border:1px solid var(--border);border-radius:10px;background:#f7f9fc;min-width:0}.residency-kpis small,.resident-list small{display:block;color:var(--muted);font-size:12px}.residency-kpis strong{display:block;font-size:23px;line-height:1.6;font-variant-numeric:tabular-nums;overflow-wrap:anywhere}.resident-list article{display:grid;grid-template-columns:2fr 1fr 1fr 1.5fr;gap:12px;padding:12px 0;border-bottom:1px solid var(--border);align-items:center}.resident-list b,.resident-list strong{display:block;font-size:13px;overflow-wrap:anywhere}.residency-note{font-size:12px;color:var(--muted);line-height:1.6}@media(max-width:650px){.residency-kpis{grid-template-columns:1fr}.resident-list article{grid-template-columns:1fr 1fr}}
</style>
