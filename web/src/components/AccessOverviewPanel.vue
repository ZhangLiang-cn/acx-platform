<script setup lang="ts">
import {ref,watch,onUnmounted} from 'vue'
import type {AccessOverview} from '../access-overview'
const props=defineProps<{busy:boolean,load:()=>Promise<AccessOverview>}>()
const data=ref<AccessOverview|null>(null),working=ref(false),issue=ref('')
let generation=0,attempted=false
onUnmounted(()=>generation++)
async function refresh(){
 if(props.busy||working.value)return
 attempted=true;const id=++generation;working.value=true;issue.value=''
 try{
  const result=await props.load()
  if(!result||typeof result.monitoringConfigured!=='boolean'||result.authorizationModel!=='ADMIN_AND_READ_ONLY_MONITOR'||!Array.isArray(result.monitoringPaths)||!result.monitoringPaths.length||result.monitoringPaths.length>30||result.monitoringPaths.some(p=>typeof p!=='string'||!p.startsWith('/api/v1/')))throw Error('访问控制响应异常')
  if(id===generation)data.value=result
 }catch(e){if(id===generation){data.value=null;issue.value=e instanceof Error?e.message:'读取失败'}}
 finally{if(id===generation)working.value=false}
}
watch(()=>props.busy,b=>{if(!b&&!attempted)void refresh()},{immediate:true})
</script>
<template>
<section class="panel access-panel" aria-label="运维访问控制">
 <div class="section-head"><div><h2>运维访问控制</h2><p>管理与只读监控分离 · 默认拒绝非授权接口</p></div><button type="button" class="secondary" :disabled="busy||working" @click="refresh">{{working?'读取中…':'刷新权限'}}</button></div>
 <p v-if="issue" class="info" role="status">{{issue}}</p>
 <div class="access-grid">
  <article><span class="role-icon"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M12 3 4 6v6c0 5 5 8 8 9 3-1 8-4 8-9V6Z"/><path d="m8 12 3 3 5-6"/></svg></span><div><strong>管理员凭据</strong><small>系统配置、操作和数据访问</small></div></article>
  <article><span class="role-icon"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M3 12h4l3-6 4 12 3-6h4"/></svg></span><div><strong>监控凭据</strong><small role="status">{{data?(data.monitoringConfigured?'已配置 · 只读指标':'未配置 · 已禁用'):'配置状态未知'}}</small></div></article>
 </div>
 <details v-if="data"><summary>允许读取的监控接口（{{data.monitoringPaths.length}}）</summary><div v-for="path in data.monitoringPaths" :key="path" class="endpoint"><span>GET</span><code>{{path}}</code></div></details>
 <p class="access-note">在服务器 .env 设置独立的 ACX_MONITOR_KEY（至少32字符）并重建 ACX 容器。密钥不会通过此页面回显；监控凭据不能登录管理员工作台、访问原文或发起模型调用。当前仍非多租户认证系统。</p>
</section>
</template>
<style scoped>
.access-panel .section-head{flex-wrap:wrap}.access-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px;margin:12px 0}.access-grid article{display:flex;align-items:center;gap:12px;min-width:0;padding:14px;border:1px solid var(--border);border-radius:10px;background:light-dark(#f8fafc,var(--night-surface))}.role-icon{width:40px;height:40px;border-radius:10px;display:grid;place-items:center;background:light-dark(#e8eef8,var(--night-tint));color:light-dark(#365c90,var(--night-muted));flex-shrink:0}.role-icon svg{width:23px;height:23px}.access-grid strong,.access-grid small{display:block;overflow-wrap:anywhere}.access-grid small,.access-note{font-size:12px;color:var(--muted);line-height:1.6}.access-panel summary{cursor:pointer;font-size:13px;color:light-dark(#365c90,var(--night-muted))}.endpoint{display:flex;gap:10px;padding:8px 0;border-bottom:1px solid var(--border);font-size:12px}.endpoint span{color:light-dark(#397d66,var(--night-green));font-weight:600}.endpoint code{overflow-wrap:anywhere;min-width:0}.access-note{margin:12px 0 0}@media(max-width:600px){.access-grid{grid-template-columns:1fr}}
</style>
