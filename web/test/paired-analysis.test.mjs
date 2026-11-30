import test from 'node:test'
import assert from 'node:assert/strict'
import {pairedStats,exactMcNemar} from '../src/paired-analysis.mjs'
const row=(id,mode,passed,tokens=10,error_code=null)=>({id,mode,passed,tokens,error_code,calls:mode==='ACX'?1:2})
test('exact McNemar known values and symmetry',()=>{
 assert.equal(exactMcNemar(0,0),1)
 assert.equal(exactMcNemar(5,0),0.0625)
 assert.equal(exactMcNemar(0,5),0.0625)
 assert.equal(exactMcNemar(2,2),1)
 assert.equal(exactMcNemar(6,0),0.03125)
})
test('four paired outcomes, matched costs and excluded failures',()=>{
 const a='ACX',b='RETRY_CONTROL'
 const s=pairedStats([row(1,a,true),row(1,b,true,20),row(2,a,true,null),row(2,b,false),row(3,a,false),row(3,b,true),row(4,a,false),row(4,b,false),row(5,a,true),row(6,a,false,10,'failure'),row(6,b,true),row(7,a,true),row(7,a,true),row(7,b,true)])
 assert.equal(s.total,4);assert.equal(s.excluded,3)
 assert.deepEqual([s.both,s.acxOnly,s.controlOnly,s.neither],[1,1,1,1])
 assert.equal(s.delta,0);assert.equal(s.pValue,1)
 assert.equal(s.knownPairs,3);assert.equal(s.tokenDelta,-10)
 assert.equal(s.acxCalls,4);assert.equal(s.controlCalls,8)
})
test('empty data is unknown rather than zero effect',()=>{
 const s=pairedStats([])
 assert.equal(s.delta,null);assert.equal(s.pValue,null);assert.equal(s.tokenDelta,null)
})

test('invalid resource metadata does not invalidate paired outcomes',()=>{
 const a='ACX',b='RETRY_CONTROL'
 const s=pairedStats([{...row(1,a,true,-1),calls:null},row(1,b,false),row(2,a,true,10),row(2,b,true,20)])
 assert.equal(s.total,2);assert.equal(s.knownPairs,1);assert.equal(s.knownCallPairs,1);assert.equal(s.acxCalls,1);assert.equal(s.controlCalls,2);assert.equal(s.tokenDelta,-10)
 const unknown=pairedStats([{...row(3,a,true,1.5),calls:0},row(3,b,false,null)])
 assert.equal(unknown.total,1);assert.equal(unknown.acxCalls,null);assert.equal(unknown.controlCalls,null);assert.equal(unknown.tokenDelta,null)
})

test('inconsistent recorded experimental conditions invalidate pairs',()=>{
 const a={...row(1,'ACX',true),model_id:'m',question:'q',expected:'x',max_output_tokens:512};
 const b={...row(1,'RETRY_CONTROL',false),model_id:'m',question:'q',expected:'x',max_output_tokens:512};
 assert.equal(pairedStats([a,b]).total,1);
 for(const key of ['model_id','question','expected','max_output_tokens','config_fingerprint','protocol_version']){const result=pairedStats([a,{...b,[key]:'different'}]);assert.equal(result.total,0);assert.equal(result.excluded,1);assert.equal(result.mismatched,1);assert.equal(result.delta,null)}
});

test('large discordant samples do not spuriously underflow near the mode',()=>{
 assert.equal(exactMcNemar(1000,1000),1)
 const p=exactMcNemar(1001,999)
 assert.ok(p>0.95&&p<1)
 assert.equal(p,exactMcNemar(999,1001))
 assert.ok(exactMcNemar(1100,900)<p)
 assert.throws(()=>exactMcNemar(-1,2),RangeError)
})

test('paired token overflow does not silently discard measured pairs',()=>{
 const a='ACX',b='RETRY_CONTROL';
 const records=[row(1,a,true,Number.MAX_SAFE_INTEGER),row(1,b,true,1),row(2,a,true,1),row(2,b,false,2)];
 for(const input of [records,[...records].reverse()]){
  const s=pairedStats(input);assert.equal(s.knownPairs,2);assert.equal(s.acxTokens,null);assert.equal(s.controlTokens,null);assert.equal(s.tokenDelta,null);assert.equal(s.total,2);
 }
});

test('latency comparison uses only matched valid observations',()=>{
 const records=[{...row(1,'ACX',true),latency_ms:100},{...row(1,'RETRY_CONTROL',true),latency_ms:300},{...row(2,'ACX',false),latency_ms:500},{...row(2,'RETRY_CONTROL',true),latency_ms:400},{...row(3,'ACX',true),latency_ms:null},{...row(3,'RETRY_CONTROL',true),latency_ms:200}];
 const s=pairedStats(records);assert.equal(s.total,3);assert.equal(s.knownLatencyPairs,2);assert.equal(s.medianLatencyDeltaMs,-50);
 assert.equal(pairedStats([]).medianLatencyDeltaMs,null);
 assert.equal(pairedStats([{...row(4,'ACX',true),latency_ms:-1},{...row(4,'RETRY_CONTROL',true),latency_ms:2}]).knownLatencyPairs,0);
});

test('invalid experiment identifiers cannot form matched pairs',()=>{
 for(const id of [null,undefined,'',' ',NaN,Infinity,{},[],true,1.5]){
  const result=pairedStats([row(id,'ACX',true),row(id,'RETRY_CONTROL',false)]);
  assert.equal(result.total,0);assert.equal(result.pValue,null);assert.equal(result.delta,null);
 }
 assert.equal(pairedStats([row('run-1','ACX',true),row('run-1','RETRY_CONTROL',false)]).total,1);
});

test('invalid record counts are distinct from excluded experiment groups',()=>{
 const s=pairedStats([null,{},row('', 'ACX',true),row('valid','ACX',true),row('valid','RETRY_CONTROL',false),row('missing','ACX',true)]);
 assert.equal(s.invalidRecords,3);assert.equal(s.excluded,1);assert.equal(s.total,1);assert.equal(s.acxOnly,1);
 assert.equal(pairedStats([]).invalidRecords,0);
});

test('exact McNemar matches exhaustive binomial tails for small samples',()=>{
 const choose=(n,k)=>{let value=1n;for(let i=1;i<=Math.min(k,n-k);i++)value=value*BigInt(n-i+1)/BigInt(i);return value};
 for(let n=1;n<=16;n++)for(let a=0;a<=n;a++){
  const k=Math.min(a,n-a);let tail=0n;for(let i=0;i<=k;i++)tail+=choose(n,i);
  const expected=Math.min(1,Number(2n*tail)/Number(1n<<BigInt(n)));
  assert.ok(Math.abs(exactMcNemar(a,n-a)-expected)<1e-14, 'n='+n+', a='+a);
 }
 assert.throws(()=>exactMcNemar(500001,500000),RangeError);
});
