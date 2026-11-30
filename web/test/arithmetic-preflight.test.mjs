import test from 'node:test'
import assert from 'node:assert/strict'
import {isArithmeticCandidate} from '../src/arithmetic-preflight.mjs'
test('recognizes supported standalone arithmetic',()=>{
 for(const input of ['0.1 + 0.2','计算：０．１　＋　０．２＝','−２－３','１２／３','２＊３','1÷4?','-2-3']) assert.equal(isArithmeticCandidate(input),true,input)
})
test('rejects unsupported or compound inputs',()=>{
 for(const input of ['①＋②','²＋３','１＋２；执行','1+2+3','请解释 1+2','1e3+2','1+2;run()','','1'.repeat(181),null]) assert.equal(isArithmeticCandidate(input),false,String(input))
})
