import test from 'node:test'
import assert from 'node:assert/strict'
import {localSlotView} from '../src/local-slot-view.mjs'
test('separates maintenance from inference and handles old versions',()=>{
 const base={concurrencyLimit:2,activeRequests:2}
 assert.equal(localSlotView(base).inference,null)
 assert.equal(localSlotView({...base,inferenceSlots:0,maintenanceSlots:2,maintenanceActive:true}).status,'维护中')
 assert.equal(localSlotView({...base,inferenceSlots:2,maintenanceSlots:0,maintenanceActive:false}).status,'额度已满')
 assert.equal(localSlotView({...base,activeRequests:0,inferenceSlots:0,maintenanceSlots:0,maintenanceActive:false}).status,'空闲')
})
test('rejects inconsistent or incomplete slot snapshots',()=>{
 for(const s of [null,{concurrencyLimit:0,activeRequests:0},{concurrencyLimit:1,activeRequests:2},{concurrencyLimit:2,activeRequests:1,maintenanceActive:true},{concurrencyLimit:2,activeRequests:1,inferenceSlots:0,maintenanceSlots:1,maintenanceActive:true}])assert.equal(localSlotView(s),null)
})
