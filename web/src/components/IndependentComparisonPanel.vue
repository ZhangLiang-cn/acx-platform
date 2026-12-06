<script setup lang="ts">
import {computed,ref} from 'vue'
import type {ComparisonRequest,ComparisonResult} from '../cognitive-comparison'
const props=defineProps<{models:{id:string,name:string,type:string}[],busy:boolean,result:ComparisonResult|null,submitted:ComparisonRequest|null}>()
const emit=defineEmits<{run:[request:ComparisonRequest]}>()
const primary=ref(''),verifier=ref(''),question=ref(''),budget=ref(512),consent=ref(false)
const canRun=computed(()=>!props.busy&&consent.value&&question.value.trim().length>0&&question.value.length<=8000&&primary.value!==verifier.value&&props.models.some(m=>m.id===primary.value)&&props.models.some(m=>m.id===verifier.value))
const labels:Record<string,string>={EXACT_AGREEMENT:'文本完全一致',DIFFERENT_OUTPUT:'输出不同',INCONCLUSIVE:'无法比较'}
function submit(){if(!canRun.value)return;emit('run',{primaryId:primary.value,verifierId:verifier.value,question:question.value,maxOutputTokens:budget.value,consent:true});consent.value=false}
</script>

<template>
  <section class="comparison-panel">
    <header><h2>双模型独立比较</h2><p>两个模型分别接收同一问题，不互相读取输出。最多两次请求，不自动改写答案。</p></header>
    <form @submit.prevent="submit">
      <div class="comparison-fields">
        <label>主模型<select v-model="primary" :disabled="busy" required><option value="">请选择</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}} · {{m.type}}</option></select></label>
        <label>复核模型<select v-model="verifier" :disabled="busy" required><option value="">请选择</option><option v-for="m in models.filter(x=>x.id!==primary)" :key="m.id" :value="m.id">{{m.name}} · {{m.type}}</option></select></label>
        <label>单次输出预算<select v-model.number="budget" :disabled="busy"><option :value="128">128 Token</option><option :value="256">256 Token</option><option :value="512">512 Token</option></select></label>
      </div>
      <label>待比较问题<textarea v-model="question" maxlength="8000" rows="3" :disabled="busy" required /></label>
      <label class="comparison-consent"><input v-model="consent" type="checkbox" :disabled="busy">确认向两个所选模型发送问题；云端调用可能产生费用。</label>
      <button type="submit" class="primary" :disabled="!canRun">执行独立比较</button>
    </form>
    <div v-if="result&&submitted" class="comparison-result">
      <h3>{{labels[result.status]||result.status}}</h3>
      <p>尝试分发 {{result.attemptedDispatches}} 次 · 总 Token：{{result.totalTokens??'未知'}}</p>
      <details><summary>本次原始问题</summary><pre>{{submitted.question}}</pre></details>
      <div class="comparison-outputs">
        <article v-for="(a,i) in [result.primary,result.verifier]" :key="i"><h4>{{i===0?'主模型':'复核模型'}} · {{a.modelId}}</h4><small>{{a.outcome==='COMPLETE'?'正常输出':'输出不可用'}} · {{a.latencyMs}} ms · Token {{a.tokens??'未知'}}</small><p v-if="a.error" class="error">{{a.error}}</p><pre>{{a.content||'无有效文本'}}</pre></article>
      </div>
      <p>仅判定去除首尾空白后的文本是否一致；不同答案未必矛盾，一致也不证明事实正确。两个配置可能使用相同模型权重。</p>
    </div>
  </section>
</template>

<style scoped>
.comparison-panel{background:light-dark(#fff,var(--night-surface));border:1px solid light-dark(#e2e7ed,var(--night-border));border-radius:6px;padding:20px 22px;margin-bottom:16px}
header h2{font-size:16px;margin:0;color:light-dark(#25364a,var(--night-ink))}header p,.comparison-result p{font-size:12px;color:light-dark(#66758a,var(--night-muted));line-height:1.65}
form{display:grid;gap:12px}.comparison-fields{display:grid;grid-template-columns:1fr 1fr 150px;gap:12px}
label{display:grid;gap:5px;min-width:0}select,textarea{width:100%;box-sizing:border-box}.comparison-consent{display:flex;align-items:center;gap:8px;font-weight:400}.comparison-consent input{width:auto}
form button{justify-self:start}.comparison-result{margin-top:18px;border-top:1px solid light-dark(#e2e7ed,var(--night-border));padding-top:12px}.comparison-result h3{margin:0;font-size:15px}
.comparison-outputs{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px;margin-top:12px}.comparison-outputs article{border:1px solid light-dark(#e2e7ed,var(--night-border));border-radius:4px;padding:12px;min-width:0}.comparison-outputs h4{margin:0 0 6px;overflow-wrap:anywhere}.comparison-outputs small{color:light-dark(#66758a,var(--night-muted))}.comparison-panel pre{white-space:pre-wrap;overflow-wrap:anywhere;max-height:360px;overflow:auto;margin:10px 0;padding:10px;background:light-dark(#f7f9fb,var(--night-subtle));font:inherit;font-size:12px}
@media(max-width:800px){.comparison-fields,.comparison-outputs{grid-template-columns:1fr}}
</style>
