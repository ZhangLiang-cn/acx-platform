export type DatasetItem={split:'DEV'|'HOLDOUT',question:string,expected:string}
export type DatasetSummary={id:string,title:string,fingerprint:string,createdAt:string,devCount:number,holdoutCount:number}
export type DatasetBatchRequest={modelId:string,maxOutputTokens:number,split:'DEV'|'HOLDOUT',offset:number,count:number,repeats:number}
export type DatasetBatchResult={datasetId:string,fingerprint:string,split:string,offset:number,count:number,repeats:number,batchIds:string[],maxCallAttempts:number,requestedOutputCap:number}
