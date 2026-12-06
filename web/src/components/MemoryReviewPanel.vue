<script setup lang="ts">
import {ref,watch,onUnmounted} from 'vue'
import type {MemoryReviewRequest,MemoryReviewReport} from '../memory-review'
const props=defineProps<{title:string,content:string,excludeId?:string,busy:boolean,review:(request:MemoryReviewRequest)=>Promise<MemoryReviewReport>}>()
const result=ref<MemoryReviewReport|null>(null),error=ref(''),reading=ref(false)
let generation=0
function reset(){generation++;result.value=null;error.value='';reading.value=false}
watch(()=>[props.title,props.content,props.excludeId],reset)
onUnmounted(reset)
const labels:Record<string,string>={EXACT_BODY:'正文完全重复',NORMALIZED_BODY:'规范化正文相同',SAME_TITLE:'同名候选',LEXICAL_OVERLAP:'词项相似'}
async function inspect(){
 if(reading.value||props.busy||!props.title.trim()||!props.content.trim())return
 const current=++generation
 result.value=null;error.value='';reading.value=true
 try{const data=await props.review({title:props.title,content:props.content,excludeId:props.excludeId});if(current===generation)result.value=data}
 catch(e){if(current===generation)error.value=e instanceof Error?e.message:'记忆审查失败'}
 finally{if(current===generation)reading.value=false}
}
</script>
<template>
 <section class="memory-review" aria-label="长期记忆候选审查">
  <div class="section-head"><div><h3>长期记忆候选审查</h3><p>在当前知识库内检查重复与相似记忆，不调用外部模型，不自动写入或合并。</p></div>
   <button type="button" class="secondary" :disabled="busy||reading||!title.trim()||!content.trim()" @click="inspect">{{reading?'审查中…':'检查已有记忆'}}</button></div>
  <p v-if="error" class="error" role="alert">{{error}}</p>
  <div v-if="result" role="status">
   <p>检查 {{result.reviewed}} 条记忆，发现 {{result.matching}} 个候选<span v-if="result.truncated">（展示前 10 条）</span>。相似不等于冲突，无候选不证明没有冲突。</p>
   <article v-for="match in result.matches" :key="match.id" class="memory-review-match">
    <div class="section-head"><strong>{{match.title}}</strong><span class="tag">{{labels[match.reason]||match.reason}}</span></div>
    <small>{{match.source}} · v{{match.revision}} · 词项重合 {{Math.round(match.overlap*100)}}%</small>
    <pre>{{match.excerpt}}</pre>
   </article>
  </div>
 </section>
</template>
<style scoped>
.memory-review{border:1px solid light-dark(#dce5f0,var(--night-border));background:light-dark(#f7f9fc,var(--night-subtle));border-radius:10px;padding:16px;margin:16px 0}
.memory-review .section-head{margin-bottom:8px;flex-wrap:wrap}
.memory-review-match{background:var(--acx-surface);border:1px solid light-dark(#dce5f0,var(--night-border));border-radius:8px;padding:12px;margin-top:8px}
.memory-review-match small{color:light-dark(#65758b,var(--night-muted))}
.memory-review-match pre{white-space:pre-wrap;overflow-wrap:anywhere;margin:8px 0 0;font:inherit;max-height:160px;overflow:auto}
</style>
