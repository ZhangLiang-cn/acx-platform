const nonnegative=n=>Number.isSafeInteger(n)&&n>=0
const optionalText=v=>v===null||typeof v==='string'
export function validInstalledRuntime(data){
 return !!data&&typeof data.available==='boolean'&&optionalText(data.version)&&optionalText(data.message)&&Array.isArray(data.models)&&data.models.length<=2048&&(data.available||!data.models.length)&&data.models.every(m=>!!m&&typeof m.name==='string'&&m.name.trim().length>0&&m.name.length<=120&&nonnegative(m.size)&&optionalText(m.family)&&optionalText(m.parameterSize)&&optionalText(m.quantizationLevel)&&(m.modifiedAt===null||typeof m.modifiedAt==='string'&&Number.isFinite(Date.parse(m.modifiedAt))))&&new Set(data.models.map(m=>m.name)).size===data.models.length
}
export function filterInstalledModels(models,query,sort){
 const needle=query.trim().toLowerCase()
 const result=models.filter(m=>!needle||[m.name,m.family,m.parameterSize,m.quantizationLevel].some(v=>typeof v==='string'&&v.toLowerCase().includes(needle)))
 const byName=(a,b)=>a.name<b.name?-1:a.name>b.name?1:0
 return result.sort((a,b)=>(sort==='SIZE_DESC'?b.size-a.size:sort==='SIZE_ASC'?a.size-b.size:0)||byName(a,b))
}
