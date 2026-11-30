export function validRoutePrice(p,currency){return ['CNY','USD'].includes(currency)&&p!=null&&p.currency===currency&&[p.inputRate,p.outputRate].every(v=>typeof v==='number'&&Number.isFinite(v)&&v>=0&&v<=1000000);}
// Illustrative scenario only: never a provider invoice or server routing estimate.
export function estimateRouteCost(price,currency,inputTokens,outputTokens){
 if(!validRoutePrice(price,currency)||![inputTokens,outputTokens].every(v=>Number.isSafeInteger(v)&&v>=0&&v<=1000000))return null;
 return (price.inputRate*inputTokens+price.outputRate*outputTokens)/1000000;
}
// Client-side preliminary eligibility only; the server remains authoritative.
export function routePreflight(models, profiles, prices, capabilities, strategy, currency, now=Date.now()) {

 const validCapability=c=>['LIGHT','STANDARD','ADVANCED'].includes(c?.tier);
 const health=healthStates(profiles,now);
 const candidates=[],decisions=[],excluded={health:0,local:0,price:0,capability:0};
 if(!['LOCAL_FIRST','LOCAL_ONLY','LOW_LATENCY','LOW_COST','CAPABILITY'].includes(strategy))return {candidates,excluded,decisions,invalidStrategy:true};
 const seen=new Set();
 for(const m of Array.isArray(models)?models:[]){
  if(!m||typeof m.id!=='string'||!m.id.trim()||seen.has(m.id))continue;
  seen.add(m.id);
  if(health.get(m.id)!=='RESPONDED'){excluded.health++;decisions.push({modelId:m.id,modelType:m.type,eligible:false,reason:'health',health:health.get(m.id)??'UNTESTED'});continue}
  if(strategy==='LOCAL_ONLY'&&m.type!=='LOCAL'){excluded.local++;decisions.push({modelId:m.id,modelType:m.type,eligible:false,reason:'local',health:health.get(m.id)??'UNTESTED'});continue}
  if(strategy==='LOW_COST'&&(!Object.hasOwn(prices??{},m.id)||!validRoutePrice(prices[m.id],currency))){excluded.price++;decisions.push({modelId:m.id,modelType:m.type,eligible:false,reason:'price',priceIssue:!['CNY','USD'].includes(currency)?'UNSUPPORTED_CURRENCY':!Object.hasOwn(prices??{},m.id)||prices[m.id]==null?'MISSING_PRICE':prices[m.id].currency!==currency?'CURRENCY_MISMATCH':'INVALID_RATE',health:health.get(m.id)??'UNTESTED'});continue}
  if(strategy==='CAPABILITY'&&(!Object.hasOwn(capabilities??{},m.id)||!validCapability(capabilities[m.id]))){excluded.capability++;decisions.push({modelId:m.id,modelType:m.type,eligible:false,reason:'capability',health:health.get(m.id)??'UNTESTED'});continue}
  candidates.push(m);
  decisions.push({modelId:m.id,modelType:m.type,eligible:true,reason:null,health:'RESPONDED'});
 }
 return {candidates,excluded,decisions};
}

// Shared snapshot semantics for both the routing gate and console indicators.
export function healthStates(profiles,now=Date.now()){
 const states=new Map();
 for(const p of Array.isArray(profiles)?profiles:[]){
  if(!p||typeof p.modelId!=='string'||!p.modelId.trim())continue;
  if(states.has(p.modelId)){states.set(p.modelId,'STALE');continue}
  const time=typeof p.testedAt==='string'?Date.parse(p.testedAt):NaN;
  const fresh=Number.isFinite(time)&&time<=now&&now-time<86400000;
  const validLatency=typeof p.latencyMs==='number'&&Number.isFinite(p.latencyMs)&&p.latencyMs>=0;
  states.set(p.modelId,p.state==='COOLDOWN'?'COOLDOWN':p.state==='RESPONDED'?(fresh&&validLatency?'RESPONDED':'STALE'):p.state==='FAILED'?(fresh?'FAILED':'STALE'):p.state==='STALE'?'STALE':p.state==='UNTESTED'?'UNTESTED':'STALE');
 }
 return states;
}

// Presentation order only; eligibility and the final provider choice remain separate.
export function sortRouteDecisions(decisions,profiles,strategy,now=Date.now()){
 const health=healthStates(profiles,now);
 const latency=new Map((Array.isArray(profiles)?profiles:[]).filter(p=>p&&health.get(p.modelId)==='RESPONDED').map(p=>[p.modelId,p.latencyMs]));
 return [...decisions].sort((a,b)=>{
  if(a.eligible!==b.eligible)return a.eligible?-1:1;
  if(a.eligible&&strategy==='LOCAL_FIRST'){
   // Only apply local preference when both records carry explicit deployment types.
   // Partial snapshots must not silently turn LOCAL_FIRST into LOW_LATENCY.
   if(a.modelType&&b.modelType&&(a.modelType==='LOCAL')!==(b.modelType==='LOCAL'))return a.modelType==='LOCAL'?-1:1;
   if(!a.modelType||!b.modelType)return String(a.modelId??'').localeCompare(String(b.modelId??''),'zh-CN');
  }
  if(a.eligible&&['LOW_LATENCY','LOCAL_FIRST','LOCAL_ONLY'].includes(strategy)){
   const x=latency.get(a.modelId)??Infinity,y=latency.get(b.modelId)??Infinity;
   if(x!==y)return x<y?-1:1;
  }
  return String(a.modelId??'').localeCompare(String(b.modelId??''),'zh-CN');
 });
}
