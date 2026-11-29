import test from 'node:test'
import assert from 'node:assert/strict'
import {validInstalledRuntime,filterInstalledModels} from '../src/ollama-library.mjs'
const model=(name,size,family=null)=>({name,size,family,parameterSize:null,quantizationLevel:null,modifiedAt:null})
const data=models=>({available:true,version:null,message:null,models})
test('library validation distinguishes empty, malformed and unavailable results',()=>{
 assert.equal(validInstalledRuntime(data([])),true)
 assert.equal(validInstalledRuntime(data([model('a',0)])),true)
 assert.equal(validInstalledRuntime({...data([]),available:false}),true)
 for(const value of [data([null]),data([model('a',-1)]),data([model('a',2**53)]),data([model('a',1),model('a',2)]),{...data([model('a',1)]),available:false},{}])assert.equal(validInstalledRuntime(value),false)
})
test('search and deterministic size sort do not mutate source list',()=>{
 const rows=[model('z',1,'Qwen'),model('b',5,'qwen'),model('a',5,'Other')]
 assert.deepEqual(filterInstalledModels(rows,' QWEN ','SIZE_DESC').map(m=>m.name),['b','z'])
 assert.deepEqual(filterInstalledModels(rows,'','SIZE_DESC').map(m=>m.name),['a','b','z'])
 assert.deepEqual(filterInstalledModels(rows,'','SIZE_ASC').map(m=>m.name),['z','a','b'])
 assert.deepEqual(filterInstalledModels(rows,'missing','NAME'),[])
 assert.deepEqual(rows.map(m=>m.name),['z','b','a'])
})
