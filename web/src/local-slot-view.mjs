export function localSlotView(s){
 if(!s||!Number.isSafeInteger(s.concurrencyLimit)||s.concurrencyLimit<1||s.concurrencyLimit>32||!Number.isSafeInteger(s.activeRequests)||s.activeRequests<0||s.activeRequests>s.concurrencyLimit)return null
 const limit=s.concurrencyLimit,occupied=s.activeRequests,free=limit-occupied
 const known=typeof s.maintenanceActive==='boolean'&&Number.isSafeInteger(s.inferenceSlots)&&Number.isSafeInteger(s.maintenanceSlots)&&s.inferenceSlots>=0&&s.maintenanceSlots>=0&&s.inferenceSlots+s.maintenanceSlots===occupied&&(s.maintenanceActive?s.inferenceSlots===0&&s.maintenanceSlots===limit:s.maintenanceSlots===0)
 if(!known&&['inferenceSlots','maintenanceSlots','maintenanceActive'].some(k=>k in s))return null
 return {limit,occupied,free,known,inference:known?s.inferenceSlots:null,maintenanceSlots:known?s.maintenanceSlots:null,maintenance:known&&s.maintenanceActive,status:!known?'占用类型未知':s.maintenanceActive?'维护中':occupied===limit?'额度已满':occupied?'推理占用':'空闲'}
}
