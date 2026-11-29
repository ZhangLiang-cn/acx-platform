import test from 'node:test';
import assert from 'node:assert/strict';
import {routePreflight,healthStates,sortRouteDecisions,validRoutePrice,estimateRouteCost} from '../src/route-preflight.mjs';
const models=[{id:'a',type:'LOCAL'},{id:'b',type:'CLOUD'},{id:'c',type:'LOCAL'}];
const now=Date.parse('2026-11-29T00:00:00Z');
const profiles=[{modelId:'a',state:'RESPONDED',latencyMs:12,testedAt:'2026-11-28T23:00:00Z'},{modelId:'b',state:'RESPONDED',latencyMs:12,testedAt:'2026-11-28T23:00:00Z'},{modelId:'c',state:'STALE'}];
const run=(strategy,prices={},caps={},currency='CNY')=>routePreflight(models,profiles,prices,caps,strategy,currency,now);
test('healthy candidates only',()=>{assert.deepEqual(run('LOCAL_FIRST').candidates.map(m=>m.id),['a','b']);assert.equal(run('LOCAL_FIRST').excluded.health,1)});
test('local only',()=>assert.deepEqual(run('LOCAL_ONLY').candidates.map(m=>m.id),['a']));
test('cost route requires matching currency',()=>assert.deepEqual(run('LOW_COST',{a:{currency:'USD',inputRate:1,outputRate:2},b:{currency:'CNY',inputRate:1,outputRate:2}}).candidates.map(m=>m.id),['b']));
test('capability requires own configured record',()=>assert.deepEqual(run('CAPABILITY',{},Object.create({a:{tier:'LIGHT'}})).candidates,[]));
test('no healthy candidates',()=>assert.equal(routePreflight(models,[],{},{} ,'LOCAL_FIRST','CNY').candidates.length,0));
test('invalid prices are excluded',()=>assert.deepEqual(run('LOW_COST',{a:{currency:'CNY',inputRate:-1,outputRate:2},b:{currency:'CNY',inputRate:1,outputRate:NaN}}).candidates,[]));
test('zero price is valid',()=>assert.deepEqual(run('LOW_COST',{a:{currency:'CNY',inputRate:0,outputRate:0}}).candidates.map(m=>m.id),['a']));
test('invalid capability tiers are excluded',()=>assert.deepEqual(run('CAPABILITY',{},{a:{tier:'UNKNOWN'},b:null}).candidates,[]));
test('valid capability tier is accepted',()=>assert.deepEqual(run('CAPABILITY',{},{a:{tier:'STANDARD'}}).candidates.map(m=>m.id),['a']));

test('expired, future, missing and duplicate health snapshots are excluded',()=>{
 for(const testedAt of ['2026-11-28T00:00:00Z','2026-11-29T00:01:00Z',undefined,'bad'])assert.equal(routePreflight(models,[{modelId:'a',state:'RESPONDED',latencyMs:12,testedAt}],{},{} ,'LOCAL_FIRST','CNY',now).candidates.length,0);
 assert.equal(routePreflight(models,[profiles[0],profiles[0]],{},{} ,'LOCAL_FIRST','CNY',now).candidates.length,0);
});

test('console health shares route expiration and duplicate semantics',()=>{
 const p=profiles[0];
 assert.equal(healthStates([p],now).get('a'),'RESPONDED');
 assert.equal(healthStates([p],now+86400000).get('a'),'STALE');
 assert.equal(healthStates([p,p],now).get('a'),'STALE');
 assert.equal(healthStates([{modelId:'a',state:'FAILED',testedAt:p.testedAt}],now).get('a'),'FAILED');
 assert.equal(healthStates([{modelId:'a',state:'FAILED',testedAt:p.testedAt}],now+86400000).get('a'),'STALE');
 assert.equal(healthStates([{modelId:'a',state:'FAILED'}],now).get('a'),'STALE');
 assert.equal(healthStates([{modelId:'a',state:'FAILED',testedAt:new Date(now+1000).toISOString()}],now).get('a'),'STALE');
 assert.equal(healthStates([{modelId:'a',state:'UNTESTED'}],now).get('a'),'UNTESTED');
});

test('unknown routing strategy fails closed',()=>{const result=run('UNKNOWN');assert.deepEqual(result.candidates,[]);assert.equal(result.invalidStrategy,true)});
test('null price record and missing currency do not crash routing',()=>{assert.deepEqual(routePreflight(models,profiles,{a:null},{},'LOW_COST',undefined,now).candidates,[])});

