// Client-side preliminary eligibility only; the server remains authoritative.
export function routePreflight(models, profiles, prices, capabilities, strategy, currency, now=Date.now()) {
 const validPrice=p=>p?.currency===currency&&[p.inputRate,p.outputRate].every(v=>typeof v==='number'&&Number.isFinite(v)&&v>=0&&v<=1000000);
 const validCapability=c=>['LIGHT','STANDARD','ADVANCED'].includes(c?.tier);
 const health=new Map();
 for(const p of profiles){
  if(health.has(p.modelId)){health.set(p.modelId,false);continue}
  const time=typeof p.testedAt==='string'?Date.parse(p.testedAt):NaN;
  health.set(p.modelId,p.state==='RESPONDED'&&Number.isFinite(time)&&time<=now&&now-time<86400000);
 }
 const candidates=[],excluded={health:0,local:0,price:0,capability:0};
 for(const m of models){
  if(health.get(m.id)!==true){excluded.health++;continue}
  if(strategy==='LOCAL_ONLY'&&m.type!=='LOCAL'){excluded.local++;continue}
  if(strategy==='LOW_COST'&&(!Object.hasOwn(prices,m.id)||!validPrice(prices[m.id]))){excluded.price++;continue}
  if(strategy==='CAPABILITY'&&(!Object.hasOwn(capabilities,m.id)||!validCapability(capabilities[m.id]))){excluded.capability++;continue}
  candidates.push(m);
 }
 return {candidates,excluded};
}
