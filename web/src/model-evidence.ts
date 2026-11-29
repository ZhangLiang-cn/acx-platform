export type EvidenceSummary={total:number,valid:number,passed:number,mismatch:number,excluded:number,knownTokens:number,passRate:number|null,wilsonLower95:number|null,meanTokens:number|null,meanLatencyMs:number|null,evidenceLevel:string}
export type EvidenceProfile={modelId:string,modelName:string,direct:EvidenceSummary,enhanced:EvidenceSummary,retryControl:EvidenceSummary}
