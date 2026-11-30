const safe=n=>Number.isSafeInteger(n)&&n>=0
const metric=n=>n==null||safe(n)
export function validTaskAttempts(rows,calls,steps){
 if(!Array.isArray(rows)||!safe(calls)||calls<1||calls>9||!safe(steps)||steps<1||steps>4||rows.length>calls-1)return false
 const keys=new Set()
 return rows.every(r=>{
  if(!r||!safe(r.step_no)||r.step_no<1||r.step_no>steps||!safe(r.attempt_no)||r.attempt_no<1||r.attempt_no>8||!['RESERVED','DONE','FAILED','UNKNOWN'].includes(r.state)||![r.tokens,r.completion_tokens,r.latency_ms].every(metric)||typeof r.started_at!=='string'||!Number.isFinite(Date.parse(r.started_at)))return false
  if(r.dispatched_at!=null&&(typeof r.dispatched_at!=='string'||!Number.isFinite(Date.parse(r.dispatched_at))))return false
  if(r.state==='RESERVED'?(r.finished_at!=null||r.tokens!=null||r.completion_tokens!=null||r.latency_ms!=null):(typeof r.finished_at!=='string'||!Number.isFinite(Date.parse(r.finished_at))))return false
  const key=r.step_no+':'+r.attempt_no;if(keys.has(key))return false;keys.add(key);return true
 })
}
