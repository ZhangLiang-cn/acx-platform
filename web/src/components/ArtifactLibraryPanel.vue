<script setup lang="ts">
import {ref,onUnmounted} from 'vue'
import type {ArtifactLibraryAccess,TaskArtifactEntry,TaskArtifactPage,ArtifactFormat} from '../task-artifact'
import {validArtifact,verifyArtifact,saveArtifact} from '../artifact-download'
const props=defineProps<{busy:boolean,access:ArtifactLibraryAccess}>()
const query=ref(''),submitted=ref(''),result=ref<TaskArtifactPage|null>(null),working=ref(false),issue=ref(''),active=ref('')
const format=ref<ArtifactFormat>('TXT')
let generation=0
onUnmounted(()=>generation++)
async function search(page=0){
 if(props.busy||working.value||active.value||page<0||page>1000)return
 const ticket=++generation,term=page===0?query.value.trim():submitted.value
 working.value=true;issue.value=''
 try{
  const data=await props.access.list(term,page)
  if(ticket===generation){if(data.page!==page||!Array.isArray(data.items)||data.items.length>20)throw Error('文件列表响应异常');result.value=data;submitted.value=term}
 }catch(e){if(ticket===generation)issue.value=e instanceof Error?e.message:'读取失败'}
 finally{if(ticket===generation)working.value=false}
}
async function download(entry:TaskArtifactEntry){
 if(props.busy||working.value||active.value)return
 const ticket=++generation,source=entry.artifact,selected=format.value;active.value=source.taskId;issue.value=''
 try{
  if(!validArtifact(source,source.taskId))throw Error('交付元数据不合法')
  const a=selected==='TXT'?source:await props.access.variant(source.taskId,selected)
  if(ticket!==generation)return
  if(!validArtifact(a,source.taskId,selected))throw Error('导出元数据不合法')
  const blob=await props.access.download(a)
  await verifyArtifact(a,blob)
  if(ticket===generation)saveArtifact(blob,a.filename)
 }catch(e){if(ticket===generation)issue.value=e instanceof Error?e.message:'下载失败'}
 finally{if(ticket===generation)active.value=''}
}
function date(value:string){const d=new Date(value);return Number.isNaN(d.getTime())?value:d.toLocaleString('zh-CN',{hour12:false})}
</script>
<template>
<section class="artifact-library" aria-label="交付文件库">
 <header class="library-header"><div class="library-icon"><svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"/><path d="M8 13h8m-8 3h5"/></svg></div><div><h3>交付文件库</h3><p>已归档的任务成果 · 独立于任务列表</p></div></header>
 <form class="library-search" @submit.prevent="search(0)"><input aria-label="搜索交付文件" placeholder="任务名称或 ID" v-model="query" maxlength="120" :disabled="busy||working||!!active"><button type="submit" class="secondary" :disabled="busy||working||!!active">{{working?'读取中…':'查找文件'}}</button></form>
 <label class="library-format">下载格式<select aria-label="文件库下载格式" v-model="format" :disabled="busy||working||!!active"><option value="TXT">TXT · 原始文本</option><option value="DOCX">Word · DOCX</option></select></label>
 <p v-if="issue" role="alert" class="error">{{issue}}</p>
 <div v-if="!result" class="library-empty">查找已归档文件，无需再次运行模型。</div>
 <template v-else>
 <p class="library-caption" role="status">第 {{result.page+1}} 页 · {{result.items.length}} 个文件{{submitted?' · '+submitted:''}}</p>
 <div v-if="!result.items.length" class="library-empty">没有匹配的交付文件。</div>
 <article v-for="entry in result.items" :key="entry.artifact.taskId" class="file-row"><div class="file-type">TXT</div><div class="file-info"><strong>{{entry.title}}</strong><small>{{entry.modelName}} · {{entry.artifact.bytes}} B</small><small>{{date(entry.artifact.createdAt)}}</small><small class="hash" :title="entry.artifact.sha256">SHA-256 {{entry.artifact.sha256.slice(0,12)}}…</small></div><button type="button" class="secondary file-download" :aria-label="'下载文件 '+entry.title" :disabled="busy||working||!!active" @click="download(entry)">{{active===entry.artifact.taskId?'校验中…':'下载'}}</button></article>
 <div class="library-pagination"><button type="button" class="secondary" :disabled="busy||working||!!active||result.page===0" @click="search(result.page-1)">上一页</button><button type="button" class="secondary" :disabled="busy||working||!!active||!result.more||result.page===1000" @click="search(result.page+1)">下一页</button></div>
 </template>
</section>
</template>
<style scoped>
.artifact-library{margin-top:22px;padding-top:18px;border-top:1px solid var(--border,#e3e8ef);min-width:0}.library-header{display:flex;align-items:center;gap:12px;margin-bottom:14px}.library-header h3{font-size:15px;margin:0 0 4px}.library-header p{font-size:12px;margin:0;color:var(--muted,#65758b)}.library-icon{width:38px;height:38px;display:grid;place-items:center;border-radius:10px;background:#eaf0fa;color:#365c9b;flex-shrink:0}.library-icon svg{width:22px;height:22px}.library-search{display:flex;align-items:center;gap:8px;margin:0 0 10px}.library-search input{min-width:0;flex:1;margin:0}.library-search button,.file-download{flex-shrink:0}.library-empty{padding:16px 12px;border:1px dashed var(--border,#e3e8ef);border-radius:8px;background:#f8fafc;font-size:12px;color:var(--muted,#65758b)}.library-caption{font-size:12px;color:var(--muted,#65758b);overflow-wrap:anywhere}.file-row{display:flex;align-items:center;gap:10px;padding:12px 0;border-bottom:1px solid var(--border,#e3e8ef);min-width:0}.file-type{display:grid;place-items:center;flex:0 0 36px;height:42px;border-radius:7px;background:#f1f5fa;color:#31588d;font-weight:700;font-size:11px}.file-info{flex:1;min-width:0}.file-info strong,.file-info small{display:block;overflow-wrap:anywhere}.file-info strong{font-size:13px}.file-info small{font-size:11px;color:var(--muted,#65758b);margin-top:3px}.hash{font-family:monospace}.library-pagination{display:flex;justify-content:space-between;gap:8px;margin-top:12px}@media(max-width:450px){.file-row{flex-wrap:wrap}.file-download{margin-left:auto}.library-search{flex-wrap:wrap}}
.library-format{display:flex;align-items:center;gap:8px;font-size:12px;margin:0 0 10px}.library-format select{flex:1;min-width:0;margin:0}
</style>
