const keys=['incomplete','missingUsage','regression','noSuccess','invalidMetrics']
const integer=n=>Number.isSafeInteger(n)&&n>=0
const finite=n=>typeof n==='number'&&Number.isFinite(n)&&n>=0
export function validRepeatRecommendation(data,planned){
 if(!data||!integer(planned)||planned<1||planned>10||typeof data.truncated!=='boolean'||!Array.isArray(data.candidates)||!Array.isArray(data.pareto)||!Array.isArray(data.repeatSummaries)||!Array.isArray(data.repeatPareto)||data.repeatSummaries.length>100)return false
 const byId=new Map()
 let total=0,eligible=0
 for(const r of data.repeatSummaries){
  if(!r||typeof r.policyId!=='string'||!r.policyId||byId.has(r.policyId)||!integer(r.batches)||r.batches<1||!integer(r.eligibleBatches)||r.eligibleBatches>r.batches||!r.exclusions||!keys.every(k=>integer(r.exclusions[k]))||keys.reduce((n,k)=>n+r.exclusions[k],0)!==r.batches-r.eligibleBatches)return false
  if(r.eligibleBatches?( !integer(r.worstPass)||r.worstPass<1||r.worstPass>planned||!finite(r.worstMeanTokens)):(r.worstPass!=null||r.worstMeanTokens!=null))return false
  if(r.comparable!==(!data.truncated&&r.batches>=2&&r.eligibleBatches===r.batches))return false
  byId.set(r.policyId,r);total+=r.batches;eligible+=r.eligibleBatches
 }
 if(total>100||eligible!==data.candidates.length)return false
 const comparable=[...byId.values()].filter(r=>r.comparable)
 const expected=new Set(comparable.filter(a=>!comparable.some(b=>b!==a&&b.worstPass>=a.worstPass&&b.worstMeanTokens<=a.worstMeanTokens&&(b.worstPass>a.worstPass||b.worstMeanTokens<a.worstMeanTokens))).map(r=>r.policyId))
 const seen=new Set()
 for(const r of data.repeatPareto){
  const original=byId.get(r?.policyId)
  if(!original||!expected.has(r.policyId)||seen.has(r.policyId)||!r.comparable||r.worstPass!==original.worstPass||r.worstMeanTokens!==original.worstMeanTokens||r.batches!==original.batches||r.eligibleBatches!==original.eligibleBatches)return false
  seen.add(r.policyId)
 }
 return seen.size===expected.size
}
