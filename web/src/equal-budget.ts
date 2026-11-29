export type EqualBudgetRequest={modelId:string,question:string,expected:string,totalOutputBudget:number,consent:boolean}
export type Stage={output:string,outcome:string,passed:boolean,tokens:number|null,completionTokens:number|null,latencyMs:number,error:string|null}
export type EqualBudgetReport={protocol:string,modelId:string,configurationFingerprint:string,firstBudget:number,revisionBudget:number,perPathOutputCap:number,experimentOutputCap:number,attemptedCalls:number,initial:Stage,feedback:Stage|null,blind:Stage|null,experimentTokens:number|null,feedbackPathTokens:number|null,blindPathTokens:number|null,status:string}

export type EqualBudgetStored={id:string,createdAt:string,question:string,expected:string,report:EqualBudgetReport}
export type EqualBudgetSummary={id:string,createdAt:string,modelId:string,protocol:string,status:string,perPathOutputCap:number,attemptedCalls:number|null}
