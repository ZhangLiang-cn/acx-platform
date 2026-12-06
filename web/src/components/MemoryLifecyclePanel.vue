<script setup lang="ts">
import {ref,onUnmounted} from 'vue'
import type {MemoryLifecycle,MemoryLifecycleUpdate} from '../memory-lifecycle'
const props=defineProps<{id:string,busy:boolean,read:(id:string)=>Promise<MemoryLifecycle>,update:(id:string,input:MemoryLifecycleUpdate)=>Promise<MemoryLifecycle>}>()
const emit=defineEmits<{changed:[]}>()
const state=ref<MemoryLifecycle|null>(null),reading=ref(false),error=ref(''),enabled=ref(true),ttl=ref('KEEP')
let generation=0
onUnmounted(()=>{generation++})
async function perform(work:()=>Promise<MemoryLifecycle>){
 if(reading.value||props.busy)return
 const ticket=++generation;reading.value=true;error.value=''
 try{const result=await work();if(ticket!==generation)return;state.value=result;enabled.value=result.enabled;ttl.value='KEEP'}
 catch(e){if(ticket===generation)error.value=e instanceof Error?e.message:'生命周期操作失败'}
 finally{if(ticket===generation)reading.value=false}
}
function load(){return perform(()=>props.read(props.id))}
function save(){
 const current=state.value
 if(!current||!window.confirm('修改记忆检索状态？停用或到期后不再进入新检索，但不会删除原文与历史。'))return
 return perform(async()=>{const ticket=generation;const result=await props.update(props.id,{enabled:enabled.value,ttlDays:ttl.value==='KEEP'?null:Number(ttl.value),expectedRevision:current.revision});if(ticket===generation)emit('changed');return result})
}
const labels:Record<string,string>={ACTIVE:'可检索',DISABLED:'已停用',EXPIRED:'已到期'}
</script>
<template>
 <section class="lifecycle-panel" aria-label="长期记忆时效管理">
  <div class="section-head"><div><h3>记忆时效管理</h3><p>停用和到期仅阻止后续检索，不等于删除或撤回既有推理记录。</p></div><button type="button" class="secondary" :disabled="busy||reading" @click="load">{{reading?'处理中…':'读取状态'}}</button></div>
  <p v-if="error" role="alert" class="error">{{error}}</p>
  <template v-if="state">
   <p><strong>{{labels[state.status]||state.status}}</strong> · 到期时间 {{state.expiresAt||'不限'}} · 状态版本 {{state.revision}}（读取时）</p>
   <label class="toggle"><input v-model="enabled" type="checkbox" :disabled="busy||reading">允许参与认知检索</label>
   <label>有效期<select v-model="ttl" :disabled="busy||reading"><option value="KEEP">保留现有期限</option><option value="7">从现在起 7 天</option><option value="30">从现在起 30 天</option><option value="90">从现在起 90 天</option><option value="365">从现在起 365 天</option><option value="0">永久有效</option></select></label>
   <button type="button" class="primary" :disabled="busy||reading" @click="save">保存时效设置</button>
  </template>
 </section>
</template>
<style scoped>
.lifecycle-panel{padding:16px;margin-top:16px;border:1px solid light-dark(#dce5f0,var(--night-border));background:light-dark(#f7f9fc,var(--night-subtle));border-radius:10px}
.lifecycle-panel .section-head{flex-wrap:wrap}
.toggle{display:flex;align-items:center;gap:8px}.toggle input{width:auto;margin:0}
</style>
