import {isValidEvaluation} from './evaluation-stats.mjs'
// Exact two-sided McNemar test on discordant pairs; weights normalized around the binomial mode.
// Starting at 2^-n underflows for large samples even when the true p-value is substantial.
export function exactMcNemar(acxOnly,controlOnly){
 if(![acxOnly,controlOnly].every(v=>Number.isSafeInteger(v)&&v>=0)||!Number.isSafeInteger(acxOnly+controlOnly))throw new RangeError('Invalid discordant counts')
 const n=acxOnly+controlOnly;if(!n)return 1
 if(n>1000000)throw new RangeError('Exact McNemar sample exceeds the supported limit')
 const k=Math.min(acxOnly,controlOnly),mode=Math.floor(n/2)
 if(k===mode)return 1
 let weight=1,half=1,tail=0,halfCorrection=0,tailCorrection=0
 for(let i=mode;i>0;i--){
  weight*=i/(n-i+1)
  const halfTerm=weight-halfCorrection,halfNext=half+halfTerm
  halfCorrection=(halfNext-half)-halfTerm;half=halfNext
  if(i-1<=k){
   const tailTerm=weight-tailCorrection,tailNext=tail+tailTerm
   tailCorrection=(tailNext-tail)-tailTerm;tail=tailNext
  }
  if(weight===0)break
 }
 const total=2*half-(n%2===0?1:0)
 const probability=Math.min(1,Math.max(0,2*tail/total))
 return Number(probability.toPrecision(15))
}
export function pairedStats(records){
 const groups=new Map()
 let invalidRecords=0
 for(const r of records){if(!r||r.id==null||!['string','number'].includes(typeof r.id)||!String(r.id).trim()||(typeof r.id==='number'&&!Number.isSafeInteger(r.id))){invalidRecords++;continue;}const k=String(r.id);if(!groups.has(k))groups.set(k,[]);groups.get(k).push(r)}
 const latencyPairs=[]
 let total=0,both=0,acxOnly=0,controlOnly=0,neither=0,excluded=0,acxCalls=0,controlCalls=0,acxTokens=0,controlTokens=0,knownPairs=0,knownCallPairs=0,mismatched=0,tokenOverflow=false
 for(const rows of groups.values()){
  const aa=rows.filter(r=>r.mode==='ACX'),bb=rows.filter(r=>r.mode==='RETRY_CONTROL')
  const a=aa[0],b=bb[0]
  if(aa.length!==1||bb.length!==1||!isValidEvaluation(a)||!isValidEvaluation(b)){excluded++;continue}
  // Reject pairs whose recorded experimental conditions disagree.
  if(['model_id','model_name','question','expected','max_output_tokens','config_fingerprint','protocol_version'].some(key=>(a[key]??null)!==(b[key]??null))){excluded++;mismatched++;continue}
  total++;
  if([a.latency_ms,b.latency_ms].every(v=>Number.isSafeInteger(v)&&v>=0))latencyPairs.push(a.latency_ms-b.latency_ms);
  if(Number.isSafeInteger(a.calls)&&a.calls>=1&&a.calls<=2&&b.calls===2){knownCallPairs++;acxCalls+=a.calls;controlCalls+=b.calls}
  if(Number.isSafeInteger(a.tokens)&&a.tokens>=0&&Number.isSafeInteger(b.tokens)&&b.tokens>=0 ){knownPairs++;if(!tokenOverflow&&Number.isSafeInteger(acxTokens+a.tokens)&&Number.isSafeInteger(controlTokens+b.tokens)){acxTokens+=a.tokens;controlTokens+=b.tokens}else{tokenOverflow=true}}
  if(a.passed&&b.passed)both++;else if(a.passed)acxOnly++;else if(b.passed)controlOnly++;else neither++
 }
 const sorted=latencyPairs.sort((a,b)=>a-b),mid=Math.floor(sorted.length/2);
 const medianLatencyDeltaMs=sorted.length?(sorted.length%2?sorted[mid]:sorted[mid-1]/2+sorted[mid]/2):null;
 return {knownLatencyPairs:sorted.length,medianLatencyDeltaMs,total,both,acxOnly,controlOnly,neither,excluded,mismatched,invalidRecords,delta:total?100*(acxOnly-controlOnly)/total:null,acxCalls:knownCallPairs?acxCalls:null,controlCalls:knownCallPairs?controlCalls:null,knownCallPairs,knownPairs,acxTokens:knownPairs&&!tokenOverflow?acxTokens:null,controlTokens:knownPairs&&!tokenOverflow?controlTokens:null,tokenDelta:knownPairs&&!tokenOverflow?acxTokens-controlTokens:null,pValue:total?exactMcNemar(acxOnly,controlOnly):null}
}
