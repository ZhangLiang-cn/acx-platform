import test from 'node:test'
import assert from 'node:assert/strict'
import {canonicalTag,localRegistration,ollamaEndpoint} from '../src/ollama-registration.mjs'
test('implicit latest is matched without confusing a registry port or distinct tags',()=>{
 assert.equal(canonicalTag('registry:5000/ns/model'),'registry:5000/ns/model:latest')
 const m={id:'local',name:'Qwen',type:'LOCAL'}
 assert.equal(localRegistration([m],'qwen:latest'),m)
 assert.equal(localRegistration([m],'qwen:4b'),null)
 assert.equal(localRegistration([{...m,type:'CLOUD'}],'qwen'),null)
})
test('only the authorized local bundled endpoint can register',()=>{
 const endpoint={url:'http://ollama:11434/v1',type:'LOCAL'}
 assert.equal(ollamaEndpoint([endpoint]),endpoint)
 assert.equal(ollamaEndpoint([{...endpoint,type:'CLOUD'}]),null)
})
