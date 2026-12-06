<script setup lang="ts">
import {ref,watch,onMounted,onUnmounted,computed} from 'vue'
import {canPollResidency} from '../residency-refresh.mjs'
import type {OllamaResidency,ReleaseResult} from '../ollama-residency'
import {validResidency,residencyTotal} from '../residency-metrics.mjs'
const props=defineProps<{busy:boolean,load:()=>Promise<OllamaResidency>,release:(name:string)=>Promise<ReleaseResult>}>()
const snapshot=ref<OllamaResidency|null>(null),working=ref(false),issue=ref('')
const selectedRelease=ref(''),releaseNote=ref(''),releasing=ref(false)
const autoRefresh=ref(false)
let generation=0,attempted=false,timer:number|undefined
function stopTimer(){if(timer!==undefined){window.clearInterval(timer);timer=undefined}}
function poll(){
 if(canPollResidency({enabled:autoRefresh.value,visible:document.visibilityState==='visible',busy:props.busy,working:working.value,confirming:!!selectedRelease.value}))void refresh(true)
}
onMounted(()=>{document.addEventListener('visibilitychange',poll)})
watch(autoRefresh,enabled=>{stopTimer();if(enabled){timer=window.setInterval(poll,15000);poll()}})
onUnmounted(()=>{generation++;stopTimer();document.removeEventListener('visibilitychange',poll)})
const total=computed(()=>residencyTotal(snapshot.value,'bytes'))
const vram=computed(()=>residencyTotal(snapshot.value,'vramBytes'))
const status=computed(()=>releasing.value?'释放请求中':working.value?'读取中':issue.value?'读取失败':!snapshot.value?'尚未读取':snapshot.value.available?'运行时可用':'运行时不可用')
function size(n:number|null){if(n===null||!Number.isSafeInteger(n))return '—';return n>=1024**3?(n/1024**3).toFixed(2)+' GiB':n>=1024**2?(n/1024**2).toFixed(1)+' MiB':n.toLocaleString()+' B'}
async function refresh(automatic=false){
 if(props.busy||working.value||automatic&&selectedRelease.value)return
 attempted=true;const id=++generation;working.value=true
 if(!automatic){releaseNote.value='';selectedRelease.value=''}
 try{
  const data=await props.load()
  if(!validResidency(data))throw Error('驻留状态响应异常')
  if(id===generation){
   if(!data.available&&snapshot.value?.available){issue.value=data.message||'本地运行时不可用';return}
   snapshot.value=data;issue.value=''
  }
 }catch(e){if(id===generation)issue.value=e instanceof Error?e.message:'读取失败'}
 finally{if(id===generation)working.value=false}
}
async function confirmRelease(){
 const name=selectedRelease.value
 if(!name||props.busy||working.value||issue.value||!snapshot.value?.available||!snapshot.value.models.some(m=>m.name===name))return
 const id=++generation;working.value=true;releasing.value=true;selectedRelease.value='';releaseNote.value=''
 try{
  const result=await props.release(name)
  if(id!==generation)return
  const fresh=result?.snapshot
  if(!validResidency(fresh)||!['RELEASED','NOT_RESIDENT','STILL_RESIDENT','UNVERIFIED'].includes(result.outcome))throw Error('释放状态响应异常')
  const present=fresh.models.some(m=>m.name===name)
  if(result.outcome==='UNVERIFIED'){
   if(fresh.available)throw Error('释放状态响应不一致')
   issue.value='已发送释放请求，无法确认驻留结果，请刷新核实。';return
  }
  if(!fresh.available||present!==(result.outcome==='STILL_RESIDENT'))throw Error('释放状态响应不一致')
  snapshot.value=fresh
  releaseNote.value=result.outcome==='RELEASED'?name+' 已不在本次驻留快照中。':result.outcome==='NOT_RESIDENT'?name+' 已不在驻留列表，无需发送释放请求。':name+' 仍在驻留列表，请稍后手动刷新。'
 }catch(e){if(id===generation)issue.value=(e instanceof Error?e.message:'释放状态待核实')+'；请刷新后核实，不要直接重复提交。'}
 finally{if(id===generation){working.value=false;releasing.value=false}}
}
watch(()=>props.busy,b=>{if(!b&&!attempted)void refresh()},{immediate:true})
</script>
<template>
<section class="panel residency-panel" aria-label="本地模型驻留监控" :aria-busy="working">
 <div class="section-head"><div><h2>本地模型驻留监控</h2><p>Ollama 实际加载状态 · 只读监控与手动释放</p></div><div class="residency-actions"><span class="residency-status" :class="{unavailable:issue||snapshot&&!snapshot.available}" role="status">{{status}}</span><label class="residency-auto"><input v-model="autoRefresh" type="checkbox">每 15 秒刷新</label><button type="button" class="secondary" :disabled="busy||working" @click="refresh(false)">{{releasing?'释放中…':working?'读取中…':'刷新驻留状态'}}</button></div></div>
 <p v-if="issue" class="info" role="status">{{issue}}<span v-if="snapshot?.available"> · 下方为上次成功快照，不代表当前资源状态。</span></p>
 <p v-else-if="snapshot&&!snapshot.available" class="info" role="status">{{snapshot.message||'本地运行时不可用'}}</p>
 <p v-if="releaseNote" class="info" role="status">{{releaseNote}}</p>
 <div class="residency-kpis" :class="{stale:issue&&snapshot?.available}"><div><small>当前驻留模型</small><strong>{{snapshot?.available?snapshot.models.length:'—'}}</strong></div><div><small>报告的模型驻留容量</small><strong>{{size(total)}}</strong></div><div><small>报告的显存占用</small><strong>{{size(vram)}}</strong></div></div>
 <p v-if="!snapshot&&!issue" class="empty">{{working?'正在读取本地运行时…':'尚未读取，点击刷新获取驻留状态。'}}</p>
 <p v-if="snapshot?.available&&!snapshot.models.length" class="empty">当前没有驻留模型，不代表本地模型库为空。</p>
 <div v-if="snapshot?.available&&snapshot.models.length" class="resident-list">
  <article v-for="m in snapshot.models" :key="m.name"><div><strong>{{m.name}}</strong><small>上下文：{{m.contextLength===null?'未知':m.contextLength.toLocaleString()+' Token'}}</small></div><div><small>驻留</small><b>{{size(m.bytes)}}</b></div><div><small>显存</small><b>{{size(m.vramBytes)}}</b></div><div class="resident-expiry"><small>预计释放时间</small><b>{{m.expiresAt?new Date(m.expiresAt).toLocaleString('zh-CN',{hour12:false}):'未知'}}</b></div><div class="resident-action"><button type="button" class="secondary" :disabled="busy||working||!!issue" @click="selectedRelease=m.name">释放驻留</button></div></article>
 </div>
 <div v-if="selectedRelease" class="release-confirm" role="group" aria-label="确认释放模型">
  <div><strong>释放 {{selectedRelease}} 的驻留资源？</strong><p>不会删除模型文件或注册配置。ACX 网关本地推理期间拒绝释放；维护期间暂不接收新的本地推理。外部直连或其他服务的任务不受此保护，下次调用可能重新加载模型。</p></div>
  <div class="residency-actions"><button type="button" class="secondary" :disabled="busy||working" @click="selectedRelease=''">取消</button><button type="button" class="primary" :disabled="busy||working||!!issue" @click="confirmRelease">确认释放</button></div>
 </div>
 <p v-if="autoRefresh" class="residency-note">自动刷新仅在页面可见且没有执行操作或待确认释放时运行，不触发模型调用。</p>
 <p v-if="snapshot" class="residency-note">快照时间：{{new Date(snapshot.asOf).toLocaleString('zh-CN',{hour12:false})}}</p>
 <p class="residency-note">容量由 Ollama 报告，不是宿主机总内存或显卡总容量，也不代表实际功耗、利用率或费用。缺失指标显示未知；外部云端与非内置 Ollama 模型不在此范围。</p>
