import test from 'node:test'
import assert from 'node:assert/strict'
import {validRepeatRecommendation} from '../src/budget-repeat-validation.mjs'
test('checks exhaustive exclusion counts and recalculates robust Pareto membership',()=>{
 const base={policyId:'a',batches:2,eligibleBatches:2,worstPass:10,worstMeanTokens:80,comparable:true,exclusions:{incomplete:0,missingUsage:0,regression:0,noSuccess:0,invalidMetrics:0}}
 const worse={...base,policyId:'b',worstMeanTokens:90}
 const rejected={...base,policyId:'c',eligibleBatches:1,comparable:false,exclusions:{...base.exclusions,missingUsage:1}}
 const data={truncated:false,candidates:Array(5).fill({}),pareto:[],repeatSummaries:[base,worse,rejected],repeatPareto:[base]}
 assert.equal(validRepeatRecommendation(data,10),true)
 assert.equal(validRepeatRecommendation({...data,repeatPareto:[worse]},10),false)
 assert.equal(validRepeatRecommendation({...data,repeatPareto:[]},10),false)
 assert.equal(validRepeatRecommendation({...data,repeatSummaries:[base,worse,{...rejected,exclusions:base.exclusions}]},10),false)
 assert.equal(validRepeatRecommendation({...data,truncated:true},10),false)
 assert.equal(validRepeatRecommendation({...data,candidates:[]},10),false)
})
