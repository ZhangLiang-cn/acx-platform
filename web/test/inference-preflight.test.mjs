import test from 'node:test';
import assert from 'node:assert/strict';
import {inferenceBudget,inferenceBlockReason} from '../src/inference-preflight.mjs';
const base={mode:'enhanced',adaptive:false,budget:512,review:false,escalate:false};
test('fixed budget',()=>assert.deepEqual(inferenceBudget(base),{perCall:512,calls:1,maxOutput:512,valid:true}));
test('adaptive review cap',()=>assert.deepEqual(inferenceBudget({...base,adaptive:true,review:true}),{perCall:0,calls:2,maxOutput:4096,valid:true}));
test('direct ignores enhancement flags',()=>assert.deepEqual(inferenceBudget({...base,mode:'direct',adaptive:true,review:true,escalate:true}),{perCall:512,calls:1,maxOutput:512,valid:true}));
test('invalid budget',()=>assert.equal(inferenceBudget({...base,budget:NaN}).valid,false));
const ready={connected:true,prompt:'task',budgetValid:true,registered:true};
test('valid request',()=>assert.equal(inferenceBlockReason(ready),''));
test('uncertain blocks',()=>assert.match(inferenceBlockReason({...ready,uncertain:true}),/未知/));
test('missing sharing consent',()=>assert.match(inferenceBlockReason({...ready,requiresSharing:true}),/授权/));
test('oversize prompt',()=>assert.match(inferenceBlockReason({...ready,prompt:'a'.repeat(16001)}),/超过/));
test('unregistered model',()=>assert.match(inferenceBlockReason({...ready,registered:false}),/注册/));
test('automatic route unavailable',()=>assert.match(inferenceBlockReason({...ready,automatic:true,routeBlocked:true}),/候选/));

test('unknown inference modes are rejected even with valid token budgets',()=>{for(const mode of ['unknown','',null,undefined]){const r=inferenceBudget({...base,mode});assert.equal(r.valid,false);assert.equal(r.maxOutput,null)}});
