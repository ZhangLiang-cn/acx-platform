export type ComparisonRequest={primaryId:string,verifierId:string,question:string,maxOutputTokens:number,consent:boolean}
export type ComparisonAttempt={modelId:string,content:string,outcome:string,tokens:number|null,latencyMs:number,error:string|null}
export type ComparisonResult={status:string,primary:ComparisonAttempt,verifier:ComparisonAttempt,totalTokens:number|null,attemptedDispatches:number}
