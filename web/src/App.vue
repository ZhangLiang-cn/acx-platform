<script setup lang="ts">
import {ref,computed} from 'vue'
type Model={id:string,name:string,type:string,state:string}
type Result={mode:string,output:string,passed:boolean,calls:number,tokens:number|null,latencyMs:number,errorCode?:string}
type Run={id:string,modelId:string,modelName:string,results:Result[]}
const key=ref(''),connected=ref(false),models=ref<Model[]>([]),selected=ref('')
const tab=ref('lab'),busy=ref(false),error=ref(''),notice=ref('')
const question=ref('17 × 23 等于多少？只输出数字。'),expected=ref('391'),prompt=ref(''),answer=ref('')
const run=ref<Run|null>(null),history=ref<Record<string,any>[]>([])
const probes=ref<Record<string,string>>({})
const modes:Record<string,string>={DIRECT:'原始模型',SKILL:'固定指令增强',ACX:'验证反馈增强'}
const count=computed(()=>run.value?.results.filter(r=>r.passed).length ?? 0)
async function api<T>(path:string,body?:object):Promise<T>{
 const response=await fetch(path,{method:body?'POST':'GET',headers:{'Content-Type':'application/json','X-ACX-Key':key.value},body:body?JSON.stringify(body):undefined})
 const data=await response.json()
 if(!response.ok) throw new Error(data.message||data.error?.message||'请求失败 '+response.status)
 return data as T
}
async function action(f:()=>Promise<void>){if(busy.value)return;busy.value=true;error.value='';notice.value='';try{await f()}catch(e){error.value=e instanceof Error?e.message:String(e)}finally{busy.value=false}}
function connect(){return action(async()=>{models.value=await api<Model[]>('/api/v1/models');connected.value=true;selected.value=models.value[0]?.id||'';notice.value=models.value.length?'配置读取成功，请实测模型。':'没有配置模型，请检查服务端环境变量。'})}
function probe(id:string){return action(async()=>{const data=await api<{state:string,latencyMs:number,content:string}>('/api/v1/models/'+id+'/probe',{});probes.value[id]='真实响应 · '+data.latencyMs+' ms';notice.value=data.content})}
function evaluate(){return action(async()=>{run.value=null;run.value=await api<Run>('/api/v1/evaluations/run',{modelId:selected.value,question:question.value,expected:expected.value})})}
function chat(){return action(async()=>{answer.value='';const d=await api<{content:string}>('/api/v1/chat',{modelId:selected.value,message:prompt.value});answer.value=d.content})}
function loadHistory(){return action(async()=>{history.value=await api<Record<string,any>[]>('/api/v1/evaluations/history');tab.value='history'})}
function logout(){key.value='';connected.value=false;models.value=[];run.value=null;history.value=[];answer.value='';probes.value={};notice.value='';error.value=''}
</script>
<template>
 <div class="shell">
 <aside><div class="brand"><span class="mark">A</span><div>ACX<small>认知增强实验平台</small></div></div>
 <p class="nav-label">工作空间</p>
 <button v-for="item in [{id:'lab',label:'评测实验室'},{id:'models',label:'模型中心'},{id:'chat',label:'直接对话'}]" :key="item.id" :class="{active:tab===item.id}" @click="tab=item.id">{{item.label}}</button>
 <button :class="{active:tab==='history'}" @click="loadHistory" :disabled="!connected||busy">实验历史</button>
 <footer>v0.1 · 开发预览<br>本地部署 / 单用户</footer></aside>
 <main><header><div><div class="eyebrow">ACX / MODEL LAB</div><h1>{{({lab:'评测实验室',models:'模型中心',chat:'直接对话',history:'实验历史'} as Record<string,string>)[tab]}}</h1></div><button v-if="connected" class="secondary" @click="logout" :disabled="busy">退出会话</button></header>
 <section v-if="!connected" class="panel"><h2>连接 ACX</h2><p>输入服务端配置的管理密钥。密钥仅保留在当前页面内存中。</p><input type="password" v-model="key" placeholder="ACX_ADMIN_KEY" autocomplete="off"><button class="primary" :disabled="busy||key.length<32" @click="connect">连接平台</button></section>
 <div v-if="error" role="alert" class="error">{{error}}</div><div v-if="notice" class="notice">{{notice}}</div>
 <template v-if="connected">
 <section v-if="tab==='models'" class="panel"><h2>已配置模型</h2><p>配置存在并不代表模型可用。测试会消耗模型资源。</p><div v-if="!models.length" class="empty">尚无模型，请配置环境变量后重启服务。</div>
 <article class="model" v-for="m in models" :key="m.id"><div><strong>{{m.name}}</strong><p>{{m.type==='LOCAL'?'本地':'云端'}} · {{probes[m.id]||'已配置 / 未实测'}}</p></div><button class="secondary" :disabled="busy" @click="probe(m.id)">实测连接</button></article></section>
 <template v-if="tab==='lab'">
 <section class="panel"><div class="section-head"><div><h2>创建对照实验</h2><p>同一模型、同一题目，比较直接回答、固定指令和外部验证反馈。仅适用于精确答案任务。</p></div></div>
 <label>基础模型<select v-model="selected"><option disabled value="">请选择模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}} ({{m.id}})</option></select></label>
 <label>测试题<textarea v-model="question" rows="3"></textarea></label><label>标准答案<input v-model="expected"></label>
 <p class="fine">标准答案不会传给模型；ACX 只接收校验未通过的反馈，最多修复一次。各组实际调用预算可能不同，不代表同成本能力增益。</p>
 <button class="primary" :disabled="busy||!selected||!question.trim()||!expected.trim()" @click="evaluate">{{busy?'执行真实评测中…':'运行三组对照实验'}}</button></section>
 <section v-if="run" class="panel"><h2>实验结果 · {{count}} / 3 通过</h2><p>模型：{{run.modelName}} · 实验 ID：{{run.id}}</p><div class="results"><article v-for="r in run.results" :key="r.mode"><h3>{{modes[r.mode]}}</h3><div :class="r.passed?'pass':'fail'">{{r.errorCode?'调用异常':r.passed?'校验通过':'校验未通过'}}</div><pre>{{r.errorCode||r.output||'（空输出）'}}</pre><dl><dt>调用次数</dt><dd>{{r.calls}}</dd><dt>Token</dt><dd>{{r.tokens??'未知'}}</dd><dt>耗时</dt><dd>{{(r.latencyMs/1000).toFixed(2)}} s</dd></dl></article></div></section>
 </template>
 <section v-if="tab==='chat'" class="panel"><h2>基础模型直接调用</h2><label>模型<select v-model="selected"><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label><label>消息<textarea v-model="prompt" rows="5"></textarea></label><button class="primary" :disabled="busy||!selected||!prompt.trim()" @click="chat">发送</button><pre v-if="answer">{{answer}}</pre></section>
 <section v-if="tab==='history'" class="panel"><h2>最近实验</h2><p v-if="!history.length">暂无记录。</p><div class="table-wrap"><table v-if="history.length"><thead><tr><th>时间</th><th>模型</th><th>模式</th><th>结果</th><th>调用</th><th>Token</th></tr></thead><tbody><tr v-for="(r,i) in history" :key="i"><td>{{r.created_at}}</td><td>{{r.model_name}}</td><td>{{modes[r.mode]}}</td><td>{{r.error_code?'异常':r.passed?'通过':'未通过'}}</td><td>{{r.calls}}</td><td>{{r.tokens??'未知'}}</td></tr></tbody></table></div></section>
 </template>
 </main></div>
</template>