test('responded probes with missing or invalid latency are not eligible',()=>{
 for(const latencyMs of [null,undefined,-1,NaN,Infinity,'12']){
  const p={...profiles[0],latencyMs};
  assert.equal(healthStates([p],now).get('a'),'STALE');
  assert.equal(routePreflight(models,[p],{},{},'LOW_LATENCY','CNY',now).candidates.length,0);
 }
 assert.equal(healthStates([{...profiles[0],latencyMs:0}],now).get('a'),'RESPONDED');
});

test('missing price and capability maps fail closed',()=>{
 assert.deepEqual(routePreflight(models,profiles,null,null,'LOW_COST','CNY',now).candidates,[]);
 assert.deepEqual(routePreflight(models,profiles,null,null,'CAPABILITY','CNY',now).candidates,[]);
});
test('malformed health snapshots cannot crash the routing console',()=>{
 for(const snapshot of [null,undefined,{},[null,{}, {modelId:''}]]){
  assert.equal(healthStates(snapshot,now).size,0);
  assert.deepEqual(routePreflight(models,snapshot,{}, {},'LOCAL_FIRST','CNY',now).candidates,[]);
 }
});

test('duplicate and malformed model entries do not inflate route candidates',()=>{
 const input=[null,{}, {id:''},{id:' '},{id:42},models[0],models[0],models[1],models[2]];
 const result=routePreflight(input,profiles,{}, {},'LOCAL_FIRST','CNY',now);
 assert.deepEqual(result.candidates.map(m=>m.id),['a','b']);
 assert.equal(result.excluded.health,1);
 for(const invalid of [null,undefined,{},'a'])assert.deepEqual(routePreflight(invalid,profiles,{}, {},'LOCAL_FIRST','CNY',now).candidates,[]);
});

test('per-model decisions reconcile candidate counts and exclusion reasons',()=>{
 const cases=[['LOCAL_ONLY',{}, {},'local'],['LOW_COST',{a:{currency:'CNY',inputRate:0,outputRate:0}}, {},'price'],['CAPABILITY',{},{a:{tier:'STANDARD'}},'capability']];
 for(const [strategy,prices,caps,reason] of cases){
  const result=run(strategy,prices,caps);
  assert.deepEqual(result.decisions.filter(d=>d.eligible).map(d=>d.modelId),result.candidates.map(m=>m.id));
  assert.equal(result.decisions.length,3);
  assert.equal(result.decisions.find(d=>d.modelId==='b').reason,reason);
  assert.equal(result.decisions.find(d=>d.modelId==='c').reason,'health');
  assert.equal(result.decisions.find(d=>d.modelId==='a').health,'RESPONDED');
  assert.equal(result.decisions.find(d=>d.modelId==='a').reason,null);
  for(const key of Object.keys(result.excluded))assert.equal(result.decisions.filter(d=>d.reason===key).length,result.excluded[key]);
 }
 assert.deepEqual(run('UNKNOWN').decisions,[]);
});

test('route presentation ordering prioritizes eligible models and fresh latency',()=>{
 const decisions=[{modelId:'c',eligible:false},{modelId:'b',eligible:true},{modelId:'a',eligible:true}];
 const samples=[{...profiles[0],latencyMs:50},{...profiles[1],latencyMs:10}];
 assert.deepEqual(sortRouteDecisions(decisions,samples,'LOW_LATENCY',now).map(d=>d.modelId),['b','a','c']);
 assert.deepEqual(sortRouteDecisions(decisions,samples,'LOCAL_FIRST',now).map(d=>d.modelId),['a','b','c']);
 assert.deepEqual(sortRouteDecisions(decisions,samples,'LOW_LATENCY',now+86400000).map(d=>d.modelId),['a','b','c']);
 assert.deepEqual(sortRouteDecisions(decisions,profiles,'LOW_LATENCY',now).map(d=>d.modelId),['a','b','c']);
 assert.deepEqual(sortRouteDecisions(decisions,[samples[0],samples[1],samples[1]],'LOW_LATENCY',now).map(d=>d.modelId),['a','b','c']);
 assert.deepEqual(decisions.map(d=>d.modelId),['c','b','a']);
});

test('local-first preview ranks local candidates ahead of cloud without promoting excluded models',()=>{
 const records=[{id:'a-cloud',type:'CLOUD'},{id:'z-local',type:'LOCAL'},{id:'b-local',type:'LOCAL'}];
 const samples=records.slice(0,2).map(m=>({modelId:m.id,state:'RESPONDED',latencyMs:12,testedAt:new Date(now-1000).toISOString()}));
 const result=routePreflight(records,samples,{}, {},'LOCAL_FIRST','CNY',now);
 assert.deepEqual(sortRouteDecisions(result.decisions,samples,'LOCAL_FIRST',now).map(d=>d.modelId),['z-local','a-cloud','b-local']);
 assert.equal(result.decisions.find(d=>d.modelId==='z-local').modelType,'LOCAL');
 assert.deepEqual(sortRouteDecisions(result.decisions,samples,'LOW_LATENCY',now).map(d=>d.modelId),['a-cloud','z-local','b-local']);
});

