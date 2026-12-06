// Unicode whitespace, format and control characters alone are not visible output.
export function hasVisibleOutput(value){
 return typeof value==='string'&&/[^\p{White_Space}\p{Cf}\p{Cc}]/u.test(value)
}
// Mutually exclusive paths: reuse takes precedence over execution strategy.
export function inferenceExecutionKind(r){
 return r.cacheHit===true?'CACHE':r.coalesced===true?'COALESCED':(r.outputBudgetStrategy==='DETERMINISTIC'||r.evidenceStatus==='SUPPORTED_EXACT'||r.evidenceStatus==='INSUFFICIENT_EVIDENCE')?'LOCAL':'FRESH';
}
// Aggregate only known measurements; zero is valid, missing is not zero.
export function summarizeInference(rows){
 const responses=rows.map(r=>r.response);
 const deterministic=responses.filter(r=>inferenceExecutionKind(r)==='LOCAL').length;
 const cacheHits=responses.filter(r=>inferenceExecutionKind(r)==='CACHE').length;
 const coalesced=responses.filter(r=>inferenceExecutionKind(r)==='COALESCED').length;
 const tokens=responses.map(r=>r.tokens).filter(v=>Number.isSafeInteger(v)&&v>=0);
 const sum=tokens.reduce((a,b)=>a+b,0);
 const reused=r=>['CACHE','COALESCED'].includes(inferenceExecutionKind(r));
 const freshResponses=responses.filter(r=>!reused(r));
 const reusedResponses=responses.filter(reused);
 const validTokens=r=>Number.isSafeInteger(r.tokens)&&r.tokens>=0;
 const freshTokens=freshResponses.filter(validTokens).map(r=>r.tokens);
 const reuseTokens=reusedResponses.filter(validTokens).map(r=>r.tokens);
 const safeTotal=values=>{const total=values.reduce((a,b)=>a+b,0);return values.length&&Number.isSafeInteger(total)?total:null;};

 const times=responses.map(r=>r.latencyMs).filter(v=>Number.isFinite(v)&&v>=0).sort((a,b)=>a-b);
 const mid=Math.floor(times.length/2);
 const calls=rows.map(({request,response})=>response.calls??(response.cacheHit===true||response.coalesced===true||inferenceExecutionKind(response)==='LOCAL'?0:request.mode==='direct'?1:null)).filter(v=>Number.isSafeInteger(v)&&v>=0);
 const reportedCalls=responses.map(r=>r.calls).filter(v=>Number.isSafeInteger(v)&&v>=0);
 const reportedCallSum=reportedCalls.reduce((a,b)=>a+b,0);
 const callSum=calls.reduce((a,b)=>a+b,0);
 const complete=responses.filter(r=>hasVisibleOutput(r.content)&&r.finishReason==='stop').length;
 return {total:rows.length,output:responses.filter(r=>hasVisibleOutput(r.content)).length,
 models:new Set(rows.filter(r=>inferenceExecutionKind(r.response)!=='LOCAL').map(r=>r.response.selectedModel||r.request.model).filter(id=>typeof id==='string'&&id.trim()&&id!=='acx-auto')).size,
 deterministic,cacheHits,coalesced,
 knownTokens:tokens.length,tokens:tokens.length&&Number.isSafeInteger(sum)?sum:null,
 freshRecordCount:freshResponses.length,freshKnownTokens:freshTokens.length,freshTokens:safeTotal(freshTokens),reuseRecordCount:reusedResponses.length,reuseKnownTokens:reuseTokens.length,reuseTokens:safeTotal(reuseTokens),
 complete,reportedCallCount:reportedCalls.length,reportedCalls:reportedCalls.length&&Number.isSafeInteger(reportedCallSum)?reportedCallSum:null,estimatedCallCount:calls.length-reportedCalls.length,knownCalls:calls.length,calls:calls.length&&Number.isSafeInteger(callSum)?callSum:null,
 knownLatency:times.length,medianLatency:times.length?(times.length%2?times[mid]:times[mid-1]/2+times[mid]/2):null};
}
