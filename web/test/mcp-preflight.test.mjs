import test from 'node:test'
import assert from 'node:assert/strict'
import {preflightMcp} from '../src/mcp-preflight.mjs'
const schema={type:'object',required:['items'],additionalProperties:false,properties:{items:{type:'array',items:{type:'object',required:['count'],properties:{count:{type:'integer'}},additionalProperties:false}}}}
test('accepts nested valid arguments',()=>assert.deepEqual(preflightMcp('{"items":[{"count":2}]}',schema).issues,[]))
test('rejects malformed and non-object JSON',()=>{for(const raw of ['{','null','[]','42'])assert.ok(preflightMcp(raw,schema).issues.length)})
test('reports nested missing and invalid fields',()=>{const {issues}=preflightMcp('{"items":[{},{"count":1.2,"extra":true}]}',schema);assert.equal(issues.length,3);assert.ok(issues.some(x=>x.includes('items[1].count')))})
test('counts UTF-8 bytes and enforces capacity',()=>{assert.equal(preflightMcp('{"x":"中"}',{}).bytes,11);assert.ok(preflightMcp(JSON.stringify({x:'中'.repeat(11000)}),{}).issues.length)})
test('caps diagnostic count',()=>assert.equal(preflightMcp(JSON.stringify({items:Array(30).fill({})}),schema).issues.length,20))
test('rejects inherited property names as types',()=>assert.ok(preflightMcp('{}',{type:'toString'}).issues.length))
test('rejects nonfinite and unsafe integer arguments even without a schema',()=>{for(const raw of ['{"x":1e309}','{"x":[9007199254740993]}'])assert.ok(preflightMcp(raw,{}).issues.length);assert.deepEqual(preflightMcp('{"x":"9007199254740993"}',{}).issues,[])})
