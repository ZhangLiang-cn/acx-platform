// Aggregate independently known resource values; never turn missing usage into zero.
export function summarizeEvaluation(rows){
 const valid=rows.filter(r=>!r.error_code&&typeof r.passed==='boolean')
 const passed=valid.filter(r=>r.passed).length
 const known=rows.filter(r=>Number.isSafeInteger(r.tokens)&&r.tokens>=0)
 const callRows=rows.filter(r=>Number.isSafeInteger(r.calls)&&r.calls>=0&&r.calls<=2)
 const latencyRows=rows.filter(r=>Number.isSafeInteger(r.latency_ms)&&r.latency_ms>=0)
 const latencySum=latencyRows.reduce((a,r)=>a+r.latency_ms,0)
 const latency=latencyRows.length&&Number.isSafeInteger(latencySum)?latencySum:null
 const tokenSum=known.reduce((a,r)=>a+r.tokens,0)
 const tokens=known.length&&Number.isSafeInteger(tokenSum)?tokenSum:null
 return {n:rows.length,valid:valid.length,passed,errors:rows.length-valid.length,
  blocked:rows.filter(r=>r.error_code&&r.calls===0).length,
  rate:valid.length?Math.round(100*passed/valid.length):null,
  endToEndRate:rows.length?Math.round(100*passed/rows.length):null,
  calls:callRows.length?callRows.reduce((a,r)=>a+r.calls,0):null,
  knownCalls:callRows.length,tokens,known:known.length,latency,knownLatency:latencyRows.length,
  perSuccess:rows.length&&known.length===rows.length&&passed&&tokens!==null?Math.round(tokens/passed):null}
}
