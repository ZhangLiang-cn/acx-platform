<script setup lang="ts">
import {ref,onUnmounted} from 'vue'
import type {TaskArtifact,TaskArtifactAccess} from '../task-artifact'
import {validArtifact,verifyArtifact,saveArtifact} from '../artifact-download'
const props=defineProps<{taskId:string,busy:boolean,access:TaskArtifactAccess}>()
const meta=ref<TaskArtifact|null>(null),working=ref(false),issue=ref('')
let generation=0
onUnmounted(()=>generation++)
async function download(){
 if(working.value||props.busy)return
 const ticket=++generation;working.value=true;issue.value=''
 try{
  const artifact=await props.access.ensure(props.taskId)
  if(ticket!==generation)return
  if(!validArtifact(artifact,props.taskId))throw Error('交付元数据不合法')
  meta.value=artifact
  const blob=await props.access.download(artifact)
  if(ticket!==generation)return
  await verifyArtifact(artifact,blob)
  if(ticket!==generation)return
  saveArtifact(blob,artifact.filename)
 }catch(e){if(ticket===generation)issue.value=e instanceof Error?e.message:'交付下载失败'}
 finally{if(ticket===generation)working.value=false}
}
</script>
<template>
<div class="artifact-panel">
 <button type="button" class="secondary" :disabled="busy||working" @click="download">{{working?'正在校验…':'下载已归档 TXT'}}</button>
 <p v-if="issue" class="error" role="alert">{{issue}}</p>
 <div v-if="meta" class="artifact-meta"><strong>{{meta.filename}}</strong><small>{{meta.bytes}} 字节 · 节点 {{meta.stepNo}} · UTF-8</small><small>SHA-256</small><code>{{meta.sha256}}</code></div>
 <small>服务端持久化快照，下载前核验完整性；旧任务首次下载时补建。</small>
</div>
</template>
<style scoped>
.artifact-panel{margin:12px 0;display:grid;gap:8px;justify-items:start}.artifact-meta{display:grid;gap:4px;background:#f7f9fc;border:1px solid #dce5f0;border-radius:8px;padding:10px;max-width:100%;overflow-wrap:anywhere}.artifact-meta code{font-size:12px;overflow-wrap:anywhere}.artifact-panel small{color:#65758b}
</style>
