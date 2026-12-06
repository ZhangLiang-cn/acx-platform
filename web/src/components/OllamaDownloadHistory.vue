<script setup lang="ts">
import {computed,ref,watch,onUnmounted} from 'vue'
import {validPullHistory,isActivePull,summarizePullHistory} from '../ollama-poll.mjs'
type Row={id:string,model:string,state:string,stage:string,completed:number,total:number,error?:string,updatedAt:string}
const props=defineProps<{busy:boolean,revision:string,load:()=>Promise<Row[]>}>()
const emit=defineEmits<{(e:'select-model',name:string):void}>()
const rows=ref<Row[]>([]),filter=ref('ALL'),issue=ref(''),loaded=ref(false),working=ref(false)
let generation=0
const labels:Record<string,string>={QUEUED:'等待中',PULLING:'下载中',SUCCEEDED:'已完成',FAILED:'失败',INTERRUPTED:'待核实'}
const summary=computed(()=>summarizePullHistory(rows.value))
const visible=computed(()=>rows.value.filter(row=>filter.value==='ALL'||row.state===filter.value))
async function refresh(){
 const id=++generation;working.value=true
 try{const result=await props.load();if(id!==generation)return;if(!validPullHistory(result))throw Error('历史响应异常');rows.value=result;loaded.value=true;issue.value=''}
 catch(e){if(id===generation)issue.value=e instanceof Error?e.message:'读取失败'}
 finally{if(id===generation)working.value=false}
}
watch(()=>props.revision,()=>void refresh(),{immediate:true})
onUnmounted(()=>generation++)
</script>
<template>
<section class="panel download-history" aria-label="模型下载历史" :aria-busy="working">
 <div class="section-head"><div><h2>模型下载历史</h2><p>最近 30 条服务端记录 · 重启后仍可核对下载结果</p></div><div class="history-actions"><select v-model="filter" aria-label="筛选下载状态"><option value="ALL">全部状态</option><option v-for="(label,key) in labels" :key="key" :value="key">{{label}}</option></select><button class="secondary" type="button" :disabled="working||busy" @click="refresh">{{working?'读取中…':'刷新记录'}}</button></div></div>
 <p v-if="issue" class="info" role="status">{{issue}}{{loaded?' · 下方为上次读取记录。':''}}</p>
 <div v-if="loaded" class="history-metrics" :class="{stale:!!issue}"><div v-for="item in [{label:'最近记录',count:summary.total},{label:'进行中',count:summary.active},{label:'已完成',count:summary.succeeded},{label:'失败 / 待核实',count:summary.failed+summary.uncertain}]" :key="item.label"><small>{{item.label}}</small><strong>{{item.count}}</strong></div></div>
 <p v-if="loaded&&!visible.length" class="empty">没有符合条件的下载记录。</p>
 <p v-else-if="!loaded&&!issue" class="empty">正在读取下载历史…</p>
 <article v-for="row in visible" :key="row.id" class="history-row"><div><strong>{{row.model}}</strong><small>{{new Date(row.updatedAt).toLocaleString('zh-CN',{hour12:false})}}</small><small v-if="row.error">{{row.error}}</small></div><span class="state-chip" :class="row.state==='SUCCEEDED'?'state-completed':row.state==='FAILED'?'state-failed':''">{{labels[row.state]}}</span><button type="button" class="secondary" :disabled="busy||working||!!issue||isActivePull(row.state)" @click="emit('select-model',row.model)">填入下载框</button></article>
 <p class="history-note">待核实表示未保存终态，不代表下载失败。先核对本地模型库；填入标签不会自动发起下载。</p>
</section>
</template>
<style scoped>
.download-history .section-head,.history-actions{display:flex;flex-wrap:wrap;align-items:center;gap:10px}.history-actions select{min-width:110px}.history-metrics{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:10px;margin:12px 0}.history-metrics>div{padding:12px;border:1px solid var(--border);border-radius:8px;background:light-dark(#f7f9fc,var(--night-subtle));min-width:0}.history-metrics small,.history-metrics strong{display:block}.history-metrics small{font-size:12px;color:var(--muted)}.history-metrics strong{font-size:22px;font-variant-numeric:tabular-nums}.history-metrics.stale{opacity:.7}@media(max-width:650px){.history-metrics{grid-template-columns:repeat(2,minmax(0,1fr))}}.history-row{display:grid;grid-template-columns:minmax(0,1fr) auto auto;align-items:center;gap:12px;padding:12px 0;border-bottom:1px solid var(--border)}.history-row strong,.history-row small{display:block;overflow-wrap:anywhere}.history-row small,.history-note{font-size:12px;color:var(--muted);line-height:1.6}.history-row button{white-space:nowrap}@media(max-width:600px){.history-row{grid-template-columns:minmax(0,1fr) auto}.history-row button{grid-column:1/-1;justify-self:start}}
</style>
