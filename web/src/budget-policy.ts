export type BudgetPolicy={id:string,title:string,low:number,medium:number,high:number,createdAt:string}
export type BudgetCreate={title:string,low:number,medium:number,high:number}
export type BudgetSelection={activeId:string|null,revision:number,policy:BudgetPolicy|null}
export type BudgetSwitch={targetId:string|null,expectedRevision:number,experimentalConsent:boolean,note:string}
export type BudgetEvent={revision:number,previousId:string|null,activeId:string|null,note:string,createdAt:string}

export type BudgetTrialRequest={policyId:string,modelId:string,question:string,expected:string,consent:boolean}
export type BudgetTrialStage={output:string,outcome:string,passed:boolean,tokens:number|null,completionTokens:number|null,latencyMs:number,error:string|null}
export type BudgetTrialReport={protocol:string,modelId:string,configurationFingerprint:string,policy:BudgetPolicy,complexity:{level:string,score:number,reasons:string[],method:string},baselineCap:number,candidateCap:number,order:string,attemptedCalls:number,baseline:BudgetTrialStage,candidate:BudgetTrialStage,totalTokens:number|null,tokenDelta:number|null,status:string}

export type BudgetTrialStored={id:string,createdAt:string,question:string,expected:string,report:BudgetTrialReport}
export type BudgetTrialSummary={id:string,createdAt:string,modelId:string,configurationFingerprint:string,status:string,baselineCap:number,candidateCap:number}
export type BudgetTrialEvidence={attempts:number,observedPairs:number,inconclusive:number,distinctQuestions:number,conflictingQuestions:number,knownTokenPairs:number,candidateWins:number,baselineWins:number,accuracyDelta:number|null,meanTokenDelta:number|null,meanLatencyDelta:number|null,windowTruncated:boolean}
export type BudgetTrialAccess={list:(id:string,page:number)=>Promise<BudgetTrialSummary[]>,read:(id:string)=>Promise<BudgetTrialStored>,remove:(id:string)=>Promise<unknown>,evidence:(id:string,model:string,fingerprint:string)=>Promise<BudgetTrialEvidence>}

export type BudgetPilotState={modelId:string,policyId:string|null,fingerprint:string|null,revision:number}
export type BudgetPilotEvent={revision:number,policyId:string|null,fingerprint:string|null,note:string,createdAt:string}
export type BudgetPilotChange={modelId:string,expectedRevision:number,datasetId:string|null,firstBatch:string|null,secondBatch:string|null,consent:boolean,note:string}
export type BudgetPilotAccess={current:(model:string)=>Promise<BudgetPilotState>,history:(model:string)=>Promise<BudgetPilotEvent[]>,change:(input:BudgetPilotChange)=>Promise<BudgetPilotState>,datasets:()=>Promise<import('./evaluation-dataset').DatasetSummary[]>,reports:(dataset:string)=>Promise<import('./evaluation-dataset').BudgetBatchEvidence[]>}
