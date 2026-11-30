import test from 'node:test'
import assert from 'node:assert/strict'
import {validResidency,residencyTotal} from '../src/residency-metrics.mjs'
const model=(name='test',bytes=10,vramBytes=4)=>({name,bytes,vramBytes,contextLength:null,expiresAt:null})
const snapshot=(models=[],available=true)=>({available,models,asOf:'2026-11-29T00:00:00Z',message:null})
test('validates empty, unavailable and partial metric snapshots',()=>{
 assert.equal(validResidency(snapshot()),true)
 assert.equal(validResidency(snapshot([],false)),true)
 assert.equal(validResidency(snapshot([model('a',10,null)])),true)
 assert.equal(residencyTotal(snapshot(),'bytes'),0)
 assert.equal(residencyTotal(snapshot([],false),'bytes'),null)
})
test('rejects malformed models, duplicate names and contradictory unavailable responses',()=>{
 for(const data of [null,snapshot([null]),snapshot([model(' ')]),snapshot([model(),model()]),snapshot([model()],false),snapshot([model('a',-1)]),{...snapshot(),asOf:0},{...snapshot(),message:123}])
  assert.equal(validResidency(data),false)
})
test('aggregates known values without treating missing or overflowing values as zero',()=>{
 assert.equal(residencyTotal(snapshot([model('a'),model('b')]),'bytes'),20)
 assert.equal(residencyTotal(snapshot([model('a'),model('b')]),'vramBytes'),8)
 assert.equal(residencyTotal(snapshot([model('a',10,null)]),'vramBytes'),null)
 assert.equal(residencyTotal(snapshot([model('a',Number.MAX_SAFE_INTEGER),model('b',1)]),'bytes'),null)
 assert.equal(residencyTotal(snapshot([model('a',Number.MAX_SAFE_INTEGER)]),'bytes'),Number.MAX_SAFE_INTEGER)
})
