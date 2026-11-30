<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {groups,navigation,navigationIcons} from '../navigation'
const props=defineProps<{current:string,connected:boolean,busy:boolean,search:string}>()
const emit=defineEmits<{(e:'update:search',v:string):void,(e:'navigate',id:string):void}>()
const compact=ref(false),closed=ref<string[]>([])
const visible=computed(()=>navigation.filter(n=>n.label.includes(props.search.trim())))
const sections=computed(()=>groups.map(label=>({label,items:visible.value.filter(n=>n.group===label)})).filter(g=>g.items.length))
const expanded=(label:string)=>!!props.search.trim()||!closed.value.includes(label)
function toggle(label:string){if(props.search.trim())return;closed.value=expanded(label)?[...closed.value,label]:closed.value.filter(x=>x!==label)}
function go(id:string){emit('navigate',id);compact.value=false}
watch(()=>props.current,()=>{const group=navigation.find(n=>n.id===props.current)?.group;closed.value=closed.value.filter(n=>n!==group)})
</script>
<template>
<aside class="sidebar acx-navigation" aria-label="工作空间导航" :class="{'mobile-open':compact}">
 <div class="brand"><div class="mark" aria-hidden="true"><svg viewBox="0 0 36 36" fill="none"><path d="M6 27 15 8h6l9 19h-5l-2-5H13l-2 5z M15 18h6l-3-7z" fill="currentColor" stroke="none"/></svg></div><b>ACX</b><button class="mobile-menu-toggle" type="button" :aria-expanded="compact" aria-label="展开功能菜单" @click="compact=!compact"><svg viewBox="0 0 24 24"><path d="M4 6h16M4 12h16M4 18h16"/></svg></button></div>
 <div class="navigation-content">
  <div class="nav-search"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M10 3a7 7 0 1 0 0 14 7 7 0 0 0 0-14m5 12 6 6"/></svg><input :value="search" aria-label="搜索功能模块" placeholder="搜索功能模块" :disabled="!connected" @input="emit('update:search',($event.target as HTMLInputElement).value)" @keydown.esc="emit('update:search','')"><button v-if="search" type="button" aria-label="清除模块搜索" @click="emit('update:search','')">×</button></div>
  <p v-if="!visible.length" class="nav-no-match" role="status">未找到匹配模块</p>
  <nav class="nav-groups" aria-label="功能菜单"><section v-for="group in sections" :key="group.label" class="nav-group" :aria-label="group.label"><button type="button" class="nav-group-title" :aria-expanded="expanded(group.label)" @click="toggle(group.label)"><span>{{group.label}}</span><svg viewBox="0 0 24 24" aria-hidden="true"><path d="m7 10 5 5 5-5"/></svg></button><div v-show="expanded(group.label)" class="nav-items"><button v-for="n in group.items" :key="n.id" type="button" class="nav-item" :class="{active:current===n.id}" :aria-current="current===n.id?'page':undefined" :disabled="!connected||busy" @click="go(n.id)"><svg viewBox="0 0 24 24" aria-hidden="true"><path :d="navigationIcons[n.icon]"/></svg><span>{{n.label}}</span></button></div></section></nav>
 </div>
 <div class="sidebar-foot"><div class="dot" :class="{online:connected}"></div><span>{{connected?'管理会话已连接':'尚未连接'}}</span></div>
</aside>
</template>
