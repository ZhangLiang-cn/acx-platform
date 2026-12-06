<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {cognitiveFeatures,hubFeatures,navigationIcons} from '../navigation'
const props=defineProps<{page:string,selectedFeature?:string,busy:boolean,modelCount:number,skillCount:number,enabledSkills:number}>()
const emit=defineEmits<{(e:'navigate',id:string):void}>()
const active=ref('')
const features=computed(()=>props.page==='cognitive'?cognitiveFeatures:hubFeatures[props.page]||[])
const feature=computed(()=>features.value.find(f=>f.id===active.value)||features.value[0])
watch([()=>props.page,()=>props.selectedFeature],()=>{active.value=features.value.some(f=>f.id===props.selectedFeature)?props.selectedFeature!:features.value[0]?.id||''},{immediate:true})
const shortcuts=[{id:'chat',icon:'chat',title:'开始对话',desc:'选择模型，直接问答或使用认知增强'},{id:'tasks',icon:'workflow',title:'执行任务',desc:'创建计划，审核并执行任务'},{id:'compare',icon:'compare',title:'验证能力',desc:'对比原始模型与增强结果'},{id:'evolution',icon:'brain',title:'持续改进',desc:'查看反馈与改进候选'}]
const steps=[{id:'models',title:'接入模型',text:'配置本地或云端模型，验证可用性'},{id:'chat',title:'开始使用',text:'通过对话执行分析与工作任务'},{id:'compare',title:'比较效果',text:'用同一个问题检查增强效果'},{id:'evolution',title:'反馈与改进',text:'评估能力缺口，审查改进候选'}]
</script>
<template>
<section v-if="page==='dashboard'" class="acx-home" aria-label="工作台内容">
 <div class="home-intro"><div><h2>开始你的工作</h2><p>从模型对话到任务执行、能力验证与持续改进。</p></div><button class="primary" type="button" :disabled="busy" @click="emit('navigate',modelCount?'chat':'models')">{{modelCount?'开始对话':'接入模型'}}</button></div>
 <div class="home-stats"><div><span>已配置模型</span><strong>{{modelCount}}</strong><button type="button" class="text-link" @click="emit('navigate','models')">管理模型</button></div><div><span>技能总数</span><strong>{{skillCount}}</strong><button type="button" class="text-link" @click="emit('navigate','skills')">管理技能</button></div><div><span>已启用技能</span><strong>{{enabledSkills}}</strong><button type="button" class="text-link" @click="emit('navigate','skills')">查看技能</button></div></div>
 <section class="home-section"><h2>常用操作</h2><div class="home-shortcuts"><button v-for="item in shortcuts" :key="item.id" type="button" :disabled="busy" @click="emit('navigate',item.id)"><span class="shortcut-icon"><svg viewBox="0 0 24 24" aria-hidden="true"><path :d="navigationIcons[item.icon]"/></svg></span><span><b>{{item.title}}</b><span>{{item.desc}}</span></span><svg class="shortcut-arrow" viewBox="0 0 24 24" aria-hidden="true"><path d="m9 6 6 6-6 6"/></svg></button></div></section>
 <section class="home-section"><h2>使用流程</h2><div class="home-steps"><button v-for="(item,i) in steps" :key="item.id" type="button" :disabled="busy" @click="emit('navigate',item.id)"><span class="step-index">{{i+1}}</span><b>{{item.title}}</b><span>{{item.text}}</span></button></div></section>
</section>
<section v-else class="feature-workspace" :aria-label="page==='cognitive'?'认知能力目录':'模块功能目录'">
 <div v-if="page==='cognitive'" class="cognition-intro"><div><h2>认知能力体系</h2><p>以任务目标、模型能力、推理结果与真实反馈形成受控的增强闭环。</p></div><button class="primary" type="button" :disabled="busy" @click="emit('navigate','chat')">开始认知对话</button></div>
 <div class="feature-layout">
  <nav class="feature-index" aria-label="功能分类"><button v-for="item in features" :key="item.id" type="button" :class="{active:feature?.id===item.id}" :aria-current="feature?.id===item.id?'true':undefined" @click="active=item.id">{{item.title}}</button></nav>
  <section v-if="feature" class="feature-detail" :key="feature.id" aria-label="功能详情">
   <header><h2>{{feature.title}}</h2><span class="feature-status" :class="feature.status==='已接通'?'available':feature.status==='部分接通'?'partial':'planned'">{{feature.status}}</span></header>
   <p class="feature-description">{{feature.description}}</p>
   <div class="feature-scope"><h3>功能范围</h3><div v-for="item in feature.scope" :key="item"><span class="scope-marker"></span>{{item}}</div></div>
   <div v-if="feature.status!=='已接通'" class="feature-note">{{feature.status==='待开发'?'当前为功能规划页面，尚未接入业务服务。':'已有相关功能入口，完整能力仍需研发与验收。'}}</div>
   <button v-if="feature.route" type="button" class="primary" :disabled="busy" @click="emit('navigate',feature.route)">{{feature.action||'打开功能'}}</button>
  </section>
 </div>
</section>
</template>
