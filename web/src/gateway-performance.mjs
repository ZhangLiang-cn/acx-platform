export function validPerformance(s){
 if(!s||s.capacityPerGroup!==128||typeof s.asOf!=='string'||!Number.isFinite(Date.parse(s.asOf))||!Array.isArray(s.groups)||s.groups.length!==4)return false
 const number=n=>Number.isSafeInteger(n)&&n>=0
 return new Set(s.groups.map(g=>g?.location+':'+g?.mode)).size===4&&s.groups.every(g=>g&&['LOCAL','CLOUD'].includes(g.location)&&['SYNC','STREAM'].includes(g.mode)&&[g.count,g.succeeded,g.failed].every(number)&&g.count<=128&&g.succeeded+g.failed===g.count&&(g.succeeded===0?g.p50Ms==null&&g.p95Ms==null:number(g.p50Ms)&&number(g.p95Ms)&&g.p50Ms<=g.p95Ms)&&number(g.throughputSamples)&&g.throughputSamples<=g.succeeded&&(g.throughputSamples===0?g.outputTokensPerSecond===null:typeof g.outputTokensPerSecond==='number'&&Number.isFinite(g.outputTokensPerSecond)&&g.outputTokensPerSecond>=0)&&number(g.firstTextSamples)&&g.firstTextSamples<=g.succeeded&&(g.mode==='STREAM'||g.firstTextSamples===0)&&(g.firstTextSamples===0?g.firstTextP95Ms===null:number(g.firstTextP95Ms)))
}

export function performanceSummary(snapshot){
 if(!validPerformance(snapshot))throw Error('Invalid performance snapshot')
 const sums=snapshot.groups.reduce((a,g)=>({count:a.count+g.count,succeeded:a.succeeded+g.succeeded,failed:a.failed+g.failed,throughputSamples:a.throughputSamples+g.throughputSamples}),{count:0,succeeded:0,failed:0,throughputSamples:0})
 return {...sums,successRate:sums.count?sums.succeeded/sums.count*100:null,coverage:sums.succeeded?sums.throughputSamples/sums.succeeded*100:null}
}
export function performanceExport(snapshot){
 const summary=performanceSummary(snapshot)
 const groups=snapshot.groups.map(({location,mode,count,succeeded,failed,p50Ms,p95Ms,throughputSamples,outputTokensPerSecond,firstTextSamples,firstTextP95Ms})=>({location,mode,count,succeeded,failed,p50Ms:p50Ms??null,p95Ms:p95Ms??null,throughputSamples,outputTokensPerSecond,firstTextSamples,firstTextP95Ms}))
 return {schema:'acx-gateway-performance-v1',scope:'recent-completions-per-group',asOf:snapshot.asOf,capacityPerGroup:snapshot.capacityPerGroup,summary,groups}
}
