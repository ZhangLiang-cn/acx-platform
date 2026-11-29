export type BudgetPolicy={id:string,title:string,low:number,medium:number,high:number,createdAt:string}
export type BudgetCreate={title:string,low:number,medium:number,high:number}
export type BudgetSelection={activeId:string|null,revision:number,policy:BudgetPolicy|null}
export type BudgetSwitch={targetId:string|null,expectedRevision:number,experimentalConsent:boolean,note:string}
export type BudgetEvent={revision:number,previousId:string|null,activeId:string|null,note:string,createdAt:string}

export type BudgetTrialRequest={policyId:string,modelId:string,question:string,expected:string,consent:boolean}
export type BudgetTrialStage={output:string,outcome:string,passed:boolean,tokens:number|null,completionTokens:number|null,latencyMs:number,error:string|null}
export type BudgetTrialReport={protocol:string,modelId:string,configurationFingerprint:string,policy:BudgetPolicy,complexity:{level:string,score:number,reasons:string[],method:string},baselineCap:number,candidateCap:number,order:string,attemptedCalls:number,baseline:BudgetTrialStage,candidate:BudgetTrialStage,totalTokens:number|null,tokenDelta:number|null,status:string}
