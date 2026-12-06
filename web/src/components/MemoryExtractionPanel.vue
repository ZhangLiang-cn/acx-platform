<script setup lang="ts">
import {ref,watch,onUnmounted,computed} from 'vue'
import type {MemoryExtractionRequest,MemoryCandidate,MemoryExtractionResult} from '../memory-extraction'
const props=defineProps<{models:{id:string,name:string}[],busy:boolean,extract:(request:MemoryExtractionRequest)=>Promise<MemoryExtractionResult>}>()
const emit=defineEmits<{select:[candidate:MemoryCandidate]}>()
const model=ref(''),source=ref(''),consent=ref(false),reading=ref(false),result=ref<MemoryExtractionResult|null>(null),error=ref('')
let generation=0
function reset(){generation++;result.value=null;error.value='';reading.value=false;consent.value=false}
watch([model,source],reset)
onUnmounted(reset)
const valid=computed(()=>source.value.trim().length>0&&source.value.length<=6000&&source.value.split(/\r\n|\r|\n/).length<=60&&source.value.split(/\r\n|\r|\n/).every(line=>line.trim().length<=500))
async function run(){
 if(reading.value||props.busy||!consent.value||!valid.value||!props.models.some(m=>m.id===model.value))return
 const ticket=++generation;reading.value=true;result.value=null;error.value='';const request={modelId:model.value,text:source.value,consent:true};consent.value=false
 try{const data=await props.extract(request);if(ticket===generation)result.value=data}
 catch(e){if(ticket===generation)error.value=(e instanceof Error?e.message:'提取失败')+'；请求可能已经产生费用，请勿直接重复提交。'}
 finally{if(ticket===generation)reading.value=false}
}
</script>
<template>
 <section class="memory-extraction" aria-label="长期记忆候选提取">
  <div class="section-head"><div><h3>模型辅助记忆提取</h3><p>从你提供的原文选择长期有效的事实或偏好。最多一次推理、128 输出 Token，不自动保存。</p></div></div>
  <label>提取模型<select v-model="model" :disabled="busy||reading"><option value="">请选择模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label>
  <label>待提取原文<textarea v-model="source" maxlength="6000" rows="5" :disabled="busy||reading" placeholder="每行一条陈述，最多60行，每行500字符。不要输入密码、密钥或敏感信息。"/></label>
  <label class="consent"><input v-model="consent" type="checkbox" :disabled="busy||reading"><span>授权将原文发送给所选模型，可能产生推理费用。</span></label>
  <button class="primary" type="button" :disabled="busy||reading||!model||!valid||!consent" @click="run">{{reading?'正在提取…':'提取记忆候选'}}</button>
  <p v-if="error" role="alert" class="error">{{error}}</p>
  <div v-if="result" role="status">
   <p>调用 {{result.dispatches}} 次 · Token {{result.tokens??'未知'}} · {{result.latencyMs}} ms</p>
   <p v-if="result.status==='INVALID_OUTPUT'" class="info">模型输出不符合行号协议，未生成候选；不自动重试。</p>
   <p v-else-if="!result.candidates.length">未选择候选，不代表原文没有可保存事实。</p>
   <article v-for="candidate in result.candidates" :key="candidate.line"><small>原文第 {{candidate.line}} 行 · 待人工确认</small><p>{{candidate.content}}</p><button class="secondary" type="button" :disabled="busy" @click="emit('select',candidate)">用作记忆草稿</button></article>
  </div>
 </section>
</template>
<style scoped>
.memory-extraction{border:1px solid light-dark(#dce5f0,var(--night-border));background:light-dark(#f7f9fc,var(--night-subtle));border-radius:10px;padding:16px;margin:16px 0}
.memory-extraction article{margin-top:10px;border:1px solid light-dark(#dce5f0,var(--night-border));background:var(--acx-surface);border-radius:8px;padding:12px;overflow-wrap:anywhere}
.memory-extraction .consent{display:flex;align-items:center;gap:8px}.memory-extraction .consent input{width:auto;margin:0}
.memory-extraction article small{color:light-dark(#65758b,var(--night-muted))}
</style>
