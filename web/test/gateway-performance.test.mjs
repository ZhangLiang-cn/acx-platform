import test from 'node:test'
import assert from 'node:assert/strict'
import {validPerformance,performanceSummary,performanceExport} from '../src/gateway-performance.mjs'
test('validates bounded latency groups and unknown empty measurements',()=>{
 const s={capacityPerGroup:128,asOf:'2026-11-29T00:00:00Z',groups:['LOCAL','CLOUD'].flatMap(location=>['SYNC','STREAM'].map(mode=>({location,mode,count:0,succeeded:0,failed:0,p50Ms:null,p95Ms:null,throughputSamples:0,outputTokensPerSecond:null,firstTextSamples:0,firstTextP95Ms:null})))}
 assert.equal(validPerformance(s),true)
 assert.equal(validPerformance({...s,groups:[{...s.groups[0],throughputSamples:1},...s.groups.slice(1)]}),false)
 assert.equal(validPerformance({...s,groups:[{...s.groups[0],count:1,succeeded:1,p50Ms:10,p95Ms:10,firstTextSamples:1,firstTextP95Ms:1},...s.groups.slice(1)]}),false)
 assert.equal(validPerformance({...s,groups:[...s.groups.slice(1),s.groups[1]]}),false)
 assert.equal(validPerformance({...s,groups:[{...s.groups[0],count:1,succeeded:1,p50Ms:9,p95Ms:8},...s.groups.slice(1)]}),false)
 assert.equal(validPerformance({...s,groups:[{...s.groups[0],p50Ms:0},...s.groups.slice(1)]}),false)
})

test('aggregate uses sample-weighted counts and exports only known fields',()=>{
 const empty={capacityPerGroup:128,asOf:'2026-11-29T00:00:00Z',groups:['LOCAL','CLOUD'].flatMap(location=>['SYNC','STREAM'].map(mode=>({location,mode,count:0,succeeded:0,failed:0,p50Ms:null,p95Ms:null,throughputSamples:0,outputTokensPerSecond:null,firstTextSamples:0,firstTextP95Ms:null})))}
 assert.equal(performanceSummary(empty).successRate,null)
 const s={...empty,secret:'not exported',groups:[{...empty.groups[0],count:4,succeeded:3,failed:1,p50Ms:10,p95Ms:20,throughputSamples:2,outputTokensPerSecond:12,secret:'not exported'},...empty.groups.slice(1)]}
 assert.equal(performanceSummary(s).successRate,75)
 assert.equal(performanceSummary(s).coverage,2/3*100)
 const exported=performanceExport(s)
 assert.equal(exported.schema,'acx-gateway-performance-v1')
 assert.equal(JSON.stringify(exported).includes('not exported'),false)
 assert.throws(()=>performanceExport({}),/Invalid/)
})
