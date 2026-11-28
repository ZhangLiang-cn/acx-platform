<script setup lang="ts">
import {ref,computed} from 'vue'
type Model={id:string,name:string,type:string,state:string}
type Skill={id:string,name:string,description:string,instructions:string,enabled:boolean}
type Result={mode:string,output:string,passed:boolean,calls:number,tokens:number|null,latencyMs:number,errorCode?:string}
type Run={id:string,modelId:string,modelName:string,results:Result[]}
type Config={enabled:boolean,endpoints:{url:string,type:string}[]}
type Chat={content:string,tokens:number|null,latencyMs:number,calls?:number,skills?:string[],stages?:string[]}
const nav=[{id:'overview',label:'工作台',icon:'grid'},{id:'lab',label:'评测实验室',icon:'flask'},{id:'chat',label:'认知工作区',icon:'chat'},{id:'models',label:'模型中心',icon:'layers'},{id:'skills',label:'技能中心',icon:'skill'},{id:'history',label:'实验历史',icon:'history'}]
const icons:Record<string,string>={grid:'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',flask:'M9 3h6 M10 3v7l-6 9a1 1 0 0 0 1 2h14a1 1 0 0 0 1-2l-6-9V3 M7 15h10',chat:'M21 11a8 8 0 0 1-8 8H5l-3 3v-7a8 8 0 0 1-1-4 10 10 0 0 1 20 0z',layers:'M12 3 3 8l9 5 9-5z M3 12l9 5 9-5 M3 16l9 5 9-5',skill:'M3 7h6V4h5v3h7v6h-3v4h3v4H3v-6h3v-4H3z',history:'M3 12a9 9 0 1 0 3-7 M3 3v6h6 M12 7v6l4 2'}
const key=ref(''),connected=ref(false),models=ref<Model[]>([]),skills=ref<Skill[]>([]),selected=ref('')
const tab=ref('overview'),busy=ref(false),error=ref(''),notice=ref(''),busyText=ref('')
const question=ref('17 × 23 等于多少？只输出数字。'),expected=ref('391'),prompt=ref(''),answer=ref<Chat|null>(null)
const run=ref<Run|null>(null),history=ref<Record<string,any>[]>([])
const probes=ref<Record<string,{ok:boolean,text:string}>>({})
const mode=ref('enhanced'),picked=ref<string[]>([]),config=ref<Config>({enabled:false,endpoints:[]})
const modelForm=ref({name:'',url:'',apiKey:''}),skillForm=ref({id:'',name:'',description:'',instructions:''})
const addingModel=ref(false),addingSkill=ref(false)
const modes:Record<string,string>={DIRECT:'原始模型',SKILL:'固定指令',ACX:'验证反馈',RETRY_CONTROL:'盲重试对照'}
const count=computed(()=>run.value?.results.filter(r=>r.passed).length??0)
const activeSkills=computed(()=>skills.value.filter(s=>s.enabled))
const recentRuns=computed(()=>new Set(history.value.map(r=>r.id)).size)
const verified=computed(()=>Object.values(probes.value).filter(p=>p.ok).length)
const title=computed(()=>nav.find(n=>n.id===tab.value)?.label||'工作台')
async function api<T>(path:string,body?:object):Promise<T>{
 const response=await fetch(path,{method:body?'POST':'GET',headers:{'Content-Type':'application/json','X-ACX-Key':key.value},body:body?JSON.stringify(body):undefined})
 let data:any;try{data=await response.json()}catch{throw new Error('服务响应异常 '+response.status)}
 if(!response.ok)throw new Error(data.message||data.error?.message||data.detail||'请求失败 '+response.status)
 return data as T
}
async function action(label:string,f:()=>Promise<void>){if(busy.value)return;busy.value=true;busyText.value=label;error.value='';notice.value='';try{await f()}catch(e){error.value=e instanceof Error?e.message:String(e)}finally{busy.value=false;busyText.value=''}}
async function refresh(){models.value=await api<Model[]>('/api/v1/models');if(!models.value.some(m=>m.id===selected.value))selected.value=models.value[0]?.id||'';skills.value=await api<Skill[]>('/api/v1/skills');config.value=await api<Config>('/api/v1/model-config');modelForm.value.url=config.value.endpoints[0]?.url||'';history.value=await api<Record<string,any>[]>('/api/v1/evaluations/history')}
function connect(){return action('连接平台',async()=>{await refresh();connected.value=true;tab.value='overview'})}
function navigate(id:string){tab.value=id;if(connected.value&&id==='history')void action('读取实验历史',async()=>{history.value=await api<Record<string,any>[]>('/api/v1/evaluations/history')})}
function probe(id:string){return action('实测模型',async()=>{try{const d=await api<{latencyMs:number,content:string}>('/api/v1/models/'+id+'/probe',{});probes.value[id]={ok:true,text:'响应成功 · '+d.latencyMs+' ms'};notice.value='模型实际返回：'+d.content}catch(e){probes.value[id]={ok:false,text:'调用失败'};throw e}})}
function evaluate(){return action('运行对照实验（最多六次模型调用）',async()=>{run.value=null;run.value=await api<Run>('/api/v1/evaluations/run',{modelId:selected.value,question:question.value,expected:expected.value});history.value=await api<Record<string,any>[]>('/api/v1/evaluations/history')})}
function chat(){return action('执行模型推理',async()=>{answer.value=null;answer.value=await api<Chat>(mode.value==='direct'?'/api/v1/chat':'/api/v1/acx/chat',mode.value==='direct'?{modelId:selected.value,message:prompt.value}:{modelId:selected.value,message:prompt.value,skillIds:picked.value})})}
function saveModel(){return action('保存模型',async()=>{await api('/api/v1/model-config',modelForm.value);modelForm.value={name:'',url:config.value.endpoints[0]?.url||'',apiKey:''};addingModel.value=false;await refresh();notice.value='模型已配置，尚未实测。'})}
function deleteModel(id:string){if(!window.confirm('移除该模型及保存的凭据？'))return;return action('移除模型',async()=>{await api('/api/v1/model-config/'+id+'/delete',{});delete probes.value[id];await refresh()})}
function saveSkill(){return action('保存技能',async()=>{await api('/api/v1/skills',skillForm.value);skillForm.value={id:'',name:'',description:'',instructions:''};addingSkill.value=false;skills.value=await api<Skill[]>('/api/v1/skills');notice.value='技能已保存，审核内容后手动启用。'})}
function toggle(s:Skill){return action('更新技能状态',async()=>{await api('/api/v1/skills/'+s.id+'/activation',{enabled:!s.enabled});skills.value=await api<Skill[]>('/api/v1/skills');picked.value=picked.value.filter(id=>activeSkills.value.some(s=>s.id===id))})}
function pick(id:string){if(picked.value.includes(id))picked.value=picked.value.filter(x=>x!==id);else if(picked.value.length<3)picked.value=[...picked.value,id]}
function logout(){key.value='';connected.value=false;models.value=[];skills.value=[];run.value=null;history.value=[];answer.value=null;probes.value={};notice.value='';error.value='';modelForm.value.apiKey='';prompt.value='';picked.value=[]}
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
    <div class="metrics"><article><span>已配置模型</span><strong>{{models.length}}</strong><small>配置数量，不代表在线</small></article><article><span>本会话实测成功</span><strong>{{verified}}</strong><small>实际推理响应</small></article><article><span>已启用技能</span><strong>{{activeSkills.length}}</strong><small>可参与技能匹配</small></article><article><span>最近实验</span><strong>{{recentRuns}}</strong><small>最近 50 次运行范围</small></article></div>
    <section class="panel"><div class="section-head"><div><h2>运行入口</h2><p>按工作目标选择模块。</p></div></div><div class="entry-grid"><button v-for="n in nav.slice(1,5)" :key="n.id" class="entry" @click="navigate(n.id)"><svg viewBox="0 0 24 24"><path :d="icons[n.icon]"/></svg><b>{{n.label}}</b><span>→</span></button></div></section>
   </template>
   <template v-if="tab==='models'">
    <section class="panel"><div class="section-head"><div><h2>模型注册表</h2><p>云端及本地 OpenAI-compatible 模型。连接测试可能产生费用。</p></div><button class="primary" :disabled="busy||!config.enabled" @click="addingModel=!addingModel">＋ 添加模型</button></div>
    <div v-if="!config.enabled" class="info">Web 配置尚未开启：在服务器设置 ACX_CREDENTIAL_KEY 与 ACX_ALLOWED_PROVIDER_URLS 后重启。环境变量模型仍可使用。</div>
    <form v-if="addingModel" class="form-box" @submit.prevent="saveModel"><h3>新增授权模型</h3><label>供应商地址<select v-model="modelForm.url" required><option v-for="e in config.endpoints" :key="e.url" :value="e.url">{{e.url}}</option></select></label><label>真实模型 ID<input v-model="modelForm.name" required placeholder="供应商返回的 model ID"></label><label>API Key<input type="password" v-model="modelForm.apiKey" autocomplete="off" placeholder="本地无认证时留空"></label><div class="actions"><button class="primary" :disabled="busy">加密保存</button><button type="button" class="secondary" @click="addingModel=false;modelForm.apiKey=''">取消</button></div></form>
    <div v-if="!models.length" class="empty">尚无模型。请添加授权模型或配置服务端环境变量。</div>
    <article v-for="m in models" :key="m.id" class="model"><div class="model-icon"><svg viewBox="0 0 24 24"><path :d="icons.layers"/></svg></div><div class="model-main"><strong>{{m.name}}</strong><p>{{m.type==='LOCAL'?'本地':'云端'}} · {{probes[m.id]?.text||'已配置 / 未实测'}}</p></div><div class="actions"><button class="secondary" :disabled="busy" @click="probe(m.id)">实测连接</button><button v-if="m.id.startsWith('custom-')" class="text-danger" :disabled="busy" @click="deleteModel(m.id)">移除</button></div></article>
    </section>
   </template>
   <template v-if="tab==='lab'">
    <section class="panel"><div class="section-head"><div><h2>新建对照实验</h2><p>固定模型与测试题，比较四种运行策略。每次调用上限为 512 输出 Token。</p></div><span class="tag">精确答案验证</span></div>
    <div class="experiment-steps"><div v-for="(label,id) in modes" :key="id"><span>{{id==='DIRECT'?'01':id==='SKILL'?'02':id==='ACX'?'03':'04'}}</span>{{label}}</div></div>
    <label>基础模型<select v-model="selected"><option disabled value="">请选择模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label><label>测试题<textarea rows="3" v-model="question"></textarea></label><label>标准答案<input v-model="expected"></label>
    <div class="info">标准答案不进入模型上下文。验证反馈组失败时最多修复一次，盲重试组固定两次；实际消耗分别记录，不等同于严格同成本实验。</div>
    <button class="primary" :disabled="busy||!selected||!question.trim()||!expected.trim()" @click="evaluate">运行四组实验 →</button></section>
    <section v-if="run" class="panel"><div class="section-head"><div><h2>实验结果</h2><p>{{run.modelName}} · {{run.id}}</p></div><span class="tag">{{count}} / {{run.results.length}} 通过</span></div><div class="results"><article v-for="r in run.results" :key="r.mode"><h3>{{modes[r.mode]||r.mode}}</h3><span :class="r.passed?'pass':'fail'">{{r.errorCode?'调用异常':r.passed?'校验通过':'校验未通过'}}</span><pre>{{r.errorCode||r.output||'（空输出）'}}</pre><dl><dt>调用次数</dt><dd>{{r.calls}}</dd><dt>Token</dt><dd>{{r.tokens??'未知'}}</dd><dt>耗时</dt><dd>{{(r.latencyMs/1000).toFixed(2)}} s</dd></dl></article></div></section>
   </template>
   <template v-if="tab==='chat'">
    <section class="panel"><div class="section-head"><div><h2>模型认知工作区</h2><p>增强模式会检索启用的文本技能，并按字符预算组装上下文。尚不包含外部工具执行。</p></div></div>
    <div class="segmented"><button :class="{chosen:mode==='direct'}" @click="mode='direct'">直接调用</button><button :class="{chosen:mode==='enhanced'}" @click="mode='enhanced'">技能增强</button></div>
    <label>模型<select v-model="selected"><option disabled value="">请选择模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.name}}</option></select></label>
    <div v-if="mode==='enhanced'"><h3>技能选择</h3><p>不选择时自动匹配，最多三个。</p><div class="chips"><button v-for="s in activeSkills" :key="s.id" :class="{chosen:picked.includes(s.id)}" @click="pick(s.id)">{{s.name}}</button></div></div>
    <label>任务描述<textarea v-model="prompt" rows="6" placeholder="描述你希望模型完成的任务…"></textarea></label><button class="primary" :disabled="busy||!selected||!prompt.trim()" @click="chat">执行任务 →</button></section>
    <section v-if="answer" class="panel"><h2>模型实际输出</h2><div v-if="answer.stages" class="trace"><span v-for="s in answer.stages" :key="s">{{s}}</span></div><pre class="output">{{answer.content}}</pre><p>Token：{{answer.tokens??'未知'}} · 耗时：{{(answer.latencyMs/1000).toFixed(2)}} s · 技能：{{answer.skills?.join('、')||'无'}}</p></section>
   </template>
   <template v-if="tab==='skills'">
    <section class="panel"><div class="section-head"><div><h2>文本技能库</h2><p>当前支持管理员维护的文本指令，不执行第三方脚本。</p></div><button class="primary" :disabled="busy" @click="addingSkill=!addingSkill">＋ 新增技能</button></div>
    <form v-if="addingSkill" class="form-box" @submit.prevent="saveSkill"><label>技能 ID<input v-model="skillForm.id" required placeholder="e.g. data-analysis" pattern="[a-z0-9][a-z0-9-]{1,62}"></label><label>名称<input v-model="skillForm.name" required></label><label>匹配关键词（空格分隔）<input v-model="skillForm.description" required></label><label>技能说明<textarea v-model="skillForm.instructions" rows="6" required></textarea></label><div class="actions"><button class="primary" :disabled="busy">保存为未启用</button><button type="button" class="secondary" @click="addingSkill=false">取消</button></div></form>
    <div class="skill-grid"><article v-for="s in skills" :key="s.id" class="skill-card"><div class="section-head"><div class="model-icon"><svg viewBox="0 0 24 24"><path :d="icons.skill"/></svg></div><button :class="['switch',s.enabled?'enabled':'']" role="switch" :aria-checked="s.enabled" :aria-label="s.name+'启用状态'" :disabled="busy" @click="toggle(s)"><span></span></button></div><h3>{{s.name}}</h3><p>{{s.description}}</p><details><summary>查看技能内容</summary><pre>{{s.instructions}}</pre></details><small>{{s.enabled?'已启用':'未启用'}} · {{s.id}}</small></article></div>
    </section>
   </template>
   <section v-if="tab==='history'" class="panel"><div class="section-head"><div><h2>历史实验记录</h2><p>最近 50 次真实运行，按实验时间排序。</p></div><button class="secondary" :disabled="busy" @click="navigate('history')">刷新</button></div><div v-if="!history.length" class="empty">暂无实验记录。</div><div class="table-wrap" v-else><table><thead><tr><th>时间</th><th>模型</th><th>模式</th><th>结果</th><th>调用</th><th>Token</th></tr></thead><tbody><tr v-for="(r,i) in history" :key="i"><td>{{r.created_at}}</td><td>{{r.model_name}}</td><td>{{modes[r.mode]||r.mode}}</td><td :class="r.passed?'pass':'fail'">{{r.error_code?'异常':r.passed?'通过':'未通过'}}</td><td>{{r.calls}}</td><td>{{r.tokens??'未知'}}</td></tr></tbody></table></div></section>
  </template>
 </main>
</div>
</template>
