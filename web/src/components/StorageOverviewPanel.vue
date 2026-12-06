<script setup lang="ts">
import {ref,watch,onUnmounted} from 'vue'
import type {StorageOverview} from '../storage'
const props=defineProps<{busy:boolean,load:()=>Promise<StorageOverview>}>()
const snapshot=ref<StorageOverview|null>(null),working=ref(false),issue=ref('')
let generation=0,attempted=false
onUnmounted(()=>generation++)
const labels:Record<string,string>={TASKS:'任务与交付',CONTEXT:'知识与记忆',EVALUATION:'评测与试验',AUDIT:'审计与推理归档'}
function size(n:number){if(n<1024)return n+' B';if(n<1024**2)return (n/1024).toFixed(1)+' KiB';if(n<1024**3)return (n/1024**2).toFixed(1)+' MiB';return (n/1024**3).toFixed(2)+' GiB'}
async function refresh(){
 if(props.busy||working.value)return
 attempted=true;const id=++generation;working.value=true;issue.value=''
 try{const r=await props.load();if(!r||!Number.isSafeInteger(r.databaseBytes)||r.databaseBytes<0||!Array.isArray(r.groups)||r.groups.length!==4||new Set(r.groups.map(g=>g.name)).size!==4||r.groups.some(g=>!Object.hasOwn(labels,g.name)||!Number.isSafeInteger(g.bytes)||g.bytes<0)||!Number.isFinite(Date.parse(r.asOf)))throw Error('存储响应异常');if(id===generation)snapshot.value=r}
 catch(e){if(id===generation)issue.value=e instanceof Error?e.message:'读取失败'}
 finally{if(id===generation)working.value=false}
}
watch(()=>props.busy,b=>{if(!b&&!attempted)void refresh()},{immediate:true})
</script>
<template>
<section class="panel storage-panel" aria-label="数据存储与备份">
 <div class="section-head"><div><h2>数据存储与备份</h2><p>PostgreSQL 实际物理容量 · 管理端只读</p></div><button type="button" class="secondary" :disabled="busy||working" @click="refresh">{{working?'读取中…':'刷新存储'}}</button></div>
 <p v-if="issue" class="info" role="status">{{snapshot?'刷新失败，显示上次快照：':'读取失败：'}}{{issue}}</p>
 <div v-if="snapshot" class="storage-content">
  <div class="storage-total"><small>数据库总占用</small><strong>{{size(snapshot.databaseBytes)}}</strong><small>包括表、索引及系统对象</small></div>
  <div class="storage-groups"><div v-for="g in snapshot.groups" :key="g.name"><span>{{labels[g.name]}}</span><b>{{size(g.bytes)}}</b></div></div>
  <small>读取时间：{{new Date(snapshot.asOf).toLocaleString('zh-CN',{hour12:false})}}</small>
 </div><div v-else class="empty">{{working?'正在读取容量…':'暂无容量数据'}}</div>
 <div class="backup-guide"><div><strong>数据库备份</strong><p>在安装目录执行以下命令。备份独立于 Web 服务，不上传数据库，不自动覆盖数据。</p></div><code>powershell -File backup.ps1</code><p>升级前使用 -IncludeSecrets 同时备份 .env；须离线保护凭据。界面不读取备份目录，不显示虚假的备份成功状态。分组仅覆盖选定业务表，不含 Ollama 模型文件。</p></div>
</section>
</template>
<style scoped>
.storage-panel .section-head{flex-wrap:wrap}.storage-content{display:grid;grid-template-columns:minmax(140px,1fr) 2fr;gap:12px}.storage-total,.storage-groups{border:1px solid var(--border);border-radius:10px;padding:14px;background:light-dark(#f8fafc,var(--night-surface));min-width:0}.storage-total small,.storage-content>small{display:block;font-size:12px;color:var(--muted)}.storage-total strong{display:block;font-size:27px;line-height:1.5;overflow-wrap:anywhere;font-variant-numeric:tabular-nums}.storage-groups>div{display:flex;justify-content:space-between;gap:8px;padding:7px 0;border-bottom:1px solid var(--border);font-size:13px}.storage-groups>div:last-child{border:0}.storage-groups b{font-variant-numeric:tabular-nums}.storage-content>small{grid-column:1/-1}.backup-guide{margin-top:16px;padding-top:14px;border-top:1px solid var(--border)}.backup-guide p{font-size:12px;line-height:1.6;color:var(--muted);margin:6px 0}.backup-guide code{display:block;padding:10px;background:light-dark(#f4f6fa,var(--night-subtle));border-radius:6px;overflow-wrap:anywhere;font-size:12px}@media(max-width:650px){.storage-content{grid-template-columns:1fr}}
</style>
