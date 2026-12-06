<script setup lang="ts">
import {ref,watch,onUnmounted,computed} from 'vue'
import type {McpRuntimeState,McpRuntimeEvent,McpRuntimeAccess} from '../mcp-runtime'
const props=defineProps<{busy:boolean,access:McpRuntimeAccess,scope?:'mcp'|'tasks'|'evaluation'}>()
const taskScope=computed(()=>props.scope==='tasks')
const evaluationScope=computed(()=>props.scope==='evaluation')
const heading=computed(()=>evaluationScope.value?'评测调度控制':taskScope.value?'任务调度控制':'远程执行安全策略')
const operation=computed(()=>evaluationScope.value?'评测调度':taskScope.value?'任务调度':'远程执行')
const emit=defineEmits<{changed:[]}>()
const state=ref<McpRuntimeState|null>(null),events=ref<McpRuntimeEvent[]>([]),working=ref(false),issue=ref(''),note=ref('')
let generation=0,attempted=false
onUnmounted(()=>generation++)
const valid=(s:McpRuntimeState)=>s&&typeof s.paused==='boolean'&&Number.isSafeInteger(s.revision)&&s.revision>=1
async function load(){
 if(working.value||props.busy)return
 const id=++generation;attempted=true;working.value=true;issue.value=''
 try{const [s,h]=await Promise.all([props.access.read(),props.access.history()])
 if(!valid(s)||!Array.isArray(h)||h.length>50||h.some(e=>!valid(e)||typeof e.note!=='string'||typeof e.createdAt!=='string'))throw Error('执行策略响应不合法')
 if(id===generation){state.value=s;events.value=h}}
 catch(e){if(id===generation){state.value=null;events.value=[];issue.value=e instanceof Error?e.message:'执行策略读取失败'}}
 finally{if(id===generation)working.value=false}
}
watch(()=>props.busy,b=>{if(!b&&!attempted)void load()},{immediate:true})
async function change(){
 if(!state.value||working.value||props.busy||!note.value.trim())return
 const paused=!state.value.paused,expectedRevision=state.value.revision
 if(!window.confirm(evaluationScope.value?(paused?'暂停领取新的评测题目？已领取题目仍可完成。':'恢复评测调度？已入队实验可能产生模型费用。'):taskScope.value?(paused?'暂停领取新的任务节点？已领取节点仍可完成。':'恢复任务调度？已批准任务可能产生模型费用。'):(paused?'暂停新的远程工具执行？已发出的请求不会撤回。':'恢复远程工具执行？现有白名单和配置继续生效。')))return
 const id=++generation;working.value=true;issue.value=''
 try{const result=await props.access.change({paused,expectedRevision,confirmed:true,note:note.value.trim()})
 if(!valid(result)||result.paused!==paused)throw Error('执行策略结果异常，请刷新核对')
 if(id!==generation)return
 state.value=result;note.value='';emit('changed')
 try{const h=await props.access.history();if(id===generation&&Array.isArray(h))events.value=h}catch{if(id===generation)issue.value='策略已更新，历史记录读取失败，请刷新。'}
 }catch(e){if(id===generation){state.value=null;issue.value=e instanceof Error?e.message:'变更结果未知，请刷新核对';emit('changed')}}
 finally{if(id===generation)working.value=false}
}
</script>
<template>
<section class="panel runtime-policy"  :aria-label="heading">
 <div class="section-head"><div><h2>{{heading}}</h2><p>{{evaluationScope?'持久化评测门禁 · 保留实验记录与预算':taskScope?'持久化队列控制 · 保留已完成节点和预算':'持久化管理员控制 · 不改变 MCP 工具白名单'}}</p></div><button class="secondary" type="button" :disabled="busy||working" @click="load">刷新策略</button></div>
 <div class="policy-state" :class="state?.paused?'paused':''"><div class="policy-indicator" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"><path d="M12 3 4 6v6c0 5 5 8 8 9 3-1 8-4 8-9V6Z"/><path v-if="state?.paused" d="M9 9v6m6-6v6"/><path v-else d="m8 12 3 3 5-6"/></svg></div><div><small>{{evaluationScope?'新题目调度门禁':taskScope?'新节点调度门禁':'远程执行门禁'}}</small><strong role="status">{{state?(state.paused?'已暂停':'未暂停'):'状态未知'}}</strong><small>{{state?'策略版本 '+state.revision:'请刷新核实服务端状态'}}</small></div></div>
 <p v-if="issue" class="info" role="alert">{{issue}}</p>
 <div class="policy-form"><label>变更原因<input v-model="note" maxlength="200" :disabled="busy||working||!state" placeholder="例如：维护窗口、异常调用排查"></label><button type="button" :class="state?.paused?'primary':'secondary'" :disabled="busy||working||!state||!note.trim()" @click="change">{{working?'处理中…':(state?.paused?'恢复':'暂停')+operation}}</button></div>
 <p class="policy-note">{{evaluationScope?'暂停只阻止服务端批次领取新题目，已领取题目可能继续调用模型并完成；过期租约仍会回收。直接推理、同步评测、任务和 MCP 不受此开关影响。恢复后已入队批次可继续产生费用。':taskScope?'暂停只阻止领取新节点，已领取节点仍可完成，异常租约仍会回收。审批、创建、直接推理及评测不受影响；恢复后已批准任务可继续消耗预算。':'暂停仅阻止通过门禁的新远程工具调用，不能撤回已通过检查或已发出的请求；工具发现、本地工具及其他模型服务不受此开关影响。'}}</p>
 <details v-if="events.length"><summary>最近变更（{{events.length}}）</summary><div v-for="event in events" :key="event.revision" class="policy-event"><b>v{{event.revision}} · {{event.paused?'暂停':'恢复'}}</b><span>{{event.note}}</span><small>{{event.createdAt}}</small></div></details>
</section>
</template>
<style scoped>
.runtime-policy .section-head{flex-wrap:wrap}.policy-state{display:flex;gap:14px;align-items:center;border:1px solid var(--border);background:light-dark(#f7f9fc,var(--night-subtle));border-radius:10px;padding:16px}.policy-state.paused{border-color:light-dark(#e3d7b9,var(--night-amber-border));background:light-dark(#fffaf1,var(--night-amber-bg))}.policy-indicator{width:44px;height:44px;display:grid;place-items:center;border-radius:10px;color:light-dark(#365c90,var(--night-muted));background:light-dark(#e8eef8,var(--night-tint));flex-shrink:0}.paused .policy-indicator{color:light-dark(#86601f,var(--night-amber));background:light-dark(#f4e8cf,var(--night-amber-bg))}.policy-indicator svg{width:25px;height:25px}.policy-state small,.policy-state strong{display:block}.policy-state small,.policy-note{font-size:12px;color:var(--muted)}.policy-state strong{font-size:20px;line-height:1.5}.policy-form{display:flex;gap:10px;align-items:flex-end;margin:14px 0}.policy-form label{flex:1;min-width:0;margin:0}.policy-form button{flex-shrink:0}.policy-note{line-height:1.6}.policy-event{display:grid;gap:4px;border-bottom:1px solid var(--border);padding:10px 0;overflow-wrap:anywhere;font-size:13px}.policy-event small{font-size:11px;color:var(--muted)}details summary{cursor:pointer;font-size:13px;color:light-dark(#365c90,var(--night-muted))}@media(max-width:550px){.policy-form{flex-direction:column;align-items:stretch}.policy-form button{width:100%}}
</style>
