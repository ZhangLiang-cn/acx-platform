export type MemoryLifecycle={id:string,enabled:boolean,expiresAt:string|null,revision:number,status:string}
export type MemoryLifecycleUpdate={enabled:boolean,ttlDays:number|null,expectedRevision:number}
