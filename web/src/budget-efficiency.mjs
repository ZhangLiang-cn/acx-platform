export function validBudgetEfficiency(row){
 const e=row?.diagnostics?.efficiency
 const integer=n=>Number.isSafeInteger(n)&&n>=0
 const amount=n=>n===null||typeof n==='number'&&Number.isFinite(n)&&n>=0
 if(!e||!integer(row.planned)||!integer(row.valid)||!integer(row.knownTokens)||row.valid>row.planned||row.knownTokens>row.valid||!integer(row.baselinePass)||!integer(row.candidatePass)||row.baselinePass>row.valid||row.candidatePass>row.valid||!integer(e.latencyPairs)||e.latencyPairs>row.valid||!amount(e.baselineTokensPerSuccess)||!amount(e.candidateTokensPerSuccess))return false
 const complete=row.complete===true&&row.knownTokens===row.planned&&row.valid===row.planned
 if((!complete||row.baselinePass===0)!==(e.baselineTokensPerSuccess===null)||(!complete||row.candidatePass===0)!==(e.candidateTokensPerSuccess===null))return false
 const hasSavings=e.baselineTokensPerSuccess!==null&&e.baselineTokensPerSuccess>0&&e.candidateTokensPerSuccess!==null
 if(hasSavings){const expected=100*(1-e.candidateTokensPerSuccess/e.baselineTokensPerSuccess);return typeof e.unitSuccessSavingsPercent==='number'&&Number.isFinite(e.unitSuccessSavingsPercent)&&Math.abs(e.unitSuccessSavingsPercent-expected)<=1e-8*Math.max(1,Math.abs(expected))}
 return e.unitSuccessSavingsPercent===null
}
