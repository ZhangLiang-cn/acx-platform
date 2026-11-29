const outcomes=['BOTH_PASS','BOTH_FAIL','IMPROVEMENT','REGRESSION','UNVERIFIED']
const amount=x=>typeof x==='string'&&/^(0|[1-9]\d{0,18})$/.test(x)&&BigInt(x)<=9223372036854775807n
const duration=x=>Number.isSafeInteger(x)&&x>=0
export function validateBudgetPairs(report){
 const pairs=report?.diagnostics?.pairs
 if(!Number.isSafeInteger(report?.planned)||report.planned<1||report.planned>10||!Array.isArray(pairs)||pairs.length!==report.planned)return false
 const counts={BOTH_PASS:0,BOTH_FAIL:0,IMPROVEMENT:0,REGRESSION:0,UNVERIFIED:0}
 let tokens=0,latencies=0
 for(let i=0;i<pairs.length;i++){
  const p=pairs[i]
  if(!p||p.ordinal!==i+1||!outcomes.includes(p.outcome))return false
  counts[p.outcome]++
  const emptyTokens=p.baselineTokens===null&&p.candidateTokens===null&&p.tokenDelta===null
  const emptyLatency=p.baselineLatencyMs===null&&p.candidateLatencyMs===null
  if(p.outcome==='UNVERIFIED'&&(!emptyTokens||!emptyLatency))return false
  if(!emptyTokens){if(!amount(p.baselineTokens)||!amount(p.candidateTokens)||p.tokenDelta!==(BigInt(p.candidateTokens)-BigInt(p.baselineTokens)).toString())return false;tokens++}
  if(!emptyLatency){if(!duration(p.baselineLatencyMs)||!duration(p.candidateLatencyMs))return false;latencies++}
 }
 return pairs.length-counts.UNVERIFIED===report.valid&&counts.BOTH_PASS+counts.REGRESSION===report.baselinePass&&counts.BOTH_PASS+counts.IMPROVEMENT===report.candidatePass&&counts.REGRESSION===report.regressions&&counts.REGRESSION===report.diagnostics.regressions&&counts.IMPROVEMENT===report.diagnostics.improvements&&tokens===report.knownTokens&&latencies===report.diagnostics.efficiency?.latencyPairs
}
