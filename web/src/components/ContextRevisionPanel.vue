<script setup lang="ts">
import {ref,watch,onUnmounted} from 'vue'
type Summary={revision:number,title:string,source:string,chars:number,savedAt:string}
type Revision={revision:number,title:string,source:string,content:string,savedAt:string}
const props=defineProps<{id:string,revision:number,busy:boolean,list:(id:string)=>Promise<Summary[]>,read:(id:string,version:number)=>Promise<Revision>,restore:(id:string,target:number,expected:number)=>Promise<void>}>()
const rows=ref<Summary[]|null>(null),selected=ref<Revision|null>(null),error=ref(''),reading=ref(false)
let generation=0
function reset(){generation++;rows.value=null;selected.value=null;error.value='';reading.value=false}
watch(()=>[props.id,props.revision],reset)
onUnmounted(reset)
async function perform(work:()=>Promise<void>){if(reading.value||props.busy)return;const ticket=++generation;error.value='';reading.value=true;try{await work()}catch(e){if(ticket===generation)error.value=e instanceof Error?e.message:'历史版本读取失败'}finally{if(ticket===generation)reading.value=false}}
async function load(){await perform(async()=>{const ticket=generation;const data=await props.list(props.id);if(ticket===generation){rows.value=data;selected.value=null}})}
async function select(version:number){await perform(async()=>{const ticket=generation;const data=await props.read(props.id,version);if(ticket===generation)selected.value=data})}
async function restoreSelected(){const target=selected.value?.revision;if(!target||reading.value||props.busy||!window.confirm('将历史版本恢复为新的当前版本？正文变化会使向量索引失效。'))return;await perform(()=>props.restore(props.id,target,props.revision))}
</script>
<template>
 <section class="revision-panel" aria-label="资料版本历史">
  <div class="section-head"><div><h3>版本历史</h3><p>最近 20 个历史快照；恢复创建新版本。删除资料会同时清除历史。</p></div><button type="button" class="secondary" :disabled="busy||reading" @click="load">{{reading?'读取中…':'读取版本历史'}}</button></div>
  <p v-if="error" class="error" role="alert">{{error}}</p>
  <p v-if="rows?.length===0" class="info">暂无历史快照。升级前的旧版本无法补录。</p>
  <div v-if="rows?.length" class="revision-list">
   <button v-for="row in rows" :key="row.revision" type="button" class="secondary" :disabled="busy||reading" @click="select(row.revision)">v{{row.revision}} · {{row.title}} · {{row.chars}} 字符</button>
  </div>
  <article v-if="selected" class="revision-preview"><div class="section-head"><div><strong>v{{selected.revision}} · {{selected.title}}</strong><p>{{selected.source}} · {{selected.savedAt}}</p></div><button type="button" class="primary" :disabled="busy||reading" @click="restoreSelected">恢复此版本</button></div><pre class="output">{{selected.content}}</pre></article>
 </section>
</template>
<style scoped>
.revision-panel{margin-top:16px;padding:16px;border:1px solid light-dark(#dce5f0,var(--night-border));background:light-dark(#f7f9fc,var(--night-subtle));border-radius:10px}
.revision-panel .section-head{flex-wrap:wrap;margin-bottom:8px}
.revision-list{display:flex;flex-wrap:wrap;gap:8px}
.revision-list button{white-space:normal;text-align:left;overflow-wrap:anywhere}
.revision-preview{margin-top:12px;border-top:1px solid light-dark(#dce5f0,var(--night-border));padding-top:12px}
.revision-preview pre{max-height:300px;overflow:auto;white-space:pre-wrap;overflow-wrap:anywhere}
</style>
