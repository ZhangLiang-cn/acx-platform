export type ResidentModel={name:string,bytes:number,vramBytes:number|null,contextLength:number|null,expiresAt:string|null}
export type OllamaResidency={available:boolean,models:ResidentModel[],asOf:string,message:string|null}
