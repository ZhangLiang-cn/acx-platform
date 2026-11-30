import test from 'node:test'
import assert from 'node:assert/strict'
import {validBudgetEfficiency} from '../src/budget-efficiency.mjs'
test('validates successful-task cost and rejects false savings with missing evidence',()=>{
 const e={latencyPairs:2,baselineTokensPerSuccess:200,candidateTokensPerSuccess:80,unitSuccessSavingsPercent:60}
 const row={planned:2,valid:2,knownTokens:2,baselinePass:1,candidatePass:2,complete:true,diagnostics:{efficiency:e}}
 assert.equal(validBudgetEfficiency(row),true)
 assert.equal(validBudgetEfficiency({...row,knownTokens:1}),false)
 assert.equal(validBudgetEfficiency({...row,diagnostics:{efficiency:{...e,unitSuccessSavingsPercent:90}}}),false)
 assert.equal(validBudgetEfficiency({...row,diagnostics:{efficiency:{...e,latencyPairs:3}}}),false)
 assert.equal(validBudgetEfficiency({...row,knownTokens:1,diagnostics:{efficiency:{...e,baselineTokensPerSuccess:null,candidateTokensPerSuccess:null,unitSuccessSavingsPercent:null}}}),true)
 assert.equal(validBudgetEfficiency({...row,diagnostics:{}}),false)
})
