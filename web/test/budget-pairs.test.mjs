import test from 'node:test'
import assert from 'node:assert/strict'
import {validateBudgetPairs} from '../src/budget-pairs.mjs'
test('preserves exact large token differences and rejects inconsistent evidence',()=>{
 const pairs=[{ordinal:1,outcome:'REGRESSION',baselineTokens:'9223372036854775807',candidateTokens:'0',tokenDelta:'-9223372036854775807',baselineLatencyMs:20,candidateLatencyMs:10},{ordinal:2,outcome:'UNVERIFIED',baselineTokens:null,candidateTokens:null,tokenDelta:null,baselineLatencyMs:null,candidateLatencyMs:null}]
 const report={planned:2,valid:1,baselinePass:1,candidatePass:0,knownTokens:1,regressions:1,diagnostics:{regressions:1,improvements:0,efficiency:{latencyPairs:1},pairs}}
 assert.equal(validateBudgetPairs(report),true)
 assert.equal(validateBudgetPairs({...report,knownTokens:2}),false)
 assert.equal(validateBudgetPairs({...report,diagnostics:{...report.diagnostics,pairs:[{...pairs[0],tokenDelta:'-9223372036854775808'},pairs[1]]}}),false)
 assert.equal(validateBudgetPairs({...report,diagnostics:{...report.diagnostics,pairs:[pairs[0],{...pairs[1],baselineLatencyMs:0,candidateLatencyMs:0}]}}),false)
 assert.equal(validateBudgetPairs({...report,diagnostics:{...report.diagnostics,pairs:[pairs[0],{...pairs[1],ordinal:1}]}}),false)
})
