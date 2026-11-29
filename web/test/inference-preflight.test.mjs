import test from 'node:test';
import assert from 'node:assert/strict';
import {inferenceBudget,inferenceBlockReason,outputBudgetUsage} from '../src/inference-preflight.mjs';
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

test('reported generation budget across two calls',()=>assert.deepEqual(outputBudgetUsage(512,2,256),{limit:1024,used:256,percent:25,overLimit:false}));
test('unknown usage is not free',()=>assert.deepEqual(outputBudgetUsage(512,1,null),{limit:512,used:null,percent:null,overLimit:false}));
test('reported zero is distinct from unknown',()=>assert.equal(outputBudgetUsage(512,1,0).percent,0));
test('above cap is flagged rather than clamped',()=>assert.equal(outputBudgetUsage(512,1,768).overLimit,true));
test('invalid and overflowing caps are rejected',()=>{assert.equal(outputBudgetUsage(0,1,10),null);assert.equal(outputBudgetUsage(Number.MAX_SAFE_INTEGER,2,10),null)});

test('enhanced review and escalation cannot be combined',()=>{
 const result=inferenceBudget({...base,review:true,escalate:true});
 assert.equal(result.valid,false);assert.equal(result.maxOutput,null);
});
test('non-boolean adaptive flag does not activate automatic allocation',()=>{
 assert.equal(inferenceBudget({...base,adaptive:'false'}).perCall,512);
});


test('individual budget checks do not hide excess within combined budget',async()=>{
 const {attemptBudgetStatus}=await import('../src/inference-preflight.mjs');
 assert.equal(attemptBudgetStatus(512,600),'EXCEEDED');
 assert.equal(attemptBudgetStatus(512,512),'WITHIN');
 assert.equal(attemptBudgetStatus(512,null),'UNKNOWN');
 assert.equal(attemptBudgetStatus(null,600),null);
})
