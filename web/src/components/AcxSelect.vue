<script setup lang="ts">
import {computed,nextTick,onMounted,onUnmounted,ref,watch,useId} from 'vue'
export type AcxSelectOption={value:string,label:string,description?:string,disabled?:boolean}
const props=withDefaults(defineProps<{modelValue:string,options:AcxSelectOption[],placeholder?:string,disabled?:boolean,ariaLabel?:string}>(),{placeholder:'请选择',disabled:false,ariaLabel:'选择'})
const emit=defineEmits<{(e:'update:modelValue',value:string):void}>()
const root=ref<HTMLElement|null>(null),open=ref(false),active=ref(0),uid=useId(),opensUp=ref(false)
const selected=computed(()=>props.options.find(o=>o.value===props.modelValue))
const enabled=computed(()=>props.options.map((o,i)=>({o,i})).filter(x=>!x.o.disabled))
function focusIndex(index:number){if(!enabled.value.length)return;active.value=enabled.value[(index+enabled.value.length)%enabled.value.length].i}
function move(delta:number){const index=enabled.value.findIndex(x=>x.i===active.value);focusIndex(index<0?(delta>0?0:enabled.value.length-1):index+delta)}
function show(){if(props.disabled)return;const rect=root.value?.getBoundingClientRect();opensUp.value=!!rect&&window.innerHeight-rect.bottom<270&&rect.top>window.innerHeight-rect.bottom;open.value=true;const index=enabled.value.findIndex(x=>x.o.value===props.modelValue);focusIndex(Math.max(0,index))}
function choose(option:AcxSelectOption){if(props.disabled||option.disabled)return;emit('update:modelValue',option.value);open.value=false;nextTick(()=>root.value?.querySelector<HTMLButtonElement>('.acx-select-trigger')?.focus())}
function keydown(event:KeyboardEvent){
 if(props.disabled)return
 if(['ArrowDown','ArrowUp','Home','End'].includes(event.key)){event.preventDefault();if(!open.value){show();if(event.key==='ArrowUp'&&!selected.value)focusIndex(enabled.value.length-1);if(event.key==='ArrowDown'||event.key==='ArrowUp')return}if(event.key==='ArrowDown')move(1);if(event.key==='ArrowUp')move(-1);if(event.key==='Home')focusIndex(0);if(event.key==='End')focusIndex(enabled.value.length-1)}
 else if(event.key==='Enter'||event.key===' '){event.preventDefault();if(!open.value)show();else{const option=props.options[active.value];if(option)choose(option)}}
 else if(event.key==='Escape'||event.key==='Tab')open.value=false
}
function outside(event:PointerEvent){if(root.value&&!root.value.contains(event.target as Node))open.value=false}
watch(active,async()=>{if(!open.value)return;await nextTick();document.getElementById(uid+'-option-'+active.value)?.scrollIntoView({block:'nearest'})})
watch(()=>props.disabled,v=>{if(v)open.value=false})
watch(()=>props.modelValue,()=>{if(!open.value)active.value=Math.max(0,props.options.findIndex(o=>o.value===props.modelValue))})
onMounted(()=>document.addEventListener('pointerdown',outside))
onUnmounted(()=>document.removeEventListener('pointerdown',outside))
</script>
<template>
<div ref="root" class="acx-select" :class="{opened:open,disabled,'opens-up':opensUp}">
 <button type="button" class="acx-select-trigger" role="combobox" :aria-label="ariaLabel" :aria-expanded="open" :aria-controls="open?uid+'-list':undefined" :aria-activedescendant="open&&enabled.length?uid+'-option-'+active:undefined" :disabled="disabled" @click="open?open=false:show()" @keydown="keydown">
  <span class="acx-select-value"><b>{{selected?.label||placeholder}}</b></span>
  <svg viewBox="0 0 20 20" aria-hidden="true"><path d="m5 7.5 5 5 5-5"/></svg>
 </button>
 <Transition name="acx-menu">
  <div v-if="open" :id="uid+'-list'" class="acx-select-menu" role="listbox" :aria-label="ariaLabel">
   <div v-if="!options.length" class="acx-select-empty">暂无可选项</div>
   <button v-for="(option,index) in options" :key="option.value" :id="uid+'-option-'+index" type="button" role="option" tabindex="-1" :aria-selected="option.value===modelValue" :disabled="option.disabled" :class="{active:active===index,selected:option.value===modelValue}" @mouseenter="active=index" @click="choose(option)">
    <span><b>{{option.label}}</b><small v-if="option.description">{{option.description}}</small></span><svg v-if="option.value===modelValue" viewBox="0 0 20 20" aria-hidden="true"><path d="m4 10 4 4 8-8"/></svg>
   </button>
  </div>
 </Transition>
