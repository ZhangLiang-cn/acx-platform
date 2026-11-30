import test from 'node:test';
import assert from 'node:assert/strict';
import {createStreamDecoder} from '../src/stream-decoder.mjs';
const encode=s=>new TextEncoder().encode(s);
const line=v=>JSON.stringify(v)+'\n';
const delta=text=>line({type:'delta',text});
const done=(content,extra={})=>line({type:'done',result:{content,finishReason:'stop',latencyMs:15,tokens:null,...extra}});
test('handles split UTF-8 and arbitrary network boundaries',()=>{
 const seen=[];const d=createStreamDecoder(v=>seen.push(v));
 for(const byte of encode(delta('你好🚀')+done('你好🚀')))d.push(Uint8Array.of(byte));
 assert.deepEqual(seen,['你好🚀']);assert.equal(d.finish().calls,1);
});
test('rejects missing done and preserves received deltas',()=>{
 const seen=[];const d=createStreamDecoder(v=>seen.push(v));d.push(encode(delta('partial')));
 assert.throws(()=>d.finish(),/完整结束/);assert.deepEqual(seen,['partial']);
});
test('rejects mismatched content, invalid usage and negative latency',()=>{
 for(const completion of [done('other'),done('ok',{tokens:-1}),done('ok',{latencyMs:-1})]){
  const d=createStreamDecoder(()=>{});assert.throws(()=>d.push(encode(delta('ok')+completion)),/校验失败/);
 }
});
test('rejects extra frames after done',()=>{
 const d=createStreamDecoder(()=>{});assert.throws(()=>d.push(encode(delta('ok')+done('ok')+delta('extra'))),/额外数据/);
});
test('rejects an oversized event even if newline arrives in same chunk',()=>{
 const d=createStreamDecoder(()=>{});assert.throws(()=>d.push(encode('x'.repeat(1048577)+'\n')),/安全容量/);
});
test('rejects malformed UTF-8 and unterminated done',()=>{
 let d=createStreamDecoder(()=>{});assert.throws(()=>d.push(Uint8Array.of(255)));
 d=createStreamDecoder(()=>{});d.push(encode(delta('ok')+done('ok').trimEnd()));assert.throws(()=>d.finish(),/末尾事件/);
});

test('decoder remains invalid after a malformed frame or trailing event',()=>{
 for(const raw of ['not-json\n',delta('ok')+done('ok')+delta('extra')]){
  const d=createStreamDecoder(()=>{});
  assert.throws(()=>d.push(encode(raw)));
  assert.throws(()=>d.push(encode(delta('ok')+done('ok'))),/已结束/);
  assert.throws(()=>d.finish(),/已结束/);
 }
});

test('invisible-only output and whitespace finish reasons cannot complete',()=>{
 for(const content of [' ','\u200b','\u0000','\n']){
  const d=createStreamDecoder(()=>{});assert.throws(()=>d.push(encode(delta(content)+done(content))),/校验失败/);
 }
 const d=createStreamDecoder(()=>{});assert.throws(()=>d.push(encode(delta('ok')+done('ok',{finishReason:'  '}))),/校验失败/);
});
