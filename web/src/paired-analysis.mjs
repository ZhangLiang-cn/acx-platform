// Exact two-sided McNemar test on discordant pairs; no asymptotic approximation.
export function exactMcNemar(acxOnly,controlOnly){
 const n=acxOnly+controlOnly;if(!n)return 1
 const k=Math.min(acxOnly,controlOnly);let term=Math.pow(0.5,n),sum=term
 for(let i=1;i<=k;i++){term*= (n-i+1)/i;sum+=term}
 return Math.min(1,2*sum)
}
export function pairedStats(records){
 const groups=new Map()
 for(const r of records){if(r.id==null)continue;const k=String(r.id);if(!groups.has(k))groups.set(k,[]);groups.get(k).push(r)}
 let total=0,both=0,acxOnly=0,controlOnly=0,neither=0,excluded=0,acxCalls=0,controlCalls=0,acxTokens=0,controlTokens=0,knownPairs=0,knownCallPairs=0,mismatched=0
 for(const rows of groups.values()){
  const aa=rows.filter(r=>r.mode==='ACX'),bb=rows.filter(r=>r.mode==='RETRY_CONTROL')
  const a=aa[0],b=bb[0]
  if(aa.length!==1||bb.length!==1||a.error_code||b.error_code||typeof a.passed!=='boolean'||typeof b.passed!=='boolean'){excluded++;continue}
  // Reject pairs whose recorded experimental conditions disagree.
  if(['model_id','model_name','question','expected','max_output_tokens'].some(key=>(a[key]??null)!==(b[key]??null))){excluded++;mismatched++;continue}
  total++;
  if(Number.isSafeInteger(a.calls)&&a.calls>=1&&a.calls<=2&&b.calls===2){knownCallPairs++;acxCalls+=a.calls;controlCalls+=b.calls}
  if(Number.isSafeInteger(a.tokens)&&a.tokens>=0&&Number.isSafeInteger(b.tokens)&&b.tokens>=0&&Number.isSafeInteger(acxTokens+a.tokens)&&Number.isSafeInteger(controlTokens+b.tokens)){knownPairs++;acxTokens+=a.tokens;controlTokens+=b.tokens}
  if(a.passed&&b.passed)both++;else if(a.passed)acxOnly++;else if(b.passed)controlOnly++;else neither++
 }
 return {total,both,acxOnly,controlOnly,neither,excluded,mismatched,delta:total?100*(acxOnly-controlOnly)/total:null,acxCalls:knownCallPairs?acxCalls:null,controlCalls:knownCallPairs?controlCalls:null,knownCallPairs,knownPairs,acxTokens:knownPairs?acxTokens:null,controlTokens:knownPairs?controlTokens:null,tokenDelta:knownPairs?acxTokens-controlTokens:null,pValue:total?exactMcNemar(acxOnly,controlOnly):null}
}
