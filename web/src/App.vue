<script setup lang="ts">
import {ref,computed,onUnmounted,watch} from 'vue'
type TaskRow={id:string,title:string,model_id:string,model_name:string,state:string,calls:number,max_calls:number,tokens:number|null,created_at:string,updated_at:string,goal?:string,expected?:string}
type TaskStep={step_no:number,instruction:string,dependencies:string,state:string,attempt:number,output?:string,error?:string,tokens?:number,latency_ms?:number}
type TaskDetail={task:TaskRow,steps:TaskStep[],events:{event_id:number,event_type:string,detail:string,created_at:string}[]}
type Model={id:string,name:string,type:string,state:string}
type Profile={modelId:string,modelName:string,type:string,state:string,latencyMs?:number,testedAt?:string,error?:string}
type Skill={id:string,name:string,description:string,instructions:string,enabled:boolean}
type Result={mode:string,output:string,passed:boolean,calls:number,tokens:number|null,latencyMs:number,errorCode?:string}
type Run={id:string,modelId:string,modelName:string,results:Result[]}
type Config={enabled:boolean,endpoints:{url:string,type:string}[]}
type Source={label:string,id:string,kind:string,title:string,source:string,chunk:number}
type ContextItem={id:string,kind:string,title:string,source:string,chars:number,createdAt:string}
type ContextDetail={id:string,kind:string,title:string,source:string,content:string}
type Hit={id:string,kind:string,title:string,source:string,chunk:number,text:string,score:number}
type Chat={content:string,tokens:number|null,latencyMs:number,calls?:number,skills?:string[],stages?:string[],references?:Source[],contextChars?:number,selectedModel?:string}
const nav=[{id:'overview',label:'工作台',icon:'grid'},{id:'lab',label:'评测实验室',icon:'flask'},{id:'chat',label:'认知工作区',icon:'chat'},{id:'tasks',label:'任务中心',icon:'workflow'},{id:'models',label:'模型中心',icon:'layers'},{id:'skills',label:'技能中心',icon:'skill'},{id:'context',label:'知识与记忆',icon:'book'},{id:'history',label:'实验历史',icon:'history'}]
const icons:Record<string,string>={grid:'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',flask:'M9 3h6 M10 3v7l-6 9a1 1 0 0 0 1 2h14a1 1 0 0 0 1-2l-6-9V3 M7 15h10',chat:'M21 11a8 8 0 0 1-8 8H5l-3 3v-7a8 8 0 0 1-1-4 10 10 0 0 1 20 0z',workflow:'M4 3h6v6H4z M14 15h6v6h-6z M7 9v9h7 M17 15V6h-7',layers:'M12 3 3 8l9 5 9-5z M3 12l9 5 9-5 M3 16l9 5 9-5',skill:'M3 7h6V4h5v3h7v6h-3v4h3v4H3v-6h3v-4H3z',book:'M4 3h14a2 2 0 0 1 2 2v16H6a2 2 0 0 1-2-2z M8 3v18 M11 8h6 M11 12h6',history:'M3 12a9 9 0 1 0 3-7 M3 3v6h6 M12 7v6l4 2'}
const key=ref(''),connected=ref(false),models=ref<Model[]>([]),skills=ref<Skill[]>([]),selected=ref('')
const tab=ref('overview'),busy=ref(false),error=ref(''),notice=ref(''),busyText=ref('')
const question=ref('17 × 23 等于多少？只输出数字。'),expected=ref('391'),prompt=ref(''),answer=ref<Chat|null>(null)
const outputBudget=ref(512)
const run=ref<Run|null>(null),history=ref<Record<string,any>[]>([])
const probes=ref<Record<string,{ok:boolean,text:string}>>({}),profiles=ref<Profile[]>([]),autoRoute=ref(false)
function profile(id:string){return profiles.value.find(p=>p.modelId===id)}
function healthLabel(id:string){const p=profile(id);return p?.state==='RESPONDED'?'最近实测响应 · '+p.latencyMs+' ms':p?.state==='FAILED'?'最近实测失败':p?.state==='STALE'?'实测已过期 / 需复测':'尚未实测'}
async function loadProfiles(){profiles.value=await api<Profile[]>('/api/v1/model-profiles')}
const mode=ref('enhanced'),picked=ref<string[]>([]),config=ref<Config>({enabled:false,endpoints:[]})
const modelForm=ref({name:'',url:'',apiKey:''}),skillForm=ref({id:'',name:'',description:'',instructions:''})
const addingModel=ref(false),addingSkill=ref(false)
const taskRows=ref<TaskRow[]>([]),taskDetail=ref<TaskDetail|null>(null),taskForm=ref({title:'',goal:'',expected:'',modelId:''}),addingTask=ref(false)
const taskLabels:Record<string,string>={DRAFT:'待审批',READY:'等待执行',RUNNING:'执行中',FAILED:'失败',COMPLETED:'已完成',CANCELLED:'已取消',PENDING:'待执行',DONE:'已完成'}
const taskState=(s:string)=>taskLabels[s]||s
const taskCount=computed(()=>taskDetail.value?.steps.filter(s=>s.state==='DONE').length||0)
const formatDate=(s:string)=>{const d=new Date(s);return Number.isNaN(d.getTime())?s:d.toLocaleString('zh-CN',{hour12:false})}
let poll:number|undefined
let polling=false
async function loadTasks(){taskRows.value=await api<TaskRow[]>('/api/v1/tasks');if(taskDetail.value){taskDetail.value=await api<TaskDetail>('/api/v1/tasks/'+taskDetail.value.task.id)}}
function openTask(id:string){return action('读取任务详情',async()=>{taskDetail.value=await api<TaskDetail>('/api/v1/tasks/'+id)})}
function newTask(){addingTask.value=true;taskForm.value.modelId=selected.value}
function createTask(){return action('生成任务 DAG（一次真实模型调用）',async()=>{taskDetail.value=await api<TaskDetail>('/api/v1/tasks',taskForm.value);addingTask.value=false;taskForm.value={title:'',goal:'',expected:'',modelId:selected.value};await loadTasks();notice.value='计划已保存，审核后才会开始执行。'})}
function taskAction(command:string){const id=taskDetail.value?.task.id;if(!id)return;if(command==='cancel'&&!window.confirm('取消任务？已经发出的模型请求可能仍会计费。'))return;if(command==='retry'&&!window.confirm('从失败节点重试将消耗额外一次模型调用。'))return;return action('更新任务状态',async()=>{taskDetail.value=await api<TaskDetail>('/api/v1/tasks/'+id+'/'+command,{});await loadTasks()})}
function stopPoll(){if(poll!==undefined){window.clearInterval(poll);poll=undefined}}
watch([tab,connected],([t,ok])=>{stopPoll();if(t==='tasks'&&ok)poll=window.setInterval(async()=>{if(busy.value||polling||!connected.value||tab.value!=='tasks')return;polling=true;const id=taskDetail.value?.task.id;const sessionKey=key.value;try{const rows=await api<TaskRow[]>('/api/v1/tasks');const detail=id?await api<TaskDetail>('/api/v1/tasks/'+id):null;if(connected.value&&key.value===sessionKey&&tab.value==='tasks'&&!busy.value){taskRows.value=rows;if(id===taskDetail.value?.task.id&&detail)taskDetail.value=detail}}catch{/* Manual refresh exposes request errors. */}finally{polling=false}},3000)})
onUnmounted(stopPoll)
const contextKind=ref('KNOWLEDGE'),contextItems=ref<ContextItem[]>([]),contextDetail=ref<ContextDetail|null>(null),contextHits=ref<Hit[]|null>(null),contextQuery=ref(''),addingContext=ref(false)
const contextForm=ref({title:'',source:'',content:''}),useKnowledge=ref(false),useMemory=ref(false)
const modes:Record<string,string>={DIRECT:'原始模型',SKILL:'固定指令',ACX:'验证反馈',RETRY_CONTROL:'盲重试对照'}
const count=computed(()=>run.value?.results.filter(r=>r.passed).length??0)
const activeSkills=computed(()=>skills.value.filter(s=>s.enabled))
const recentRuns=computed(()=>new Set(history.value.map(r=>r.id)).size)
const verified=computed(()=>profiles.value.filter(p=>p.state==='RESPONDED').length)
const modelFilter=ref(''),modelKind=ref('ALL')
const filteredModels=computed(()=>models.value.filter(m=>(modelKind.value==='ALL'||m.type===modelKind.value)&&m.name.toLowerCase().includes(modelFilter.value.trim().toLowerCase())))
const historyFilter=ref(''),historyOutcome=ref('ALL')
const filteredHistory=computed(()=>history.value.filter(r=>(historyOutcome.value==='ALL'||(historyOutcome.value==='ERROR'?!!r.error_code:!r.error_code&&(historyOutcome.value==='PASS'?!!r.passed:!r.passed)))&&String(r.model_name??'').toLowerCase().includes(historyFilter.value.trim().toLowerCase())))
const analysisRows=computed(()=>Object.entries(modes).map(([id,label])=>{
 const rows=history.value.filter(r=>r.mode===id&&(!historyFilter.value.trim()||String(r.model_name??'').toLowerCase().includes(historyFilter.value.trim().toLowerCase())))
 const valid=rows.filter(r=>!r.error_code), passed=valid.filter(r=>r.passed).length
 const known=rows.filter(r=>typeof r.tokens==='number')
 return {id,label,n:rows.length,valid:valid.length,passed,errors:rows.length-valid.length,rate:valid.length?Math.round(100*passed/valid.length):null,calls:rows.reduce((a,r)=>a+Number(r.calls||0),0),tokens:known.reduce((a,r)=>a+r.tokens,0),known:known.length,perSuccess:rows.length&&known.length===rows.length&&passed?Math.round(known.reduce((a,r)=>a+r.tokens,0)/passed):null}
}))
function exportHistory(){const data=JSON.stringify(filteredHistory.value,null,2);const url=URL.createObjectURL(new Blob([data],{type:'application/json'}));const a=document.createElement('a');a.href=url;a.download='acx-experiments.json';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000)}
const title=computed(()=>nav.find(n=>n.id===tab.value)?.label||'工作台')
async function api<T>(path:string,body?:object):Promise<T>{
 const response=await fetch(path,{method:body?'POST':'GET',headers:{'Content-Type':'application/json','X-ACX-Key':key.value},body:body?JSON.stringify(body):undefined})
 let data:any;try{data=await response.json()}catch{throw new Error('服务响应异常 '+response.status)}
 if(!response.ok)throw new Error(data.message||data.error?.message||data.detail||'请求失败 '+response.status)
 return data as T
}
async function action(label:string,f:()=>Promise<void>){if(busy.value)return;busy.value=true;busyText.value=label;error.value='';notice.value='';try{await f()}catch(e){error.value=e instanceof Error?e.message:String(e)}finally{busy.value=false;busyText.value=''}}
async function refresh(){models.value=await api<Model[]>('/api/v1/models');await loadProfiles();if(!models.value.some(m=>m.id===selected.value))selected.value=models.value[0]?.id||'';skills.value=await api<Skill[]>('/api/v1/skills');config.value=await api<Config>('/api/v1/model-config');modelForm.value.url=config.value.endpoints[0]?.url||'';history.value=await api<Record<string,any>[]>('/api/v1/evaluations/history')}
function connect(){return action('连接平台',async()=>{await refresh();connected.value=true;tab.value='overview'})}
function navigate(id:string){tab.value=id;if(connected.value&&id==='tasks')void action('加载任务中心',loadTasks);if(connected.value&&id==='context')void action('加载知识与记忆',loadContext);if(connected.value&&id==='history')void action('读取实验历史',async()=>{history.value=await api<Record<string,any>[]>('/api/v1/evaluations/history')})}
function probe(id:string){return action('实测模型',async()=>{try{const d=await api<{latencyMs:number,content:string}>('/api/v1/models/'+id+'/probe',{});probes.value[id]={ok:true,text:'响应成功 · '+d.latencyMs+' ms'};notice.value='模型实际返回：'+d.content;await loadProfiles()}catch(e){probes.value[id]={ok:false,text:'调用失败'};await loadProfiles();throw e}})}
function evaluate(){return action('运行对照实验（最多六次模型调用）',async()=>{run.value=null;run.value=await api<Run>('/api/v1/evaluations/run',{modelId:selected.value,question:question.value,expected:expected.value,maxOutputTokens:outputBudget.value});history.value=await api<Record<string,any>[]>('/api/v1/evaluations/history')})}
function chat(){return action('执行模型推理',async()=>{answer.value=null;answer.value=await api<Chat>(mode.value==='direct'?'/api/v1/chat':'/api/v1/acx/chat',mode.value==='direct'?{modelId:selected.value,message:prompt.value}:{modelId:autoRoute.value?'acx-auto':selected.value,message:prompt.value,skillIds:picked.value,useKnowledge:useKnowledge.value,useMemory:useMemory.value})})}
function saveModel(){return action('保存模型',async()=>{await api('/api/v1/model-config',modelForm.value);modelForm.value={name:'',url:config.value.endpoints[0]?.url||'',apiKey:''};addingModel.value=false;await refresh();notice.value='模型已配置，尚未实测。'})}
function deleteModel(id:string){if(!window.confirm('移除该模型及保存的凭据？'))return;return action('移除模型',async()=>{await api('/api/v1/model-config/'+id+'/delete',{});delete probes.value[id];await refresh()})}
function saveSkill(){return action('保存技能',async()=>{await api('/api/v1/skills',skillForm.value);skillForm.value={id:'',name:'',description:'',instructions:''};addingSkill.value=false;skills.value=await api<Skill[]>('/api/v1/skills');notice.value='技能已保存，审核内容后手动启用。'})}
function toggle(s:Skill){return action('更新技能状态',async()=>{await api('/api/v1/skills/'+s.id+'/activation',{enabled:!s.enabled});skills.value=await api<Skill[]>('/api/v1/skills');picked.value=picked.value.filter(id=>activeSkills.value.some(s=>s.id===id))})}
function pick(id:string){if(picked.value.includes(id))picked.value=picked.value.filter(x=>x!==id);else if(picked.value.length<3)picked.value=[...picked.value,id]}
async function loadContext(){contextItems.value=await api<ContextItem[]>('/api/v1/context?kind='+contextKind.value)}
function setKind(kind:string){if(busy.value)return;contextKind.value=kind;contextDetail.value=null;contextHits.value=null;addingContext.value=false;void action('加载资料',loadContext)}
function saveContext(){return action('保存并建立文本索引',async()=>{await api('/api/v1/context',{kind:contextKind.value,...contextForm.value});contextForm.value={title:'',source:'',content:''};addingContext.value=false;contextHits.value=null;await loadContext();notice.value='资料已保存并建立本地检索索引。'})}
function viewContext(id:string){return action('读取资料',async()=>{contextDetail.value=await api<ContextDetail>('/api/v1/context/'+id)})}
function viewSource(s:Source){tab.value='context';contextKind.value=s.kind;contextDetail.value=null;contextHits.value=null;return action('查看检索来源',async()=>{await loadContext();contextDetail.value=await api<ContextDetail>('/api/v1/context/'+s.id)})}
function removeContext(id:string){if(!window.confirm('删除该资料及其检索片段？已经发送给模型的历史请求不会被撤回。'))return;return action('删除资料',async()=>{await api('/api/v1/context/'+id+'/delete',{});contextDetail.value=null;contextHits.value=null;await loadContext()})}
function searchContext(){return action('本地检索',async()=>{contextHits.value=await api<Hit[]>('/api/v1/context/search',{query:contextQuery.value,knowledge:contextKind.value==='KNOWLEDGE',memory:contextKind.value==='MEMORY'})})}
function logout(){stopPoll();taskRows.value=[];taskDetail.value=null;addingTask.value=false;taskForm.value={title:'',goal:'',expected:'',modelId:''};profiles.value=[];autoRoute.value=false;contextItems.value=[];contextDetail.value=null;contextHits.value=null;contextForm.value={title:'',source:'',content:''};contextQuery.value='';useKnowledge.value=false;useMemory.value=false;addingContext.value=false;key.value='';connected.value=false;models.value=[];skills.value=[];run.value=null;history.value=[];answer.value=null;probes.value={};notice.value='';error.value='';modelForm.value.apiKey='';prompt.value='';picked.value=[]}
</script>
<template>
<div class="shell">
 <aside class="sidebar">
  <div class="brand"><div class="mark"><svg viewBox="0 0 36 36" fill="none"><path d="M5 28 18 5l13 23H5Z" stroke="currentColor" stroke-width="2.8" stroke-linejoin="round"/><path d="m11 19 14 0M18 5v23" stroke="currentColor" stroke-width="2"/></svg></div><div><b>ACX</b><small>COGNITIVE SYSTEMS</small></div></div>
  <p class="nav-label">工作空间</p>
  <button v-for="n in nav" :key="n.id" :class="{active:tab===n.id}" :disabled="!connected||busy" @click="navigate(n.id)"><svg viewBox="0 0 24 24"><path :d="icons[n.icon]"/></svg>{{n.label}}</button>
  <div class="sidebar-foot"><div class="dot" :class="{online:connected}"></div><div>{{connected?'管理会话已连接':'尚未连接'}}<small>v0.1 · 实验性开发版</small></div></div>
 </aside>
 <main>
  <header class="top"><div><div class="eyebrow">ACX <span>/</span> {{title}}</div><h1>{{title}}</h1></div><div class="header-actions"><span class="status">{{connected?'已认证':'未认证'}}</span><button v-if="connected" class="secondary" :disabled="busy" @click="logout">退出</button></div></header>
  <div v-if="busy" class="progress" role="status"><span class="spinner"></span>{{busyText}}，请勿重复提交</div>
  <div v-if="error" class="error" role="alert">{{error}}</div><div v-if="notice" class="notice" role="status">{{notice}}</div>
  <section v-if="!connected" class="login panel"><div class="eyebrow">SECURE ACCESS</div><h2>连接你的 ACX 实例</h2><p>使用服务端管理密钥连接。密钥只保留于当前页面内存。</p><label>管理密钥<input type="password" v-model="key" placeholder="ACX_ADMIN_KEY" autocomplete="off" @keyup.enter="key.length>=32&&connect()"></label><button class="primary" :disabled="busy||key.length<32" @click="connect">连接平台</button></section>
  <template v-else>
   <template v-if="tab==='overview'">
    <section class="hero"><div><div class="eyebrow">ADAPTIVE COGNITIVE EXTENSION</div><h2>让能力可度量，让增强可验证。</h2><p>连接模型，组合文本技能，比较真实执行结果。每次实验均以实际模型返回为准。</p><button class="primary" @click="navigate(models.length?'lab':'models')">{{models.length?'创建对照实验':'配置第一个模型'}} <span>→</span></button></div><svg class="hero-art" viewBox="0 0 240 170" fill="none"><g stroke="currentColor"><circle cx="120" cy="85" r="65"/><circle cx="120" cy="85" r="47"/><circle cx="120" cy="85" r="25"/><path d="M120 0v170M35 85h170M63 28l114 114M63 142 177 28"/><circle cx="120" cy="85" r="4" fill="currentColor"/><circle cx="167" cy="85" r="4" fill="currentColor"/><circle cx="120" cy="20" r="4" fill="currentColor"/></g></svg></section>
    <div class="metrics"><article><span>已配置模型</span><strong>{{models.length}}</strong><small>配置数量，不代表在线</small></article><article><span>近期实测响应</span><strong>{{verified}}</strong><small>最近 24 小时实测记录</small></article><article><span>已启用技能</span><strong>{{activeSkills.length}}</strong><small>可参与技能匹配</small></article><article><span>最近实验</span><strong>{{recentRuns}}</strong><small>最近 50 次运行范围</small></article></div>
    <section class="panel"><div class="section-head"><div><h2>运行入口</h2><p>按工作目标选择模块。</p></div></div><div class="entry-grid"><button v-for="n in nav.slice(1,7)" :key="n.id" class="entry" @click="navigate(n.id)"><svg viewBox="0 0 24 24"><path :d="icons[n.icon]"/></svg><b>{{n.label}}</b><span>→</span></button></div></section>
   </template>
   <template v-if="tab==='models'">
    <section class="panel"><div class="section-head"><div><h2>模型注册表</h2><p>云端及本地 OpenAI-compatible 模型。连接测试可能产生费用。</p></div><button class="primary" :disabled="busy||!config.enabled" @click="addingModel=!addingModel">＋ 添加模型</button></div>
    <div v-if="!config.enabled" class="info">Web 配置尚未开启：在服务器设置 ACX_CREDENTIAL_KEY 与 ACX_ALLOWED_PROVIDER_URLS 后重启。环境变量模型仍可使用。</div>
    <form v-if="addingModel" class="form-box" @submit.prevent="saveModel"><h3>新增授权模型</h3><label>供应商地址<select v-model="modelForm.url" required><option v-for="e in config.endpoints" :key="e.url" :value="e.url">{{e.url}}</option></select></label><label>真实模型 ID<input v-model="modelForm.name" required placeholder="供应商返回的 model ID"></label><label>API Key<input type="password" v-model="modelForm.apiKey" autocomplete="off" placeholder="本地无认证时留空"></label><div class="actions"><button class="primary" :disabled="busy">加密保存</button><button type="button" class="secondary" @click="addingModel=false;modelForm.apiKey=''">取消</button></div></form>
    <div v-if="!models.length" class="empty">尚无模型。请添加授权模型或配置服务端环境变量。</div>
    <div v-if="models.length" class="filter-bar"><label>搜索模型<input v-model="modelFilter" placeholder="输入模型名称"></label><label>部署类型<select v-model="modelKind"><option value="ALL">全部</option><option value="LOCAL">本地</option><option value="CLOUD">云端</option></select></label><span class="filter-count">{{filteredModels.length}} / {{models.length}} 个模型</span></div><div v-if="models.length&&!filteredModels.length" class="empty">没有符合条件的模型。</div>
    <article v-for="m in filteredModels" :key="m.id" class="model"><div class="model-icon"><svg viewBox="0 0 24 24"><path :d="icons.layers"/></svg></div><div class="model-main"><strong>{{m.name}}</strong><p>{{m.type==='LOCAL'?'本地':'云端'}} · {{healthLabel(m.id)}}</p><small v-if="profile(m.id)?.testedAt" class="health-detail">最近测试：{{profile(m.id)?.testedAt}}<span v-if="profile(m.id)?.error"> · {{profile(m.id)?.error}}</span></small></div><div class="actions"><button class="secondary" :disabled="busy" @click="probe(m.id)">实测连接</button><button v-if="m.id.startsWith('custom-')" class="text-danger" :disabled="busy" @click="deleteModel(m.id)">移除</button></div></article>
    </section>
   </template>
   <template v-if="tab==='lab'">
    <section class="panel"><div class="section-head"><div><h2>新建对照实验</h2><p>固定模型与测试题，比较四种运行策略。四种策略共用相同单次输出预算。</p></div><span class="tag">精确答案验证</span></div>
    <div class="experiment-steps"><div v-for="(label,id) in modes" :key="id"><span>{{id==='DIRECT'?'01':id==='SKILL'?'02':id==='ACX'?'03':'04'}}</span>{{label}}</div></div>
    <label>基础模型<select v-model="selected"><option disabled value="">请选择模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label><label>测试题<textarea rows="3" v-model="question"></textarea></label><label>标准答案<input v-model="expected"></label><div class="budget-box"><label>单次输出预算<select v-model.number="outputBudget"><option :value="32">32 Token</option><option :value="64">64 Token</option><option :value="128">128 Token</option><option :value="256">256 Token</option><option :value="512">512 Token</option></select></label><div><small>最多六次模型调用 · 理论输出上限</small><strong>{{outputBudget*6}} Token</strong><small>不含输入 Token；不是实际费用上限</small></div></div>
    <div class="info">标准答案不进入模型上下文。验证反馈组失败时最多修复一次，盲重试组固定两次；实际消耗分别记录，不等同于严格同成本实验。</div>
    <button class="primary" :disabled="busy||!selected||!question.trim()||!expected.trim()" @click="evaluate">运行四组实验 →</button></section>
    <section v-if="run" class="panel"><div class="section-head"><div><h2>实验结果</h2><p>{{run.modelName}} · {{run.id}}</p></div><span class="tag">{{count}} / {{run.results.length}} 通过</span></div><div class="results"><article v-for="r in run.results" :key="r.mode"><h3>{{modes[r.mode]||r.mode}}</h3><span :class="r.passed?'pass':'fail'">{{r.errorCode?'调用异常':r.passed?'校验通过':'校验未通过'}}</span><pre>{{r.errorCode||r.output||'（空输出）'}}</pre><dl><dt>调用次数</dt><dd>{{r.calls}}</dd><dt>Token</dt><dd>{{r.tokens??'未知'}}</dd><dt>耗时</dt><dd>{{(r.latencyMs/1000).toFixed(2)}} s</dd></dl></article></div></section>
   </template>
   <template v-if="tab==='chat'">
    <section class="panel"><div class="section-head"><div><h2>模型认知工作区</h2><p>增强模式会检索启用的文本技能，并按字符预算组装上下文。可以按需检索知识与已保存记忆，尚不包含外部工具执行。</p></div></div>
    <div class="segmented"><button :class="{chosen:mode==='direct'}" @click="mode='direct'">直接调用</button><button :class="{chosen:mode==='enhanced'}" @click="mode='enhanced'">技能增强</button></div>
    <div v-if="mode==='enhanced'" class="context-options"><div class="check-row"><label><input type="checkbox" v-model="autoRoute">自动模型路由</label></div><p>仅使用 24 小时内实测成功的模型，优先本地，再按实测延迟排序。不代表推理质量评分，不自动升级付费模型。</p></div>
    <label v-if="mode==='direct'||!autoRoute">模型<select v-model="selected"><option disabled value="">请选择模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label>
    <div v-if="mode==='enhanced'"><h3>技能选择</h3><p>不选择时自动匹配，最多三个。</p><div class="chips"><button v-for="s in activeSkills" :key="s.id" :class="{chosen:picked.includes(s.id)}" @click="pick(s.id)">{{s.name}}</button></div></div>
    <div v-if="mode==='enhanced'" class="context-options"><h3>上下文来源</h3><div class="check-row"><label><input type="checkbox" v-model="useKnowledge">检索知识库</label><label><input type="checkbox" v-model="useMemory">检索长期记忆</label></div><p>默认关闭。启用后，相关片段会发送给所选模型供应商；仅在允许共享这些资料时启用。</p></div>
    <label>任务描述<textarea v-model="prompt" rows="6" placeholder="描述你希望模型完成的任务…"></textarea></label><button class="primary" :disabled="busy||(!selected&&!(mode==='enhanced'&&autoRoute))||!prompt.trim()" @click="chat">执行任务 →</button></section>
    <section v-if="answer" class="panel"><h2>模型实际输出</h2><div v-if="answer.stages" class="trace"><span v-for="s in answer.stages" :key="s">{{s}}</span></div><pre class="output">{{answer.content}}</pre><div v-if="answer.references?.length" class="source-block"><h3>本次传入模型的参考资料</h3><p>以下仅表示检索和传入，不证明模型回答准确或实际引用。</p><div class="source-row" v-for="s in answer.references" :key="s.label"><span class="source-id">{{s.label}}</span><div><b>{{s.title}}</b><small>{{s.source}} · 片段 {{s.chunk+1}}</small></div><button class="secondary" :disabled="busy" @click="viewSource(s)">查看</button></div></div><p v-if="answer.contextChars">上下文字符数：{{answer.contextChars}}（非 Token 数）</p><p>模型：{{models.find(m=>m.id===(answer?.selectedModel||selected))?.name||answer.selectedModel||selected}} · Token：{{answer.tokens??'未知'}} · 耗时：{{(answer.latencyMs/1000).toFixed(2)}} s · 技能：{{answer.skills?.join('、')||'无'}}</p></section>
   </template>
   <template v-if="tab==='skills'">
    <section class="panel"><div class="section-head"><div><h2>文本技能库</h2><p>当前支持管理员维护的文本指令，不执行第三方脚本。</p></div><button class="primary" :disabled="busy" @click="addingSkill=!addingSkill">＋ 新增技能</button></div>
    <form v-if="addingSkill" class="form-box" @submit.prevent="saveSkill"><label>技能 ID<input v-model="skillForm.id" required placeholder="e.g. data-analysis" pattern="[a-z0-9][a-z0-9-]{1,62}"></label><label>名称<input v-model="skillForm.name" required></label><label>匹配关键词（空格分隔）<input v-model="skillForm.description" required></label><label>技能说明<textarea v-model="skillForm.instructions" rows="6" required></textarea></label><div class="actions"><button class="primary" :disabled="busy">保存为未启用</button><button type="button" class="secondary" @click="addingSkill=false">取消</button></div></form>
    <div class="skill-grid"><article v-for="s in skills" :key="s.id" class="skill-card"><div class="section-head"><div class="model-icon"><svg viewBox="0 0 24 24"><path :d="icons.skill"/></svg></div><button :class="['switch',s.enabled?'enabled':'']" role="switch" :aria-checked="s.enabled" :aria-label="s.name+'启用状态'" :disabled="busy" @click="toggle(s)"><span></span></button></div><h3>{{s.name}}</h3><p>{{s.description}}</p><details><summary>查看技能内容</summary><pre>{{s.instructions}}</pre></details><small>{{s.enabled?'已启用':'未启用'}} · {{s.id}}</small></article></div>
    </section>
   </template>
   <template v-if="tab==='tasks'">
    <section class="panel task-heading"><div class="section-head"><div><div class="eyebrow">TASK ORCHESTRATION</div><h2>任务执行中心</h2><p>模型生成计划，人工审批后，由后台 Worker 按依赖顺序执行。关闭网页不影响服务器上的队列。</p></div><div class="actions"><button class="secondary" :disabled="busy" @click="navigate('tasks')">刷新</button><button class="primary" :disabled="busy||!models.length" @click="newTask">＋ 新建任务</button></div></div>
      <div class="task-metrics"><div v-for="state in ['DRAFT','READY','RUNNING','COMPLETED','FAILED']" :key="state"><span>{{taskState(state)}}</span><strong>{{taskRows.filter(t=>t.state===state).length}}</strong></div></div>
      <p class="task-note">统计范围：最近 100 条任务。当前仅执行文本推理节点，不运行命令、不访问外部工具。</p>
    </section>
    <section v-if="addingTask" class="panel"><div class="section-head"><div><h2>创建任务</h2><p>生成计划会消耗一次模型调用；批准后才执行节点。整个任务最多预占 9 次调用（含计划和重试）。</p></div><button class="secondary" :disabled="busy" @click="addingTask=false">关闭</button></div>
     <form @submit.prevent="createTask"><label>任务名称<input v-model="taskForm.title" maxlength="120" required placeholder="例如：企业采购系统方案分析"></label><label>执行模型<select v-model="taskForm.modelId" required><option disabled value="">选择模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label><label>目标与约束<textarea v-model="taskForm.goal" rows="5" maxlength="6000" required placeholder="描述任务目标、交付内容与约束"></textarea></label><label>独立校验标准答案（可选）<input v-model="taskForm.expected" maxlength="2000" placeholder="仅适合精确答案任务；不会发送给模型"></label><div class="info">没有标准答案时只检查非空输出和正常结束，不验证事实正确性。计划最多 4 个文本节点。</div><button class="primary" :disabled="busy||!taskForm.modelId||!taskForm.title.trim()||!taskForm.goal.trim()">生成待审批计划 →</button></form>
    </section>
    <div class="task-layout">
      <section class="panel task-list"><h2>任务记录</h2><div v-if="!taskRows.length" class="empty">还没有任务，创建第一个任务开始。</div><button class="task-item" v-for="t in taskRows" :key="t.id" :disabled="busy" :class="{selected:taskDetail?.task.id===t.id}" @click="openTask(t.id)"><div><strong>{{t.title}}</strong><small>{{t.model_name}} · {{formatDate(t.updated_at)}}</small></div><span :class="['state-chip','state-'+t.state.toLowerCase()]">{{taskState(t.state)}}</span></button></section>
      <section v-if="taskDetail" class="panel task-detail"><div class="section-head"><div><div class="eyebrow">EXECUTION DETAIL</div><h2>{{taskDetail.task.title}}</h2><p>{{taskDetail.task.model_name}} · {{taskState(taskDetail.task.state)}}</p></div><span :class="['state-chip','state-'+taskDetail.task.state.toLowerCase()]">{{taskState(taskDetail.task.state)}}</span></div>
       <div class="task-progress"><div><b>{{taskCount}} / {{taskDetail.steps.length}} 节点完成</b><small>预占调用 {{taskDetail.task.calls}} / {{taskDetail.task.max_calls}} · Token {{taskDetail.task.tokens??'未知'}}</small></div><div class="track"><span :style="{width:(taskCount/Math.max(1,taskDetail.steps.length)*100)+'%'}"></span></div></div>
       <details class="task-goal"><summary>查看原始目标与校验设置</summary><pre>{{taskDetail.task.goal}}</pre><p>{{taskDetail.task.expected?'已配置精确答案校验':'仅结构校验'}}</p></details>
       <div class="actions task-controls"><button v-if="taskDetail.task.state==='DRAFT'" class="primary" :disabled="busy" @click="taskAction('approve')">批准并执行</button><button v-if="taskDetail.task.state==='FAILED'" class="primary" :disabled="busy||taskDetail.task.calls>=taskDetail.task.max_calls" @click="taskAction('retry')">从失败节点重试</button><button v-if="!['COMPLETED','CANCELLED'].includes(taskDetail.task.state)" class="secondary" :disabled="busy" @click="taskAction('cancel')">取消任务</button></div>
       <h3>任务 DAG · 依赖与检查点</h3><div class="task-timeline"><article v-for="s in taskDetail.steps" :key="s.step_no"><span :class="['node-number','node-'+s.state.toLowerCase()]">{{String(s.step_no).padStart(2,'0')}}</span><div class="node-body"><div class="section-head"><b>节点 {{s.step_no}}</b><span :class="['state-chip','state-'+s.state.toLowerCase()]">{{taskState(s.state)}}</span></div><p>{{s.instruction}}</p><small>前置依赖：{{s.dependencies||'无'}} · 尝试次数：{{s.attempt}}</small><div v-if="s.error" class="error node-error">{{s.error}}</div><details v-if="s.output"><summary>查看实际输出</summary><pre>{{s.output}}</pre></details></div></article></div>
       <h3>执行事件</h3><div class="task-events"><div v-for="e in taskDetail.events" :key="e.event_id"><span>{{formatDate(e.created_at)}}</span><b>{{e.detail}}</b></div></div>
      </section><section v-else class="panel task-placeholder"><div class="model-icon"><svg viewBox="0 0 24 24"><path :d="icons.workflow"/></svg></div><h2>选择一个任务</h2><p>查看计划、前置依赖、执行状态与历史事件。</p></section>
    </div>
   </template>
   <template v-if="tab==='context'">
    <section class="panel"><div class="section-head"><div><h2>知识与记忆资源</h2><p>本地持久化文本，中文与英文关键词检索，保留来源与片段编号。</p></div><button class="primary" :disabled="busy" @click="addingContext=!addingContext">＋ 新增资料</button></div>
    <div class="segmented"><button :class="{chosen:contextKind==='KNOWLEDGE'}" :disabled="busy" @click="setKind('KNOWLEDGE')">知识库</button><button :class="{chosen:contextKind==='MEMORY'}" :disabled="busy" @click="setKind('MEMORY')">长期记忆</button></div>
    <div class="info context-note">当前仅支持手动保存的文本，最多 100 条资料。不会自动记住对话，不会主动联网或生成向量。请勿保存敏感凭据。</div>
    <form v-if="addingContext" class="form-box" @submit.prevent="saveContext"><label>标题<input v-model="contextForm.title" maxlength="120" required></label><label>来源说明<input v-model="contextForm.source" maxlength="300" required placeholder="例如：项目说明、用户确认的偏好、文档名称"></label><label>正文<textarea v-model="contextForm.content" maxlength="16000" rows="8" required></textarea></label><p>{{contextForm.content.length}} / 16000 字符</p><div class="actions"><button class="primary" :disabled="busy">保存并建立索引</button><button class="secondary" type="button" @click="addingContext=false">取消</button></div></form>
    <div v-if="!contextItems.length" class="empty">暂无{{contextKind==='KNOWLEDGE'?'知识资料':'长期记忆'}}。可以添加真实内容后检索。</div>
    <div v-for="item in contextItems" :key="item.id" class="source-row"><span class="model-icon"><svg viewBox="0 0 24 24"><path :d="icons.book"/></svg></span><div><b>{{item.title}}</b><small>{{item.source}} · {{item.chars}} 字符</small></div><div class="actions"><button class="secondary" :disabled="busy" @click="viewContext(item.id)">查看</button><button class="text-danger" :disabled="busy" @click="removeContext(item.id)">删除</button></div></div>
    <div v-if="contextDetail" class="form-box"><div class="section-head"><div><h3>{{contextDetail.title}}</h3><p>{{contextDetail.source}}</p></div><button class="secondary" @click="contextDetail=null">关闭</button></div><pre class="output">{{contextDetail.content}}</pre></div>
    </section>
    <section class="panel"><h2>本地检索测试</h2><p>查看真实命中片段和相对匹配分数，不调用模型，也不产生模型 API 费用。</p><form @submit.prevent="searchContext"><label>检索问题<input v-model="contextQuery" maxlength="16000" required placeholder="输入与资料相关的问题"></label><button class="primary" :disabled="busy||!contextQuery.trim()">检索</button></form><div v-if="contextHits!==null" class="search-results"><h3>命中 {{contextHits.length}} 个片段</h3><div v-if="!contextHits.length" class="empty">没有匹配内容。</div><article v-for="h in contextHits" :key="h.id+'-'+h.chunk"><div class="section-head"><div><h3>{{h.title}}</h3><p>{{h.source}} · 片段 {{h.chunk+1}}</p></div><span class="tag">匹配分 {{h.score.toFixed(2)}}</span></div><pre>{{h.text}}</pre></article></div></section>
   </template>
   <section v-if="tab==='history'&&history.length" class="panel analytics-panel"><div class="section-head"><div><h2>策略表现分析</h2><p>基于最近 50 次实验，按模型搜索条件汇总；不受结果筛选影响。调用异常单独统计，通过率不包含异常。</p></div><span class="tag">描述性统计</span></div><div class="analytics-grid"><article v-for="r in analysisRows" :key="r.id"><h3>{{r.label}}</h3><strong>{{r.rate===null?'—':r.rate+'%'}}</strong><div class="rate-track" role="progressbar" :aria-label="r.label+'有效通过率'" :aria-valuenow="r.rate??undefined" aria-valuemin="0" aria-valuemax="100"><div :style="{width:(r.rate??0)+'%'}"></div></div><p>{{r.passed}} / {{r.valid}} 有效通过 · {{r.errors}} 异常</p><dl><dt>总调用次数</dt><dd>{{r.calls}}</dd><dt>已知 Token 合计</dt><dd>{{r.known?r.tokens:'未知'}}</dd><dt>用量已知记录</dt><dd>{{r.known}} / {{r.n}}</dd><dt>每成功任务 Token</dt><dd>{{r.perSuccess??'未知'}}</dd></dl></article></div><p class="analysis-note">不同题目、模型版本及调用预算可能影响结果；每成功任务 Token = 全部记录总 Token / 成功数，仅在用量完整且存在成功记录时计算。此统计不能证明增强策略存在因果收益。</p></section>
   <section v-if="tab==='history'" class="panel"><div class="section-head"><div><h2>历史实验记录</h2><p>最近 50 次真实运行，按实验时间排序。</p></div><button class="secondary" :disabled="busy" @click="navigate('history')">刷新</button></div><div class="filter-bar" v-if="history.length"><label>搜索模型<input v-model="historyFilter" placeholder="输入模型名称"></label><label>实验结果<select v-model="historyOutcome"><option value="ALL">全部</option><option value="PASS">通过</option><option value="FAIL">未通过</option><option value="ERROR">调用异常</option></select></label><button class="secondary" :disabled="!filteredHistory.length" @click="exportHistory">导出 JSON</button></div><div v-if="!filteredHistory.length" class="empty">{{history.length?'没有符合筛选条件的记录。':'暂无实验记录。'}}</div><div class="table-wrap" v-else><table><thead><tr><th>时间</th><th>模型</th><th>模式</th><th>结果</th><th>调用</th><th>Token</th></tr></thead><tbody><tr v-for="(r,i) in filteredHistory" :key="i"><td>{{r.created_at}}</td><td>{{r.model_name}}</td><td>{{modes[r.mode]||r.mode}}</td><td :class="r.passed?'pass':'fail'">{{r.error_code?'异常':r.passed?'通过':'未通过'}}</td><td>{{r.calls}}</td><td>{{r.tokens??'未知'}}</td></tr></tbody></table></div></section>
  </template>
 </main>
</div>
</template>
