<script setup lang="ts">
import {ref,watch,onUnmounted} from 'vue'
import type {ArtifactLibraryAccess,TaskArtifactEntry,TaskArtifactPage,ArtifactFormat} from '../task-artifact'
import {artifactFormats} from '../task-artifact'
import {validArtifact,verifyArtifact,saveArtifact} from '../artifact-download'
const props=defineProps<{busy:boolean,access:ArtifactLibraryAccess}>()
const query=ref(''),submitted=ref(''),result=ref<TaskArtifactPage|null>(null),working=ref(false),issue=ref(''),active=ref('')
const format=ref<ArtifactFormat>('TXT')
const attempted=ref(false),stale=ref(false),downloadStatus=ref('')
const preview=ref<{title:string,text:string,sha:string,bytes:number,verification:'sha256'|'bytes'}|null>(null)
const activeAction=ref<'preview'|'download'|''>('')
let generation=0
onUnmounted(()=>generation++)
async function search(page=0){
 if(props.busy||working.value||active.value||page<0||page>1000)return
 const ticket=++generation,term=page===0?query.value.trim():submitted.value
 attempted.value=true;working.value=true;issue.value='';downloadStatus.value='';preview.value=null
 try{
  const data=await props.access.list(term,page)
  if(ticket===generation){if(data.page!==page||!Array.isArray(data.items)||data.items.length>20||typeof data.more!=='boolean'||data.items.some(e=>!e?.artifact||!validArtifact(e.artifact,e.artifact.taskId)||typeof e.title!=='string'||typeof e.modelName!=='string'))throw Error('文件列表响应异常');result.value=data;submitted.value=term;stale.value=false}
 }catch(e){if(ticket===generation){issue.value=e instanceof Error?e.message:'读取失败';stale.value=!!result.value}}
 finally{if(ticket===generation)working.value=false}
}
watch(()=>props.busy, busy=>{if(!busy&&!attempted.value)void search(0)},{immediate:true})
function reset(){query.value='';void search(0)}
async function download(entry:TaskArtifactEntry){
 if(props.busy||working.value||active.value)return
 const ticket=++generation,source=entry.artifact,selected=format.value;active.value=source.taskId;activeAction.value='download';issue.value='';downloadStatus.value=''
 try{
  if(!validArtifact(source,source.taskId))throw Error('交付元数据不合法')
  const a=selected==='TXT'?source:await props.access.variant(source.taskId,selected)
  if(ticket!==generation)return
  if(!validArtifact(a,source.taskId,selected))throw Error('导出元数据不合法')
  const blob=await props.access.download(a)
  const verified=await verifyArtifact(a,blob)
  if(ticket===generation){saveArtifact(blob,a.filename);downloadStatus.value=selected+' · '+(verified==='sha256'?'SHA-256 校验通过':'仅字节数校验通过')+'，已发起下载。'}
 }catch(e){if(ticket===generation)issue.value=e instanceof Error?e.message:'下载失败'}
 finally{if(ticket===generation){active.value='';activeAction.value=''}}
}
async function inspect(entry:TaskArtifactEntry){
 if(props.busy||working.value||active.value)return
 const ticket=++generation,a=entry.artifact;active.value=a.taskId;activeAction.value='preview';issue.value='';preview.value=null
 try{
  if(!validArtifact(a,a.taskId))throw Error('交付元数据不合法')
  const blob=await props.access.download(a)
  const verification=await verifyArtifact(a,blob)
  const text=new TextDecoder('utf-8',{fatal:true,ignoreBOM:true}).decode(await blob.arrayBuffer())
  if(ticket===generation)preview.value={title:entry.title,text,sha:a.sha256,bytes:a.bytes,verification}
 }catch(e){if(ticket===generation)issue.value=e instanceof Error?e.message:'预览失败'}
 finally{if(ticket===generation){active.value='';activeAction.value=''}}
}
function date(value:string){const d=new Date(value);return Number.isNaN(d.getTime())?value:d.toLocaleString('zh-CN',{hour12:false})}
</script>
<template>
<section class="artifact-library" aria-label="交付文件库">
 <header class="library-header"><div class="library-icon"><svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"/><path d="M8 13h8m-8 3h5"/></svg></div><div><h3>交付文件库</h3><p>已归档的任务成果 · 独立于任务列表</p></div><button class="secondary library-refresh" type="button" :disabled="busy||working||!!active" @click="search(0)" aria-label="刷新交付文件">刷新</button></header>
 <form class="library-search" @submit.prevent="search(0)"><input aria-label="搜索交付文件" placeholder="任务名称或 ID" v-model="query" maxlength="120" :disabled="busy||working||!!active"><button type="submit" class="secondary" :disabled="busy||working||!!active">{{working?'读取中…':'查找文件'}}</button><button v-if="query||submitted" class="secondary" type="button" :disabled="busy||working||!!active" @click="reset">清除</button></form>
 <label class="library-format">下载格式<select aria-label="文件库下载格式" v-model="format" :disabled="busy||working||!!active"><option v-for="item in artifactFormats" :key="item.value" :value="item.value">{{item.label}}</option></select></label>
 <p v-if="issue" role="alert" class="error">{{issue}}</p>
 <p v-if="downloadStatus" role="status" class="library-download-status">{{downloadStatus}}</p>
 <p v-if="format==='PDF'" class="library-caption">A4 文本文档 · 嵌入中文字体 · 不支持的字符将明确报错。</p>
 <p v-if="format==='PPTX'" class="library-caption">16:9 文本分页演示 · 不调用模型 · 最多64页。</p>
 <p v-if="format==='MD'" class="library-caption">原始内容未经 HTML 清理，请使用可信编辑器以文本方式打开。</p>
 <div v-if="!result" class="library-empty" role="status">{{working||!attempted?'正在读取归档文件…':issue?'文件列表暂不可用，请刷新重试。':'尚未读取归档文件。'}}</div>
 <template v-else>
 <p v-if="stale" class="library-stale" role="status">刷新失败，以下为上次成功读取的列表。</p>
 <p class="library-caption" role="status">第 {{result.page+1}} 页 · {{result.items.length}} 个文件{{submitted?' · '+submitted:''}}</p>
 <div v-if="!result.items.length" class="library-empty">{{submitted?'没有匹配的交付文件。':'暂无已归档文件，完成任务后可在此查看。'}}</div>
 <article v-for="entry in result.items" :key="entry.artifact.taskId" class="file-row"><div class="file-type" title="原始归档格式">TXT</div><div class="file-info"><strong>{{entry.title}}</strong><small>{{entry.modelName}} · {{entry.artifact.bytes}} B</small><small>{{date(entry.artifact.createdAt)}}</small><small class="hash" :title="entry.artifact.sha256">SHA-256 {{entry.artifact.sha256.slice(0,12)}}…</small></div><div class="file-actions"><button type="button" class="secondary" :aria-label="'预览文件 '+entry.title" :disabled="busy||working||!!active" @click="inspect(entry)">{{active===entry.artifact.taskId&&activeAction==='preview'?'读取中…':'预览'}}</button><button type="button" class="secondary file-download" :aria-label="'下载文件 '+entry.title" :disabled="busy||working||!!active" @click="download(entry)">{{active===entry.artifact.taskId&&activeAction==='download'?'校验中…':'下载'}}</button></div></article>
 <section v-if="preview" class="file-preview" aria-label="归档原文预览"><div class="preview-header"><div><strong>{{preview.title}}</strong><small>原始文本 · {{preview.bytes.toLocaleString('zh-CN')}} 字节</small></div><button type="button" class="secondary" @click="preview=null">关闭</button></div><div class="preview-verification" role="status"><span :class="['verification-dot',preview.verification]"></span>{{preview.verification==='sha256'?'浏览器 SHA-256 校验通过':'仅浏览器字节数校验通过（当前环境不支持 SHA-256）'}}</div><details class="preview-fingerprint"><summary>归档 SHA-256 指纹</summary><code>{{preview.sha}}</code></details><pre tabindex="0">{{preview.text}}</pre></section>
 <div class="library-pagination"><button type="button" class="secondary" :disabled="busy||working||!!active||result.page===0" @click="search(result.page-1)">上一页</button><button type="button" class="secondary" :disabled="busy||working||!!active||!result.more||result.page===1000" @click="search(result.page+1)">下一页</button></div>
 </template>
