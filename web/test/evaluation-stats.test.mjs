import test from 'node:test'
import assert from 'node:assert/strict'
import {summarizeEvaluation,compareEvaluationRun} from '../src/evaluation-stats.mjs'
test('empty history retains unknown resource values',()=>{
 const s=summarizeEvaluation([])
 assert.equal(s.calls,null);assert.equal(s.tokens,null);assert.equal(s.rate,null)
})
test('blocked requests retain zero usage and do not enter valid pass rates',()=>{
 const s=summarizeEvaluation([{passed:true,calls:1,tokens:20},{passed:false,calls:0,tokens:0,error_code:'blocked'},{passed:false,calls:2,tokens:null}])
 assert.equal(s.blocked,1);assert.equal(s.valid,2);assert.equal(s.rate,50);assert.equal(s.calls,3);assert.equal(s.tokens,20);assert.equal(s.perSuccess,null)
})
test('invalid numeric values and outcome metadata are not accepted',()=>{
 const s=summarizeEvaluation([{passed:'true',calls:-1,tokens:-1},{passed:true,calls:3,tokens:1.5}])
 assert.equal(s.valid,1);assert.equal(s.calls,null);assert.equal(s.tokens,null)
})
test('overflowed total remains unknown',()=>{
 const s=summarizeEvaluation([{passed:true,calls:1,tokens:Number.MAX_SAFE_INTEGER},{passed:true,calls:1,tokens:1}])
 assert.equal(s.tokens,null);assert.equal(s.perSuccess,null)
})

test('end-to-end success includes unsuccessful and blocked records',()=>{
 const s=summarizeEvaluation([{passed:true,calls:1,tokens:20},{passed:false,calls:0,tokens:0,error_code:'blocked'},{passed:false,calls:2,tokens:null}]);
 assert.equal(s.rate,50);assert.equal(s.endToEndRate,33);
 assert.equal(summarizeEvaluation([]).endToEndRate,null);
 assert.equal(summarizeEvaluation([{error_code:'timeout'}]).endToEndRate,0);
});

test('latency coverage excludes invalid measurements and preserves measured zero',()=>{
 const s=summarizeEvaluation([{latency_ms:0},{latency_ms:350},{latency_ms:null},{latency_ms:-1},{latency_ms:1.5},{latency_ms:'12'},{latency_ms:Infinity}]);
 assert.equal(s.latency,350);assert.equal(s.knownLatency,2);
 assert.equal(summarizeEvaluation([{latency_ms:0}]).latency,0);
 assert.equal(summarizeEvaluation([]).latency,null);
 assert.equal(summarizeEvaluation([{latency_ms:NaN}]).knownLatency,0);
});
test('overflowing latency totals remain unknown while coverage is retained',()=>{
 const s=summarizeEvaluation([{latency_ms:Number.MAX_SAFE_INTEGER},{latency_ms:1}]);
 assert.equal(s.latency,null);assert.equal(s.knownLatency,2);
});

test('single run comparison preserves valid signed resource differences',()=>{
 const a={mode:'ACX',passed:true,calls:1,tokens:40,latencyMs:500},b={mode:'RETRY_CONTROL',passed:true,calls:2,tokens:70,latencyMs:700};
 assert.deepEqual(compareEvaluationRun([a,b]),{sameOutcome:true,delta:-30,calls:-1,latency:-200});
 assert.deepEqual(compareEvaluationRun([{...a,tokens:null,calls:0,latencyMs:-1},b]),{sameOutcome:true,delta:null,calls:null,latency:null});
 assert.equal(compareEvaluationRun([a,a,b]),null);
 assert.equal(compareEvaluationRun([a]),null);
 assert.equal(compareEvaluationRun([{...a,errorCode:'timeout'},b]),null);
 assert.equal(compareEvaluationRun([{...a,passed:'true'},b]),null);
});

test('structured outcomes must agree with result flags and exclude failures',()=>{
 const rows=[{passed:true,outcome:'PASSED'},{passed:false,outcome:'ANSWER_MISMATCH'},{passed:true,outcome:'INVALID_ENCODING'},{passed:true,outcome:'ANSWER_MISMATCH'},{passed:false,outcome:'REQUEST_REJECTED',calls:0},{passed:true,outcome:'UNKNOWN'},{passed:true,outcome:null}];
 const s=summarizeEvaluation(rows);assert.equal(s.valid,3);assert.equal(s.passed,2);assert.equal(s.errors,4);assert.equal(s.blocked,1);
 const a={mode:'ACX',passed:true,outcome:'PASSED'},b={mode:'RETRY_CONTROL',passed:true,outcome:'PASSED'};
 assert.notEqual(compareEvaluationRun([a,b]),null);assert.equal(compareEvaluationRun([{...a,outcome:'INVALID_ENCODING'},b]),null);
});
