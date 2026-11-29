import test from 'node:test'
import assert from 'node:assert/strict'
import {createPollGate,isActivePull} from '../src/ollama-poll.mjs'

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
