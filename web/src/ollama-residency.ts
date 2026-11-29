export type ResidentModel={name:string,bytes:number,vramBytes:number|null,contextLength:number|null,expiresAt:string|null}
export type ReleaseResult={outcome:'NOT_RESIDENT'|'RELEASED'|'STILL_RESIDENT'|'UNVERIFIED',snapshot:OllamaResidency}
export type OllamaResidency={available:boolean,models:ResidentModel[],asOf:string,message:string|null}
