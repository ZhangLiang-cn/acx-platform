import test from 'node:test'
import assert from 'node:assert/strict'
import {validTaskAttempts} from '../src/task-attempt-validation.mjs'
test('legacy gaps allowed but duplicate attempts and false reserved usage are rejected',()=>{
 const a={step_no:1,attempt_no:2,state:'RESERVED',tokens:null,completion_tokens:null,latency_ms:null,started_at:'2026-11-29T00:00:00Z',finished_at:null}
 assert.equal(validTaskAttempts([a],3,2),true)
 assert.equal(validTaskAttempts([{...a,dispatched_at:a.started_at}],3,2),true)
 assert.equal(validTaskAttempts([{...a,dispatched_at:'invalid'}],3,2),false)
 assert.equal(validTaskAttempts([a,a],3,2),false)
 assert.equal(validTaskAttempts([{...a,tokens:0}],3,2),false)
 assert.equal(validTaskAttempts([{...a,state:'UNKNOWN'}],3,2),false)
 assert.equal(validTaskAttempts([{...a,state:'UNKNOWN',finished_at:a.started_at}],3,2),true)
 assert.equal(validTaskAttempts([a],1,2),false)
})
