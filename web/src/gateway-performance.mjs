export function validPerformance(s){
 if(!s||s.capacityPerGroup!==128||typeof s.asOf!=='string'||!Number.isFinite(Date.parse(s.asOf))||!Array.isArray(s.groups)||s.groups.length!==4)return false
 const number=n=>Number.isSafeInteger(n)&&n>=0
 return new Set(s.groups.map(g=>g?.location+':'+g?.mode)).size===4&&s.groups.every(g=>g&&['LOCAL','CLOUD'].includes(g.location)&&['SYNC','STREAM'].includes(g.mode)&&[g.count,g.succeeded,g.failed].every(number)&&g.count<=128&&g.succeeded+g.failed===g.count&&(g.succeeded===0?g.p50Ms==null&&g.p95Ms==null:number(g.p50Ms)&&number(g.p95Ms)&&g.p50Ms<=g.p95Ms))
}
