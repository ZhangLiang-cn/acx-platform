/** A generation-scoped single-flight gate for read-only job polling. */
export function createPollGate(){
 let generation=0
 let active=null
 return {
  begin(){if(active===generation)return null;active=generation;return generation},
  isCurrent(ticket){return ticket!==null&&ticket===generation},
  end(ticket){if(active===ticket)active=null},
  invalidate(){generation++;active=null}
 }
}
export function isActivePull(state){return state==='QUEUED'||state==='PULLING'}

/** Validate snapshots before storing them in the client session. */
export function validPullView(job){
 return !!job&&typeof job.id==='string'&&job.id.length>0&&job.id.length<=80&&typeof job.model==='string'&&job.model.length>0&&job.model.length<=120&&['QUEUED','PULLING','SUCCEEDED','FAILED','INTERRUPTED'].includes(job.state)&&typeof job.stage==='string'&&job.stage.length>0&&job.stage.length<=256&&Number.isSafeInteger(job.completed)&&Number.isSafeInteger(job.total)&&job.completed>=0&&job.total>=job.completed&&typeof job.updatedAt==='string'&&Number.isFinite(Date.parse(job.updatedAt))&&(job.error==null||typeof job.error==='string')
}
export function layerProgress(job){
 return validPullView(job)&&isActivePull(job.state)&&job.total>0?Math.floor(job.completed/job.total*100):null
}

export function validPullHistory(rows){return Array.isArray(rows)&&rows.length<=30&&rows.every(validPullView)&&new Set(rows.map(j=>j.id)).size===rows.length}

export function summarizePullHistory(rows){
 const result={total:rows.length,active:0,succeeded:0,failed:0,uncertain:0}
 for(const row of rows){if(isActivePull(row.state))result.active++;else if(row.state==='SUCCEEDED')result.succeeded++;else if(row.state==='FAILED')result.failed++;else if(row.state==='INTERRUPTED')result.uncertain++}
 return result
}
