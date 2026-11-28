import test from 'node:test'
import assert from 'node:assert/strict'
import {summarizeEvaluation} from '../src/evaluation-stats.mjs'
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
