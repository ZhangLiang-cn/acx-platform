// Aggregate only known measurements; zero is valid, missing is not zero.
export function summarizeInference(rows){
 const responses=rows.map(r=>r.response);
 const tokens=responses.map(r=>r.tokens).filter(v=>Number.isSafeInteger(v)&&v>=0);
 const sum=tokens.reduce((a,b)=>a+b,0);
 const times=responses.map(r=>r.latencyMs).filter(v=>Number.isFinite(v)&&v>=0).sort((a,b)=>a-b);
 const mid=Math.floor(times.length/2);
 return {total:rows.length,output:responses.filter(r=>typeof r.content==='string'&&r.content.trim()).length,
 models:new Set(rows.map(r=>r.response.selectedModel||r.request.model)).size,
 knownTokens:tokens.length,tokens:tokens.length&&Number.isSafeInteger(sum)?sum:null,
 knownLatency:times.length,medianLatency:times.length?(times.length%2?times[mid]:times[mid-1]/2+times[mid]/2):null};
}
