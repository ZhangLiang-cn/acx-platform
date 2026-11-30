import test from 'node:test'
import assert from 'node:assert/strict'
import {parseDataset,isBatchQueueStale} from '../src/batch-dataset.mjs'
test('preserves exact text and initializes pending status',()=>{
 assert.deepEqual(parseDataset('[{"question":" q ","expected":" a ","state":"DONE"}]'),[{question:' q ',expected:' a ',state:'PENDING'}])
})
test('rejects malformed or oversized datasets',()=>{
 for(const raw of ['{','[]','{}',JSON.stringify(Array(11).fill({question:'q',expected:'a'})),' '.repeat(400001)])assert.throws(()=>parseDataset(raw))
})
test('identifies invalid row and field',()=>{
 assert.throws(()=>parseDataset('[{"question":"q","expected":"a"},{"question":"q","expected":1}]'),/第 2 题.*expected/)
 assert.throws(()=>parseDataset(JSON.stringify([{question:'x'.repeat(8001),expected:'a'}])),/question/)
})

test('enforces UTF-8 byte limits before parsing',()=>{
 assert.throws(()=>parseDataset('中'.repeat(133334)),/400 KB/)
 assert.throws(()=>parseDataset(' '.repeat(400001)),/400 KB/)
 assert.throws(()=>parseDataset(null),/400 KB/)
})

test('prepared batch snapshot blocks changed input, model or budget',()=>{
 const prepared={input:'[]',model:'local',budget:512};
 assert.equal(isBatchQueueStale(1,{...prepared},prepared),false);
 for(const changed of [{input:'other'},{model:'cloud'},{budget:1024}])assert.equal(isBatchQueueStale(1,{...prepared,...changed},prepared),true);
 assert.equal(isBatchQueueStale(0,{...prepared,model:'cloud'},prepared),false);
});