test('price validation rejects unsupported currencies and invalid rates',()=>{
 const price={currency:'CNY',inputRate:0,outputRate:1000000};
 assert.equal(validRoutePrice(price,'CNY'),true);
 assert.equal(validRoutePrice({...price,currency:'USD'},'USD'),true);
 for(const currency of [undefined,null,'EUR','', 'cny']) {
  assert.equal(validRoutePrice({...price,currency},currency),false);
  assert.equal(routePreflight(models,profiles,{a:{...price,currency}},{},'LOW_COST',currency,now).candidates.length,0);
 }
 for(const rate of [null,undefined,'0',-1,Infinity,NaN,1000001]){
  assert.equal(validRoutePrice({...price,inputRate:rate},'CNY'),false);
  assert.equal(validRoutePrice({...price,outputRate:rate},'CNY'),false);
 }
});

test('price exclusion issues are actionable and keep health exclusions separate',()=>{
 const price={currency:'CNY',inputRate:0,outputRate:2};
 for(const [prices,currency,issue] of [[{},'CNY','MISSING_PRICE'],[{a:null},'CNY','MISSING_PRICE'],[{a:{...price,currency:'USD'}},'CNY','CURRENCY_MISMATCH'],[{a:{...price,inputRate:-1}},'CNY','INVALID_RATE'],[{a:price},'EUR','UNSUPPORTED_CURRENCY']]){
  const result=run('LOW_COST',prices,{},currency);
  assert.equal(result.decisions.find(d=>d.modelId==='a').priceIssue,issue);
  assert.equal(result.decisions.find(d=>d.modelId==='a').eligible,false);
  assert.equal(result.decisions.find(d=>d.modelId==='c').reason,'health');
 }
 assert.equal(run('LOW_COST',{a:price}).decisions.find(d=>d.modelId==='a').eligible,true);
});

test('local strategies sort eligible models in each tier by observed latency',()=>{
 const records=[{id:'a-local',type:'LOCAL'},{id:'z-local',type:'LOCAL'},{id:'b-cloud',type:'CLOUD'}];
 const samples=records.map((m,i)=>({modelId:m.id,state:'RESPONDED',latencyMs:[80,20,1][i],testedAt:new Date(now-1000).toISOString()}));
 for(const strategy of ['LOCAL_FIRST','LOCAL_ONLY']){
  const result=routePreflight(records,samples,{}, {},strategy,'CNY',now);
  assert.deepEqual(sortRouteDecisions(result.decisions,samples,strategy,now).map(d=>d.modelId),['z-local','a-local','b-cloud']);
 }
});

test('scenario costs use separate input and output rates per million tokens',()=>{
 const price={currency:'CNY',inputRate:2,outputRate:8};
 assert.equal(estimateRouteCost(price,'CNY',10000,2000),0.036);
 assert.equal(estimateRouteCost(price,'CNY',0,0),0);
 assert.equal(estimateRouteCost({...price,inputRate:0,outputRate:0},'CNY',1000000,1000000),0);
 assert.equal(estimateRouteCost(price,'USD',1000,1000),null);
 assert.equal(estimateRouteCost(null,'CNY',1000,1000),null);
 for(const v of ['',null,undefined,NaN,Infinity,-1,0.5,1000001,'1000']){
  assert.equal(estimateRouteCost(price,'CNY',v,1000),null);
  assert.equal(estimateRouteCost(price,'CNY',1000,v),null);
 }
});

test('local-first does not silently degrade into latency-first without deployment type metadata',()=>{
 const decisions=[{modelId:'b',eligible:true},{modelId:'a',eligible:true},{modelId:'c',eligible:false}];
 const samples=[{...profiles[0],latencyMs:50},{...profiles[1],latencyMs:10}];
 const result=sortRouteDecisions(decisions,samples,'LOCAL_FIRST',now);
 assert.deepEqual(result.map(d=>d.modelId),['a','b','c']);
 assert.deepEqual(sortRouteDecisions(decisions,samples,'LOW_LATENCY',now).map(d=>d.modelId),['b','a','c']);
});

test('cooldown is explicit and excluded from all automatic candidate pools',()=>{
 const snapshot=[{...profiles[0],state:'COOLDOWN'},profiles[1]];
 assert.equal(healthStates(snapshot,now).get('a'),'COOLDOWN');
 assert.deepEqual(routePreflight(models,snapshot,{},{},'LOCAL_FIRST','CNY',now).candidates.map(m=>m.id),['b']);
 assert.equal(routePreflight(models,snapshot,{},{},'LOCAL_ONLY','CNY',now).candidates.length,0);
});
