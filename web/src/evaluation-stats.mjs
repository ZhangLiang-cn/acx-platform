// Structured outcomes take precedence only when consistent with the recorded result.
export function isValidEvaluation(r){
 if(!r||r.error_code||r.errorCode||typeof r.passed!=='boolean')return false;
 if(r.outcome==null||r.outcome==='')return true;
 return r.outcome===(r.passed?'PASSED':'ANSWER_MISMATCH');
}
// Aggregate independently known resource values; never turn missing usage into zero.
export function summarizeEvaluation(rows){
 const valid=rows.filter(isValidEvaluation)
 const passed=valid.filter(r=>r.passed).length
 const known=rows.filter(r=>Number.isSafeInteger(r.tokens)&&r.tokens>=0)
 const callRows=rows.filter(r=>Number.isSafeInteger(r.calls)&&r.calls>=0&&r.calls<=2)
 const latencyRows=rows.filter(r=>Number.isSafeInteger(r.latency_ms)&&r.latency_ms>=0)
 const latencySum=latencyRows.reduce((a,r)=>a+r.latency_ms,0)
 const latency=latencyRows.length&&Number.isSafeInteger(latencySum)?latencySum:null
 const tokenSum=known.reduce((a,r)=>a+r.tokens,0)
 const tokens=known.length&&Number.isSafeInteger(tokenSum)?tokenSum:null
 return {n:rows.length,valid:valid.length,passed,errors:rows.length-valid.length,
  blocked:rows.filter(r=>(r.outcome==='REQUEST_REJECTED'||(!r.outcome&&(r.error_code||r.errorCode)))&&r.calls===0).length,
  rate:valid.length?Math.round(100*passed/valid.length):null,
  endToEndRate:rows.length?Math.round(100*passed/rows.length):null,
  calls:callRows.length?callRows.reduce((a,r)=>a+r.calls,0):null,
  knownCalls:callRows.length,tokens,known:known.length,latency,knownLatency:latencyRows.length,
  perSuccess:rows.length&&known.length===rows.length&&passed&&tokens!==null?Math.round(tokens/passed):null}
}

export function compareEvaluationRun(rows){
 const acx=rows.filter(r=>r?.mode==='ACX'),control=rows.filter(r=>r?.mode==='RETRY_CONTROL');
 const a=acx[0],b=control[0];
 if(acx.length!==1||control.length!==1||!isValidEvaluation(a)||!isValidEvaluation(b))return null;
 const diff=(x,y)=>Number.isSafeInteger(x)&&Number.isSafeInteger(y)&&x>=0&&y>=0?x-y:null;
 return {sameOutcome:a.passed===b.passed,delta:diff(a.tokens,b.tokens),calls:Number.isSafeInteger(a.calls)&&a.calls>=1&&a.calls<=2&&b.calls===2?a.calls-b.calls:null,latency:diff(a.latencyMs,b.latencyMs)};
}
