import test from 'node:test'
import assert from 'node:assert/strict'
import {createPollGate,isActivePull,validPullView,layerProgress,validPullHistory,summarizePullHistory} from '../src/ollama-poll.mjs'

test('single flight rejects overlapping queries and permits the next query',()=>{
 const gate=createPollGate(), first=gate.begin()
 assert.notEqual(first,null)
 assert.equal(gate.begin(),null)
 gate.end(first)
 assert.notEqual(gate.begin(),null)
})
test('invalidating a session prevents stale results and stale cleanup',()=>{
 const gate=createPollGate(), old=gate.begin()
 gate.invalidate()
 const fresh=gate.begin()
 assert.notEqual(fresh,old)
 assert.equal(gate.isCurrent(old),false)
 assert.equal(gate.isCurrent(fresh),true)
 gate.end(old)
 assert.equal(gate.begin(),null)
 gate.end(fresh)
 assert.notEqual(gate.begin(),null)
})
test('only active jobs can resume polling',()=>{
 for(const state of ['QUEUED','PULLING'])assert.equal(isActivePull(state),true)
 for(const state of ['SUCCEEDED','FAILED',undefined,null])assert.equal(isActivePull(state),false)
})


test('progress is current-layer only, never terminal or unknown',()=>{
 const job={id:'x',model:'qwen:4b',state:'PULLING',stage:'下载',completed:999,total:1000,error:null,updatedAt:'2026-11-29T00:00:00Z'}
 assert.equal(layerProgress(job),99)
 assert.equal(layerProgress({...job,completed:0,total:0}),null)
 assert.equal(layerProgress({...job,state:'SUCCEEDED'}),null)
 for(const value of [null,{...job,completed:1001},{...job,total:2**53},{...job,state:'INVALID'},{...job,updatedAt:'bad'}])assert.equal(validPullView(value),false)
})

test('history supports uncertain terminal outcomes and rejects duplicate ids',()=>{
 const row={id:'x',model:'m:latest',state:'INTERRUPTED',stage:'待核实',completed:0,total:0,error:null,updatedAt:'2026-11-29T00:00:00Z'}
 assert.equal(validPullHistory([row]),true)
 assert.equal(validPullHistory([row,row]),false)
 assert.equal(layerProgress(row),null)
 assert.equal(isActivePull(row.state),false)
})

test('download summary keeps unverified outcomes separate from confirmed failure',()=>{
 assert.deepEqual(summarizePullHistory(['QUEUED','PULLING','SUCCEEDED','FAILED','INTERRUPTED'].map(state=>({state}))),{total:5,active:2,succeeded:1,failed:1,uncertain:1})
 assert.deepEqual(summarizePullHistory([]),{total:0,active:0,succeeded:0,failed:0,uncertain:0})
})
