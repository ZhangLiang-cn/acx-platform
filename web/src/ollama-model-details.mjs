export function validModelDetails(data,name){
 if(!data||data.model!==name||!['architecture','format','family','parameterSize','quantizationLevel'].every(k=>data[k]===null||typeof data[k]==='string'&&data[k].length<=80))return false
 return (data.contextLength===null||Number.isSafeInteger(data.contextLength)&&data.contextLength>0)&&(data.capabilities===null||Array.isArray(data.capabilities)&&data.capabilities.length<=32&&data.capabilities.every(x=>typeof x==='string'&&/^[A-Za-z0-9_.-]{1,48}$/.test(x))&&new Set(data.capabilities).size===data.capabilities.length)&&typeof data.asOf==='string'&&Number.isFinite(Date.parse(data.asOf))
}
