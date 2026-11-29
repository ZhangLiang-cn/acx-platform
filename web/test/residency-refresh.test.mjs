import test from 'node:test'
import assert from 'node:assert/strict'
import {canPollResidency} from '../src/residency-refresh.mjs'
test('only opted-in visible idle panels poll',()=>{
 const ready={enabled:true,visible:true,busy:false,working:false,confirming:false}
 assert.equal(canPollResidency(ready),true)
 for(const [key,value] of [['enabled',false],['visible',false],['busy',true],['working',true],['confirming',true]])assert.equal(canPollResidency({...ready,[key]:value}),false)
})