</div>
</template>
<style scoped>
.acx-select{position:relative;min-width:0;width:100%}.acx-select-trigger{width:100%;min-height:44px;display:flex;align-items:center;justify-content:space-between;gap:12px;padding:8px 12px;border:1px solid light-dark(#d8e0eb,var(--night-border));border-radius:10px;background:light-dark(#fff,var(--night-surface));color:light-dark(#253750,var(--night-ink));text-align:left;transition:border-color .16s,box-shadow .16s,background .16s}.acx-select-trigger:hover,.acx-select.opened .acx-select-trigger{border-color:light-dark(#8ca8d5,var(--night-border));background:light-dark(#fbfcff,var(--night-surface))}.acx-select-trigger:focus-visible{outline:3px solid light-dark(#b8cdf0,var(--night-border));outline-offset:2px}.acx-select-value{display:grid;gap:1px;min-width:0}.acx-select-value b{font-size:14px;font-weight:600;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.acx-select-value small{font-size:11px;color:light-dark(#738197,var(--night-muted));overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.acx-select-trigger>svg{width:17px;height:17px;flex-shrink:0;fill:none;stroke:currentColor;stroke-width:1.7;transition:transform .16s}.acx-select.opened .acx-select-trigger>svg{transform:rotate(180deg)}.acx-select-menu{position:absolute;z-index:80;top:calc(100% + 7px);left:0;right:0;max-height:260px;overflow:auto;padding:5px;border:1px solid light-dark(#dce4ef,var(--night-border));border-radius:12px;background:light-dark(#fff,var(--night-surface));box-shadow:0 16px 40px #19365a20}.acx-select-menu button{width:100%;display:flex;align-items:center;justify-content:space-between;gap:10px;padding:9px 10px;border:0;border-radius:8px;background:transparent;color:light-dark(#2c3f59,var(--night-ink));text-align:left}.acx-select-menu button:hover,.acx-select-menu button.active{background:light-dark(#f1f5fc,var(--night-subtle))}.acx-select-menu button.selected{color:light-dark(#2857a5,var(--night-blue));background:light-dark(#edf3ff,var(--night-subtle))}.acx-select-menu button span{display:grid;gap:2px;min-width:0}.acx-select-menu button b{font-size:13px;font-weight:600}.acx-select-menu button small{font-size:11px;color:light-dark(#738197,var(--night-muted));white-space:normal}.acx-select-menu button>svg{width:16px;height:16px;fill:none;stroke:currentColor;stroke-width:2;flex-shrink:0}.acx-select.disabled{opacity:.55}.acx-menu-enter-active,.acx-menu-leave-active{transition:opacity .14s ease,transform .14s ease}.acx-menu-enter-from,.acx-menu-leave-to{opacity:0;transform:translateY(-5px) scale(.99)}

.acx-select.opens-up .acx-select-menu{top:auto;bottom:calc(100% + 6px)}.acx-select-trigger{min-height:40px;border-radius:7px;font-weight:500}.acx-select-value b{font-weight:500}.acx-select-menu{border-radius:9px;box-shadow:0 12px 32px #172b4d24}.acx-select-menu button{border-radius:5px}.acx-select-empty{padding:12px;color:light-dark(#64748b,var(--night-muted));font-size:13px;text-align:center}.acx-menu-enter-from,.acx-menu-leave-to{transform:translateY(-3px);opacity:0}@media(prefers-reduced-motion:reduce){.acx-menu-enter-active,.acx-menu-leave-active{transition:none}}
</style>
