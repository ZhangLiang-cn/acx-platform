<script setup lang="ts">
import {ref,watch,onUnmounted,computed} from 'vue'
import type {OllamaResidency} from '../ollama-residency'
import {validResidency,residencyTotal} from '../residency-metrics.mjs'
const props=defineProps<{busy:boolean,load:()=>Promise<OllamaResidency>}>()
const snapshot=ref<OllamaResidency|null>(null),working=ref(false),issue=ref('')
let generation=0,attempted=false
onUnmounted(()=>generation++)
const total=computed(()=>residencyTotal(snapshot.value,'bytes'))
const vram=computed(()=>residencyTotal(snapshot.value,'vramBytes'))
const status=computed(()=>working.value?'读取中':issue.value?'读取失败':!snapshot.value?'尚未读取':snapshot.value.available?'运行时可用':'运行时不可用')
function size(n:number|null){if(n===null||!Number.isSafeInteger(n))return '—';return n>=1024**3?(n/1024**3).toFixed(2)+' GiB':n>=1024**2?(n/1024**2).toFixed(1)+' MiB':n.toLocaleString()+' B'}
async function refresh(){
 if(props.busy||working.value)return
 attempted=true;const id=++generation;working.value=true;issue.value=''
 try{
  const data=await props.load()
  if(!validResidency(data))throw Error('驻留状态响应异常')
  if(id===generation){
   if(!data.available&&snapshot.value?.available){issue.value=data.message||'本地运行时不可用';return}
   snapshot.value=data
  }
 }catch(e){if(id===generation)issue.value=e instanceof Error?e.message:'读取失败'}
 finally{if(id===generation)working.value=false}
}
watch(()=>props.busy,b=>{if(!b&&!attempted)void refresh()},{immediate:true})
</script>
<template>
<section class="panel residency-panel" aria-label="本地模型驻留监控" :aria-busy="working">
 <div class="section-head"><div><h2>本地模型驻留监控</h2><p>Ollama 实际加载状态 · 不触发推理</p></div><div class="residency-actions"><span class="residency-status" :class="{unavailable:issue||snapshot&&!snapshot.available}" role="status">{{status}}</span><button type="button" class="secondary" :disabled="busy||working" @click="refresh">{{working?'读取中…':'刷新驻留状态'}}</button></div></div>
 <p v-if="issue" class="info" role="status">{{issue}}<span v-if="snapshot?.available"> · 下方为上次成功快照，不代表当前资源状态。</span></p>
 <p v-else-if="snapshot&&!snapshot.available" class="info" role="status">{{snapshot.message||'本地运行时不可用'}}</p>
 <div class="residency-kpis" :class="{stale:issue&&snapshot?.available}"><div><small>当前驻留模型</small><strong>{{snapshot?.available?snapshot.models.length:'—'}}</strong></div><div><small>报告的模型驻留容量</small><strong>{{size(total)}}</strong></div><div><small>报告的显存占用</small><strong>{{size(vram)}}</strong></div></div>
 <p v-if="!snapshot&&!issue" class="empty">{{working?'正在读取本地运行时…':'尚未读取，点击刷新获取驻留状态。'}}</p>
 <p v-if="snapshot?.available&&!snapshot.models.length" class="empty">当前没有驻留模型，不代表本地模型库为空。</p>
 <div v-if="snapshot?.available&&snapshot.models.length" class="resident-list">
  <article v-for="m in snapshot.models" :key="m.name"><div><strong>{{m.name}}</strong><small>上下文：{{m.contextLength===null?'未知':m.contextLength.toLocaleString()+' Token'}}</small></div><div><small>驻留</small><b>{{size(m.bytes)}}</b></div><div><small>显存</small><b>{{size(m.vramBytes)}}</b></div><div class="resident-expiry"><small>预计释放时间</small><b>{{m.expiresAt?new Date(m.expiresAt).toLocaleString('zh-CN',{hour12:false}):'未知'}}</b></div></article>
 </div>
 <p v-if="snapshot" class="residency-note">快照时间：{{new Date(snapshot.asOf).toLocaleString('zh-CN',{hour12:false})}}</p>
 <p class="residency-note">容量由 Ollama 报告，不是宿主机总内存或显卡总容量，也不代表实际功耗、利用率或费用。缺失指标显示未知；外部云端与非内置 Ollama 模型不在此范围。</p>
</section>
</template>
<style scoped>
.residency-panel .section-head{flex-wrap:wrap;gap:12px}
.residency-actions{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
.residency-status{display:inline-flex;align-items:center;gap:6px;padding:5px 10px;border:1px solid var(--border);border-radius:6px;font-size:12px;color:var(--muted);background:#f7f9fc}
.residency-status:before{content:'';width:6px;height:6px;border-radius:50%;background:currentColor}
.residency-status.unavailable{color:#925c19;background:#fff8ed;border-color:#ecd9bd}
.residency-kpis.stale{opacity:.78}
.residency-kpis>div{box-shadow:0 1px 2px #18263b08}
.residency-kpis{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:12px;margin:12px 0}.residency-kpis>div{padding:14px;border:1px solid var(--border);border-radius:10px;background:#f7f9fc;min-width:0}.residency-kpis small,.resident-list small{display:block;color:var(--muted);font-size:12px}.residency-kpis strong{display:block;font-size:23px;line-height:1.6;font-variant-numeric:tabular-nums;overflow-wrap:anywhere}.resident-list article{display:grid;min-width:0;grid-template-columns:2fr 1fr 1fr 1.5fr;gap:12px;padding:12px 0;border-bottom:1px solid var(--border);align-items:center}.resident-list b,.resident-list strong{display:block;font-size:13px;overflow-wrap:anywhere}.residency-note{font-size:12px;color:var(--muted);line-height:1.6}@media(max-width:650px){.residency-kpis{grid-template-columns:1fr}.resident-list article{grid-template-columns:1fr 1fr}}
</style>
