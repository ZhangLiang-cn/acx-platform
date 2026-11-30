import test from 'node:test'
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'

const source=readFileSync(new URL('../src/App.vue',import.meta.url),'utf8')

test('synchronous setup watchers only reference initialized mode state',()=>{
 const declaration=source.indexOf("const mode=ref('enhanced')")
 const watcher=source.indexOf('watch([mode,selected,prompt,outputBudget]')
 assert.ok(declaration>=0,'mode state declaration must exist')
 assert.ok(watcher>=0,'mode watcher must exist')
 assert.ok(declaration<watcher,'mode must be initialized before the synchronous watcher')
})

test('model center includes the built-in local runtime workflow',()=>{
 assert.match(source,/api\/v1\/ollama/)
 assert.match(source,/registerOllamaModel/)
 assert.match(source,/startOllamaPull/)
})


test('download recovery gates new pulls until server state has been checked',()=>{
 assert.match(source,/api\/v1\/ollama\/pulls\/active/)
 assert.match(source,/!ollamaRecoveryChecked\.value/)
 assert.match(source,/ollamaPullJob\.value=result\.job;resumeOllamaPolling\(\)/)
})


test('all navigation routes have an actual workspace',()=>{
 for(const id of ['chat','compare','tasks','context','evolution','lab','history','models','skills','tools','overview','traces','resources','settings']){
  assert.ok(source.includes("v-if=\"tab==='"+id+"'\"")||source.includes("v-if=\"tab==='"+id+"'&&"), 'missing workspace '+id)
 }
 assert.match(source,/<McpRuntimePolicyPanel :busy="busy" :access="mcpRuntimeAccess"/)
 assert.match(source,/<ToolAuditOverview :busy="busy"/)
})


test('all planned routes and ten cognitive submodules are registered',()=>{
 const registry=readFileSync(new URL('../src/navigation.ts',import.meta.url),'utf8')
 const hub=readFileSync(new URL('../src/components/WorkspaceHub.vue',import.meta.url),'utf8')
 const section=registry.slice(registry.indexOf('export const navigation=['),registry.indexOf('export const navigationIcons'))
 const ids=[...section.matchAll(/id:'([^']+)'/g)].map(m=>m[1]);assert.equal(ids.length,18);assert.equal(new Set(ids).size,18)
 for(const id of ['dashboard','cognitive','experts','connectors','resources','settings'])assert.ok(source.includes("'"+id+"'"))
 for(const label of ['自我认知','目标管理','思维调度','元认知','自主反思','记忆演化','经验复用','自主学习','幻觉治理','资源优化'])assert.ok(registry.includes(label))
 assert.match(hub,/尚未接入业务服务/);assert.doesNotMatch(source,/<select\b/)
})
