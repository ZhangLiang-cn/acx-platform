// Aggregate only known measurements; zero is valid, missing is not zero.
export function summarizeInference(rows){
 const responses=rows.map(r=>r.response);
 const deterministic=responses.filter(r=>r.outputBudgetStrategy==='DETERMINISTIC').length;
 const cacheHits=responses.filter(r=>r.cacheHit===true).length;
 const coalesced=responses.filter(r=>r.coalesced===true&&r.cacheHit!==true).length;
 const tokens=responses.map(r=>r.tokens).filter(v=>Number.isSafeInteger(v)&&v>=0);
 const sum=tokens.reduce((a,b)=>a+b,0);
 const times=responses.map(r=>r.latencyMs).filter(v=>Number.isFinite(v)&&v>=0).sort((a,b)=>a-b);
 const mid=Math.floor(times.length/2);
 const calls=rows.map(({request,response})=>response.calls??(response.cacheHit===true||response.coalesced===true||response.outputBudgetStrategy==='DETERMINISTIC'?0:request.mode==='direct'?1:null)).filter(v=>Number.isSafeInteger(v)&&v>=0);
 const callSum=calls.reduce((a,b)=>a+b,0);
 const complete=responses.filter(r=>typeof r.content==='string'&&r.content.trim()&&r.finishReason==='stop').length;
 return {total:rows.length,output:responses.filter(r=>typeof r.content==='string'&&r.content.trim()).length,
 models:new Set(rows.filter(r=>r.response.outputBudgetStrategy!=='DETERMINISTIC').map(r=>r.response.selectedModel||r.request.model)).size,
 deterministic,cacheHits,coalesced,
 knownTokens:tokens.length,tokens:tokens.length&&Number.isSafeInteger(sum)?sum:null,
 complete,knownCalls:calls.length,calls:calls.length&&Number.isSafeInteger(callSum)?callSum:null,
 knownLatency:times.length,medianLatency:times.length?(times.length%2?times[mid]:times[mid-1]/2+times[mid]/2):null};
}
