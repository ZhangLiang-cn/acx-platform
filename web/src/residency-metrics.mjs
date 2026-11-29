/** Validate read-only residency snapshots and aggregate without unsafe integer rounding. */
const nonnegative=n=>typeof n==='number'&&Number.isSafeInteger(n)&&n>=0
const nullableInteger=n=>n===null||nonnegative(n)
const timestamp=n=>typeof n==='string'&&Number.isFinite(Date.parse(n))
export function validResidency(data){
 return !!data&&typeof data.available==='boolean'&&timestamp(data.asOf)&&
 (data.message===null||typeof data.message==='string')&&Array.isArray(data.models)&&
 data.models.length<=128&&(data.available||data.models.length===0)&&
 data.models.every(m=>!!m&&typeof m.name==='string'&&m.name.trim().length>0&&m.name.length<=120&&
 nonnegative(m.bytes)&&nullableInteger(m.vramBytes)&&nullableInteger(m.contextLength)&&
 (m.expiresAt===null||timestamp(m.expiresAt)))&&
 new Set(data.models.map(m=>m.name)).size===data.models.length
}
export function residencyTotal(snapshot,key){
 if(!snapshot?.available||!['bytes','vramBytes'].includes(key))return null
 let total=0
 for(const m of snapshot.models){
  if(!nonnegative(m[key])||m[key]>Number.MAX_SAFE_INTEGER-total)return null
  total+=m[key]
 }
 return total
}
