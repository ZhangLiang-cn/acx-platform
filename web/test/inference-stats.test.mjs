import test from 'node:test';
import assert from 'node:assert/strict';
import {summarizeInference} from '../src/inference-stats.mjs';
const row=(tokens,latencyMs,content='answer',model='m')=>({request:{model},response:{tokens,latencyMs,content}});
test('empty history does not report invented measurements',()=>assert.deepEqual(summarizeInference([]),{total:0,output:0,models:0,knownTokens:0,tokens:null,knownLatency:0,medianLatency:null}));
test('zero is known, null and invalid measurements are excluded',()=>{
 const s=summarizeInference([row(0,0),row(null,null,''),row(20,100),row(-1,-1),row(NaN,Infinity)]);
 assert.equal(s.tokens,20);assert.equal(s.knownTokens,2);assert.equal(s.knownLatency,2);assert.equal(s.medianLatency,50);assert.equal(s.output,4);
});
test('median is robust to outliers and counts distinct models',()=>{
 const s=summarizeInference([row(5,200,'x','a'),row(10,9999,'y','b'),row(3,100,' ','a')]);
 assert.equal(s.medianLatency,200);assert.equal(s.models,2);assert.equal(s.output,2);assert.equal(s.tokens,18);
});
test('unsafe token sums remain unknown',()=>assert.equal(summarizeInference([row(Number.MAX_SAFE_INTEGER,1),row(1,2)]).tokens,null));
