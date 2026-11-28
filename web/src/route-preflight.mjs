// Client-side preliminary eligibility only; the server remains authoritative.
export function routePreflight(models, profiles, prices, capabilities, strategy, currency) {
 const health=new Map(profiles.map(p=>[p.modelId,p.state]));
 const candidates=[],excluded={health:0,local:0,price:0,capability:0};
 for(const m of models){
  if(health.get(m.id)!=='RESPONDED'){excluded.health++;continue}
  if(strategy==='LOCAL_ONLY'&&m.type!=='LOCAL'){excluded.local++;continue}
  if(strategy==='LOW_COST'&&(!Object.hasOwn(prices,m.id)||prices[m.id]?.currency!==currency)){excluded.price++;continue}
  if(strategy==='CAPABILITY'&&!Object.hasOwn(capabilities,m.id)){excluded.capability++;continue}
  candidates.push(m);
 }
 return {candidates,excluded};
}