</section>
</template>
<style scoped>
.residency-panel .section-head{flex-wrap:wrap;gap:12px}
.residency-actions{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
.residency-auto{display:inline-flex;align-items:center;gap:6px;font-size:12px;color:var(--muted);white-space:nowrap}.residency-auto input{width:15px;height:15px;accent-color:#426fbb;flex:none}.residency-status{display:inline-flex;align-items:center;gap:6px;padding:5px 10px;border:1px solid var(--border);border-radius:6px;font-size:12px;color:var(--muted);background:light-dark(#f7f9fc,var(--night-subtle))}
.residency-status:before{content:'';width:6px;height:6px;border-radius:50%;background:currentColor}
.residency-status.unavailable{color:light-dark(#925c19,var(--night-amber));background:light-dark(#fff8ed,var(--night-amber-bg));border-color:light-dark(#ecd9bd,var(--night-amber-border))}
.residency-kpis.stale{opacity:.78}
.residency-kpis>div{box-shadow:0 1px 2px #18263b08}
.residency-kpis{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:12px;margin:12px 0}.residency-kpis>div{padding:14px;border:1px solid var(--border);border-radius:10px;background:light-dark(#f7f9fc,var(--night-subtle));min-width:0}.residency-kpis small,.resident-list small{display:block;color:var(--muted);font-size:12px}.residency-kpis strong{display:block;font-size:23px;line-height:1.6;font-variant-numeric:tabular-nums;overflow-wrap:anywhere}.resident-list article{display:grid;min-width:0;grid-template-columns:minmax(0,2fr) minmax(0,1fr) minmax(0,1fr) minmax(0,1.5fr) auto;gap:12px;padding:12px 0;border-bottom:1px solid var(--border);align-items:center}.resident-list b,.resident-list strong{display:block;font-size:13px;overflow-wrap:anywhere}.residency-note{font-size:12px;color:var(--muted);line-height:1.6}.release-confirm{margin:12px 0;padding:14px;border:1px solid light-dark(#e1d6c2,var(--night-amber-border));border-radius:10px;background:light-dark(#fffaf2,var(--night-amber-bg));display:flex;flex-wrap:wrap;align-items:center;gap:12px;justify-content:space-between}.release-confirm p{font-size:12px;line-height:1.6;margin:6px 0;max-width:56ch}.resident-action button{white-space:nowrap}@media(max-width:900px){.resident-list article{grid-template-columns:repeat(2,minmax(0,1fr))}.resident-action{grid-column:1/-1}}@media(max-width:650px){.residency-kpis{grid-template-columns:1fr}.resident-list article{grid-template-columns:1fr 1fr}}
</style>
