<script setup lang="ts">
import {ref,watch,onUnmounted} from 'vue'
import type {ModelDetails} from '../ollama-model-details'
import {validModelDetails} from '../ollama-model-details.mjs'
const props=defineProps<{name:string,busy:boolean,load:(name:string)=>Promise<ModelDetails>,registration:{id:string,name:string}|null|undefined,canRegister:boolean,probeResult?:{ok:boolean,text:string}}>()
const emit=defineEmits<{(e:'close'):void,(e:'register'):void,(e:'probe',id:string):void}>()
const snapshot=ref<ModelDetails|null>(null),working=ref(false),issue=ref('')
let generation=0
const labels:Record<string,string>={completion:'文本生成',tools:'工具调用',vision:'视觉理解',embedding:'向量嵌入',thinking:'思考模式',insert:'文本填充'}
async function refresh(){
 const name=props.name,id=++generation;working.value=true
 try{const data=await props.load(name);if(id!==generation)return;if(!validModelDetails(data,name))throw Error('模型详情响应异常');snapshot.value=data;issue.value=''}
 catch(e){if(id===generation)issue.value=e instanceof Error?e.message:'读取失败'}
 finally{if(id===generation)working.value=false}
}
watch(()=>props.name,()=>{snapshot.value=null;issue.value='';void refresh()},{immediate:true})
onUnmounted(()=>generation++)
</script>
<template>
<section class="panel detail-panel" aria-label="本地模型详情" :aria-busy="working">
 <div class="section-head"><div><h2>本地模型详情</h2><p class="model-title">{{name}}</p></div><div class="detail-actions"><button type="button" class="secondary" :disabled="busy||working" @click="refresh">{{working?'读取中…':'刷新详情'}}</button><button type="button" class="secondary" @click="emit('close')">关闭</button></div></div>
 <p v-if="issue" class="info" role="status">{{issue}}{{snapshot?' · 下方为上次成功快照。':''}}</p>
 <p v-if="working&&!snapshot" class="empty">正在读取模型档案…</p>
 <template v-if="snapshot">
  <div class="detail-grid" :class="{stale:!!issue}"><div v-for="item in [{label:'模型架构',value:snapshot.architecture},{label:'模型系列',value:snapshot.family},{label:'文件格式',value:snapshot.format},{label:'参数规模',value:snapshot.parameterSize},{label:'量化方式',value:snapshot.quantizationLevel},{label:'声明上下文上限',value:snapshot.contextLength==null?null:snapshot.contextLength.toLocaleString()+' Token'}]" :key="item.label"><small>{{item.label}}</small><strong>{{item.value||'未知'}}</strong></div></div>
  <div class="registration-bar"><div><strong>{{registration?'已配置到 ACX':'尚未接入 ACX'}}</strong><small>{{registration?'配置状态不代表实际推理成功。':'接入后可使用模型网关；需要服务端启用模型配置并授权本地端点。'}}</small></div><button v-if="registration" type="button" class="secondary" :disabled="busy||working||!!issue" @click="emit('probe',registration.id)">实测连接</button><button v-else type="button" class="primary" :disabled="busy||working||!!issue||!canRegister" @click="emit('register')">接入 ACX</button></div>
  <p v-if="probeResult" class="probe-evidence" :class="{failed:!probeResult.ok}" role="status">{{probeResult.ok?'最近实测成功':'最近实测失败'}} · {{probeResult.text}}</p>
  <h3>运行时声明能力</h3><div class="detail-tags"><span v-for="cap in snapshot.capabilities||[]" :key="cap">{{labels[cap]||cap}}</span><small v-if="snapshot.capabilities===null">当前运行时未提供能力清单。</small><small v-else-if="!snapshot.capabilities.length">未声明任何能力。</small></div>
  <p class="detail-note">读取于 {{new Date(snapshot.asOf).toLocaleString('zh-CN',{hour12:false})}}。声明上下文不等于实际分配容量；能力标签未经过 ACX 推理验证。</p>
 </template>
</section>
</template>
<style scoped>
.probe-evidence{font-size:13px;padding:10px 12px;background:light-dark(#f4f8f5,var(--night-teal-bg));border-left:3px solid #57936b;border-radius:4px;overflow-wrap:anywhere}.probe-evidence.failed{background:light-dark(#fff5f3,var(--night-red-bg));border-left-color:#bb6255}.registration-bar{display:flex;justify-content:space-between;align-items:center;gap:12px;flex-wrap:wrap;border:1px solid var(--border);border-radius:8px;padding:12px;margin:12px 0}.registration-bar small{display:block;color:var(--muted);font-size:12px;margin-top:4px}.detail-panel .section-head,.detail-actions,.detail-tags{display:flex;flex-wrap:wrap;gap:10px;align-items:center}.model-title{overflow-wrap:anywhere}.detail-grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px;margin:12px 0}.detail-grid>div{border:1px solid var(--border);border-radius:8px;background:light-dark(#f7f9fc,var(--night-subtle));padding:12px;min-width:0}.detail-grid small,.detail-grid strong{display:block;overflow-wrap:anywhere}.detail-grid small,.detail-note,.detail-tags small{font-size:12px;color:var(--muted)}.detail-grid strong{margin-top:5px;font-size:16px}.detail-grid.stale{opacity:.7}.detail-tags span{border:1px solid var(--border);border-radius:6px;padding:5px 8px;font-size:12px}.detail-note{line-height:1.6;margin-top:12px}@media(max-width:650px){.detail-grid{grid-template-columns:repeat(2,minmax(0,1fr))}}
</style>
