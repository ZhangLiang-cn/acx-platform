<script setup lang="ts">
import {ref,onUnmounted} from 'vue'
import type {TaskArtifact,TaskArtifactAccess,ArtifactFormat} from '../task-artifact'
import {artifactFormats} from '../task-artifact'
import {validArtifact,verifyArtifact,saveArtifact} from '../artifact-download'
const props=defineProps<{taskId:string,busy:boolean,access:TaskArtifactAccess}>()
const meta=ref<TaskArtifact|null>(null),working=ref(false),issue=ref('')
const format=ref<ArtifactFormat>('TXT')
const verification=ref<'sha256'|'bytes'|null>(null)
let generation=0
onUnmounted(()=>generation++)
async function download(){
 if(working.value||props.busy)return
 const ticket=++generation;working.value=true;issue.value='';meta.value=null;verification.value=null
 try{
  const source=await props.access.ensure(props.taskId)
  if(ticket!==generation)return
  if(!validArtifact(source,props.taskId))throw Error('原始归档元数据不合法')
  const selected=format.value
  const artifact=selected==='TXT'?source:await props.access.variant(props.taskId,selected)
  if(ticket!==generation)return
  if(!validArtifact(artifact,props.taskId,selected))throw Error('交付元数据不合法')
  const blob=await props.access.download(artifact)
  if(ticket!==generation)return
  const verified=await verifyArtifact(artifact,blob)
  if(ticket!==generation)return
  saveArtifact(blob,artifact.filename)
  meta.value=artifact;verification.value=verified
 }catch(e){if(ticket===generation)issue.value=e instanceof Error?e.message:'交付下载失败'}
 finally{if(ticket===generation)working.value=false}
}
</script>
<template>
<div class="artifact-panel">
 <div class="export-bar"><label class="format-label">交付格式<select v-model="format" aria-label="任务交付格式" :disabled="busy||working" @change="meta=null;verification=null;issue=''"><option v-for="item in artifactFormats" :key="item.value" :value="item.value">{{item.label}}</option></select></label><button type="button" class="primary" :disabled="busy||working" @click="download">{{working?'正在校验…':'下载已归档 '+format}}</button></div>
 <p v-if="issue" class="error" role="alert">{{issue}}</p>
 <div v-if="meta" class="artifact-meta"><strong>{{meta.filename}}</strong><small>{{meta.bytes}} 字节 · 节点 {{meta.stepNo}} · {{format}}</small><small role="status" class="download-verification">{{verification==='sha256'?'SHA-256 校验通过，已发起下载':'字节数校验通过，已发起下载（浏览器不支持 SHA-256）'}}</small><details><summary>归档文件指纹</summary><code>{{meta.sha256}}</code></details></div>
 <small>原文归档不变；Word 为纯文本段落，Excel 每行一个文本单元格，PowerPoint 为原文分页演示，PDF 为 A4 中文文本排版（不支持的字形会明确报错），ZIP 包含原文与 SHA-256 清单。Markdown 是未经 HTML 清理的原始内容，请以文本方式打开。转换不调用模型。</small>
</div>
</template>
<style scoped>
.artifact-panel{margin:12px 0;display:grid;gap:8px;justify-items:start}.artifact-meta{display:grid;gap:4px;background:light-dark(#f7f9fc,var(--night-subtle));border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:8px;padding:10px;max-width:100%;overflow-wrap:anywhere}.artifact-meta code{font-size:12px;overflow-wrap:anywhere}.artifact-panel small{color:light-dark(#65758b,var(--night-muted))}
.export-bar{display:flex;align-items:flex-end;gap:10px;flex-wrap:wrap;width:100%}.format-label{display:grid;gap:5px;min-width:0;flex:1;max-width:260px;font-size:12px}.format-label select{margin:0}.export-bar button{flex-shrink:0}
.artifact-meta{width:100%;padding:14px;gap:6px}.artifact-meta summary{cursor:pointer;font-size:12px;color:light-dark(#31588d,var(--night-muted))}.artifact-meta code{display:block;padding-top:6px}.download-verification{font-weight:600}.artifact-panel .format-label{margin:0}.export-bar{align-items:flex-end}@media(max-width:450px){.format-label{max-width:none;flex-basis:100%}.export-bar button{width:100%}}
</style>