</section>
</template>
<style scoped>
.artifact-library{margin-top:22px;padding-top:18px;border-top:1px solid var(--border,light-dark(#e3e8ef,var(--night-border)));min-width:0}.library-header{display:flex;align-items:center;gap:12px;margin-bottom:14px}.library-header h3{font-size:15px;margin:0 0 4px}.library-header p{font-size:12px;margin:0;color:var(--muted,light-dark(#65758b,var(--night-muted)))}.library-icon{width:38px;height:38px;display:grid;place-items:center;border-radius:10px;background:light-dark(#eaf0fa,var(--night-subtle));color:light-dark(#365c9b,var(--night-muted));flex-shrink:0}.library-icon svg{width:22px;height:22px}.library-search{display:flex;align-items:center;gap:8px;margin:0 0 10px}.library-search input{min-width:0;flex:1;margin:0}.library-search button,.file-download{flex-shrink:0}.library-empty{padding:16px 12px;border:1px dashed var(--border,light-dark(#e3e8ef,var(--night-border)));border-radius:8px;background:light-dark(#f8fafc,var(--night-surface));font-size:12px;color:var(--muted,light-dark(#65758b,var(--night-muted)))}.library-caption{font-size:12px;color:var(--muted,light-dark(#65758b,var(--night-muted)));overflow-wrap:anywhere}.file-row{display:flex;align-items:center;gap:10px;padding:12px 0;border-bottom:1px solid var(--border,light-dark(#e3e8ef,var(--night-border)));min-width:0}.file-type{display:grid;place-items:center;flex:0 0 36px;height:42px;border-radius:7px;background:light-dark(#f1f5fa,var(--night-subtle));color:light-dark(#31588d,var(--night-muted));font-weight:700;font-size:11px}.file-info{flex:1;min-width:0}.file-info strong,.file-info small{display:block;overflow-wrap:anywhere}.file-info strong{font-size:13px}.file-info small{font-size:11px;color:var(--muted,light-dark(#65758b,var(--night-muted)));margin-top:3px}.hash{font-family:monospace}.library-pagination{display:flex;justify-content:space-between;gap:8px;margin-top:12px}@media(max-width:450px){.file-row{flex-wrap:wrap}.file-download{margin-left:auto}.library-search{flex-wrap:wrap}}
.library-format{display:flex;align-items:center;gap:8px;font-size:12px;margin:0 0 10px}.library-format select{flex:1;min-width:0;margin:0}
.file-actions{display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-end}.file-type.docx{background:light-dark(#e8effc,var(--night-subtle));color:light-dark(#2455a6,var(--night-blue))}.file-type.xlsx{background:light-dark(#e7f3eb,var(--night-teal-bg));color:light-dark(#217346,var(--night-green))}.file-preview{margin:14px 0;padding:12px;border:1px solid var(--border,light-dark(#dce5f0,var(--night-border)));border-radius:10px;background:light-dark(#fff,var(--night-surface));min-width:0}.preview-header{display:flex;align-items:center;justify-content:space-between;gap:10px}.preview-header strong,.preview-header small{display:block;overflow-wrap:anywhere}.preview-header small{color:light-dark(#65758b,var(--night-muted));font-size:11px;margin-top:4px}.file-preview pre{max-height:280px;overflow:auto;white-space:pre-wrap;overflow-wrap:anywhere;background:light-dark(#f7f9fc,var(--night-subtle));border-radius:6px;padding:12px;font-size:12px;line-height:1.6;margin:10px 0 0}
 .file-preview{padding:16px;border-radius:12px;box-shadow:0 2px 8px #1b2f4c08}.preview-header{padding-bottom:12px;border-bottom:1px solid var(--border,light-dark(#dce5f0,var(--night-border)))}.preview-verification{display:flex;align-items:center;gap:8px;font-size:12px;color:light-dark(#536784,var(--night-muted));margin:12px 0;overflow-wrap:anywhere}.verification-dot{width:8px;height:8px;border-radius:50%;background:#a07834;flex-shrink:0}.verification-dot.sha256{background:#268660}.preview-fingerprint{font-size:12px;color:light-dark(#536784,var(--night-muted))}.preview-fingerprint summary{cursor:pointer}.preview-fingerprint code{display:block;overflow-wrap:anywhere;padding:8px 0}.file-preview pre{max-height:360px;line-height:1.75;font-size:13px}.file-actions button{min-height:36px;padding:7px 12px}.file-row:hover{background:light-dark(#f8fafc,var(--night-surface))}.file-row{padding:12px 8px;border-radius:6px}.preview-header>div{min-width:0;flex:1}.preview-header button{flex-shrink:0}@media(max-width:450px){.file-actions{width:100%;justify-content:flex-end}.library-search input{flex-basis:100%}.preview-header{align-items:flex-start}.file-preview{padding:12px}}
 .library-header>div:nth-child(2){min-width:0;flex:1}.library-refresh{padding:6px 12px;min-height:34px;font-size:12px}.library-stale{font-size:12px;padding:8px 10px;border:1px solid light-dark(#e6d5ae,var(--night-amber-border));border-radius:6px;background:light-dark(#fffaf0,var(--night-amber-bg));color:light-dark(#805d23,var(--night-amber))}.library-search button{font-size:12px;padding:8px 12px}.library-search input{font-size:13px}.library-caption{font-variant-numeric:tabular-nums}
.library-download-status{font-size:12px;border-left:3px solid #6b87a8;padding:8px 10px;background:light-dark(#f5f8fc,var(--night-subtle));color:light-dark(#425d7d,var(--night-muted));overflow-wrap:anywhere}.library-format select{font-size:13px}
</style>
