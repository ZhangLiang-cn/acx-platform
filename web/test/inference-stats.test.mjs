import test from 'node:test';
import assert from 'node:assert/strict';
import {summarizeInference,inferenceExecutionKind} from '../src/inference-stats.mjs';
const row=(tokens,latencyMs,content='answer',model='m')=>({request:{model},response:{tokens,latencyMs,content}});
test('empty history does not report invented measurements',()=>assert.deepEqual(summarizeInference([]),{total:0,output:0,models:0,deterministic:0,cacheHits:0,coalesced:0,knownTokens:0,tokens:null,freshRecordCount:0,freshKnownTokens:0,freshTokens:null,reuseRecordCount:0,reuseKnownTokens:0,reuseTokens:null,complete:0,reportedCallCount:0,reportedCalls:null,estimatedCallCount:0,knownCalls:0,calls:null,knownLatency:0,medianLatency:null}));
test('zero is known, null and invalid measurements are excluded',()=>{
 const s=summarizeInference([row(0,0),row(null,null,''),row(20,100),row(-1,-1),row(NaN,Infinity)]);
 assert.equal(s.tokens,20);assert.equal(s.knownTokens,2);assert.equal(s.knownLatency,2);assert.equal(s.medianLatency,50);assert.equal(s.output,4);
});
test('median is robust to outliers and counts distinct models',()=>{
 const s=summarizeInference([row(5,200,'x','a'),row(10,9999,'y','b'),row(3,100,' ','a')]);
 assert.equal(s.medianLatency,200);assert.equal(s.models,2);assert.equal(s.output,2);assert.equal(s.tokens,18);
});
test('unsafe token sums remain unknown',()=>assert.equal(summarizeInference([row(Number.MAX_SAFE_INTEGER,1),row(1,2)]).tokens,null));

test('normal finish and call counts are separate from text presence',()=>{
 const s=summarizeInference([{request:{model:'m',mode:'direct'},response:{content:'ok',finishReason:'stop'}},{request:{model:'m',mode:'enhanced'},response:{content:'partial',finishReason:'length',calls:2}},{request:{model:'m',mode:'enhanced'},response:{content:'x'}}]);
 assert.equal(s.output,3);assert.equal(s.complete,1);assert.equal(s.calls,3);assert.equal(s.knownCalls,2);
});

test('call fallback uses the corresponding request even when response objects are shared',()=>{
 const response={content:'ok',finishReason:'stop'};
 const s=summarizeInference([{request:{model:'m',mode:'direct'},response},{request:{model:'m',mode:'enhanced'},response}]);
 assert.equal(s.knownCalls,1);assert.equal(s.calls,1);
});

test('local arithmetic is counted separately from models',()=>{
 const local={request:{model:'acx-auto',mode:'enhanced'},response:{selectedModel:'decimal-calculator',outputBudgetStrategy:'DETERMINISTIC',tokens:0,calls:0,latencyMs:1,content:'3',finishReason:'stop'}};
 const s=summarizeInference([local,row(20,100)]);
 assert.equal(s.deterministic,1);assert.equal(s.models,1);assert.equal(s.tokens,20);assert.equal(s.calls,0);
});

test('reuse paths do not invent additional provider calls',()=>{
 const make=(extra)=>({request:{model:'m',mode:'direct'},response:{content:'ok',...extra}});
 const stats=summarizeInference([make({cacheHit:true,tokens:0}),make({coalesced:true,tokens:0}),make({tokens:12})]);
 assert.equal(stats.cacheHits,1);assert.equal(stats.coalesced,1);assert.equal(stats.calls,1);assert.equal(stats.knownCalls,3);assert.equal(stats.tokens,12);
});

test('unresolved routing placeholders and missing model IDs are not real models',()=>{
 const make=(model,selectedModel)=>({request:{model,mode:'enhanced'},response:{selectedModel,content:'answer'}});
 assert.equal(summarizeInference([make('acx-auto'),make(''),make(undefined),make('acx-auto','m'),make('m')]).models,1);
});

test('reported and inferred call counts remain distinguishable',()=>{
 const stats=summarizeInference([{request:{model:'m',mode:'direct'},response:{calls:2}},{request:{model:'m',mode:'direct'},response:{}},{request:{model:'m',mode:'enhanced'},response:{cacheHit:true}},{request:{model:'m',mode:'enhanced'},response:{}},{request:{model:'m',mode:'direct'},response:{calls:-1}}]);
 assert.equal(stats.reportedCallCount,1);assert.equal(stats.reportedCalls,2);assert.equal(stats.estimatedCallCount,2);assert.equal(stats.knownCalls,3);assert.equal(stats.calls,3);
});

test('token measurements separate fresh and reused records without inventing savings',()=>{
 const make=(response)=>({request:{model:'m',mode:'direct'},response});
 const stats=summarizeInference([make({tokens:20}),make({tokens:null}),make({cacheHit:true,tokens:0}),make({coalesced:true,tokens:20}),make({cacheHit:true,coalesced:true,tokens:null})]);
 assert.equal(stats.freshRecordCount,2);assert.equal(stats.freshKnownTokens,1);assert.equal(stats.freshTokens,20);
 assert.equal(stats.reuseRecordCount,3);assert.equal(stats.reuseKnownTokens,2);assert.equal(stats.reuseTokens,20);
 assert.equal(stats.tokens,40);
});

test('execution path classification is mutually exclusive',()=>{
 const responses=[{cacheHit:true,coalesced:true,outputBudgetStrategy:'DETERMINISTIC'},{coalesced:true,outputBudgetStrategy:'DETERMINISTIC'},{outputBudgetStrategy:'DETERMINISTIC'},{cacheHit:'true'},{}];
 assert.deepEqual(responses.map(inferenceExecutionKind),['CACHE','COALESCED','LOCAL','FRESH','FRESH']);
 const s=summarizeInference(responses.map(response=>({request:{model:'m'},response})));
 assert.equal(s.cacheHits,1);assert.equal(s.coalesced,1);assert.equal(s.deterministic,1);assert.equal(s.freshRecordCount,3);assert.equal(s.reuseRecordCount,2);
});

test('exact evidence and abstention are local decisions, not billable generation', () => {
 const rows=['SUPPORTED_EXACT','INSUFFICIENT_EVIDENCE'].map(evidenceStatus=>({
   request:{model:'test-local',mode:'enhanced'},
   response:{evidenceStatus,latencyMs:0,tokens:0,content:'证据处理结果',finishReason:'stop'}
 }))
 const summary=summarizeInference(rows)
 assert.equal(summary.deterministic,2)
 assert.equal(summary.models,0)
 assert.equal(summary.calls,0)
})
