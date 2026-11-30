import {hasVisibleOutput} from './inference-stats.mjs';
// Strict incremental NDJSON decoder. No partial response is considered completed.
export function createStreamDecoder(onDelta){
 const utf8=new TextDecoder('utf-8',{fatal:true});
 let bytes=0,buffer='',text='',result,closed=false;
 const counter=v=>v===null||v===undefined||(Number.isSafeInteger(v)&&v>=0);
 function consume(line){
  if(line.length>1048576)throw Error('流式事件超过安全容量');
  if(!line.trim())return;
  if(result)throw Error('流式结束后收到额外数据');
  const event=JSON.parse(line);
  if(event?.type==='delta'&&typeof event.text==='string'){
   if(text.length+event.text.length>131072)throw Error('流式文本超过安全容量');
   text+=event.text;onDelta(event.text);
  }else if(event?.type==='done'){
   const r=event.result;
   if(!r||typeof r.content!=='string'||!hasVisibleOutput(text)||r.content!==text||typeof r.finishReason!=='string'||!r.finishReason.trim()||!Number.isFinite(r.latencyMs)||r.latencyMs<0||!counter(r.firstTextMs)||!counter(r.tokens)||!counter(r.promptTokens)||!counter(r.completionTokens))throw Error('流式完成数据校验失败');
   result={...r,streamed:true,calls:1};
  }else if(event?.type==='error')throw Error(typeof event.message==='string'?event.message:'服务端流式推理失败');
  else throw Error('无法识别的流式协议事件');
 }
 return {
  push(chunk){
   if(closed)throw Error('流式解析已结束');
   try{
   bytes+=chunk.byteLength;
   if(bytes>4194304)throw Error('流式响应超过安全容量');
   buffer+=utf8.decode(chunk,{stream:true});
   let i;while((i=buffer.indexOf('\n'))>=0){consume(buffer.slice(0,i));buffer=buffer.slice(i+1)}
   if(buffer.length>1048576)throw Error('流式事件超过安全容量');
   }catch(error){closed=true;buffer='';result=undefined;throw error}
  },
  finish(){
   if(closed)throw Error('流式解析已结束');
   closed=true;buffer+=utf8.decode();
   if(buffer.trim())throw Error('流式末尾事件不完整');
   if(!result)throw Error('未收到完整结束事件');
   return result;
  }
 };
}
