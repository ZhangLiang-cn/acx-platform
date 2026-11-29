import test from 'node:test'
import assert from 'node:assert/strict'
import {validModelDetails} from '../src/ollama-model-details.mjs'
test('validates exact model identity and unknown declared capabilities',()=>{
 const d={model:'m:latest',architecture:'qwen',format:'gguf',family:null,parameterSize:'4B',quantizationLevel:'Q4_K_M',contextLength:32768,capabilities:['completion','tools'],asOf:'2026-11-29T00:00:00Z'}
 assert.equal(validModelDetails(d,d.model),true)
 assert.equal(validModelDetails({...d,capabilities:null,contextLength:null},d.model),true)
 for(const x of [{...d,model:'other'},{...d,contextLength:0},{...d,capabilities:['tools','tools']},{...d,capabilities:['<bad>']},{...d,asOf:'invalid'}])assert.equal(validModelDetails(x,d.model),false)
})
