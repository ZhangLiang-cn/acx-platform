export type MemoryExtractionRequest={modelId:string,text:string,consent:boolean}
export type MemoryCandidate={line:number,content:string}
export type MemoryExtractionResult={status:string,candidates:MemoryCandidate[],tokens:number|null,latencyMs:number,dispatches:number,modelFingerprint:string}
