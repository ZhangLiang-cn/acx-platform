import test from 'node:test';
import assert from 'node:assert/strict';
import {responseError,transportError,HTTP_HINTS} from '../src/api-errors.mjs';
test('HTTP errors include relevant Chinese fallback',()=>{
  for(const status of [400,401,402,403,404,408,409,413,422,429,500,502,503,504]){
    assert.equal(responseError(status,null),HTTP_HINTS[status]);
  }
  assert.match(responseError(418,{}),/418/);
});
test('server messages take precedence, blank messages are ignored',()=>{
  assert.equal(responseError(502,{message:' ',error:{message:'供应商失败'}}),'供应商失败');
  assert.equal(responseError(400,{detail:'参数错误'}),'参数错误');
  assert.equal(responseError(401,{message:42}),HTTP_HINTS[401]);
});
test('write failures warn against duplicate charges and unsafe retries',()=>{
  assert.match(transportError(true,true),/计费/);
  assert.match(transportError(true,true),/不要直接重试/);
  assert.match(transportError(true,false),/结果未知/);
  assert.match(transportError(true,true,true),/结果未知/);
});
test('read failures provide actionable feedback',()=>{
  assert.match(transportError(false,true),/读取超时/);
  assert.match(transportError(false,false),/无法连接/);
  assert.match(transportError(false,true,true),/响应读取超时/);
});

test('unknown server errors advise verification and details are trimmed',()=>{
  assert.match(responseError(507,null),/核实操作结果/);
  assert.equal(responseError(422,{detail:'  参数错误  '}),'参数错误');
});
