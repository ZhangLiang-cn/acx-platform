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
