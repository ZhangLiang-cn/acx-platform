export type DatasetItem={split:'DEV'|'HOLDOUT',question:string,expected:string}
export type DatasetSummary={id:string,title:string,fingerprint:string,createdAt:string,devCount:number,holdoutCount:number}
export type DatasetBatchRequest={modelId:string,maxOutputTokens:number,split:'DEV'|'HOLDOUT',offset:number,count:number,repeats:number}
export type DatasetBatchResult={datasetId:string,groupId:string,fingerprint:string,split:string,offset:number,count:number,repeats:number,batchIds:string[],maxCallAttempts:number,requestedOutputCap:number}

import type {PairedEvidence} from './model-evidence'
export type DatasetGroup={id:string,modelId:string,modelName:string,split:string,offset:number,budget:number,batches:number,createdAt:string}
export type DatasetRepeatReport={groupId:string,datasetFingerprint:string,repeats:{repeat:number,batchId:string,state:string,planned:number,linked:number,paired:PairedEvidence}[],pooled:PairedEvidence,distinctPlannedQuestions:number,fullyObservedQuestions:number,questionMeanDelta:number|null,status:string}

export type EvidenceGate={policy:string,eligible:boolean,checks:{code:string,passed:boolean}[],evidence:DatasetRepeatReport}
export type EvidenceReview={id:string,createdAt:string,decision:string,note:string,snapshot:EvidenceGate}
export type EvidenceReviewRequest={decision:'ACCEPT_EVIDENCE'|'REJECT_EVIDENCE',note:string}

export type BudgetDatasetBatchRequest={policyId:string,modelId:string,split:'DEV'|'HOLDOUT',offset:number,count:number}
export type BudgetDatasetBatchResult={batchId:string,datasetId:string,policyId:string,count:number,maxCallAttempts:number,requestedOutputCap:number}

export type BudgetBatchEvidence={batchId:string,policyId:string,modelId:string,fingerprint:string,split:string,offset:number,state:string,planned:number,valid:number,knownTokens:number,baselinePass:number,candidatePass:number,regressions:number,meanBaselineTokens:number|null,meanCandidateTokens:number|null,meanLatencyDelta:number|null,complete:boolean,holdoutReady:boolean,diagnostics:{improvements:number,regressions:number,tokenSavingsPercent:number|null,exactPairedP:number|null,checks:{code:string,passed:boolean}[],efficiency?:{latencyPairs:number,baselineTokensPerSuccess:number|null,candidateTokensPerSuccess:number|null,unitSuccessSavingsPercent:number|null},pairs?:BudgetPairDiagnostic[]}}
export type BudgetRepeatSummary={policyId:string,batches:number,eligibleBatches:number,worstPass:number|null,worstMeanTokens:number|null,comparable:boolean,exclusions?:{incomplete:number,missingUsage:number,regression:number,noSuccess:number,invalidMetrics:number}}
export type BudgetRecommendations={candidates:BudgetBatchEvidence[],pareto:BudgetBatchEvidence[],truncated:boolean,repeatSummaries:BudgetRepeatSummary[],repeatPareto:BudgetRepeatSummary[]}
export type BudgetSweepRequest={policyIds:string[],modelId:string,offset:number,count:number,repeats:number}
export type BudgetSweepPreview={repeats:number,batches:number,maxCallAttempts:number,requestedOutputCap:number,candidates:{policyId:string,title:string,batches:number,maxCallAttempts:number,requestedOutputCap:number}[]}
export type BudgetSweepGroup={id:string,modelId:string,fingerprint:string,planned:number,draft:number,ready:number,running:number,paused:number,completed:number,failed:number,cancelled:number,missing:number,maxCallAttempts:number,requestedOutputCap:number,createdAt:string,startedAt:string|null,batchIds:string[]}
export type BudgetSweepResult={groupId:string,batches:BudgetDatasetBatchResult[],maxCallAttempts:number,requestedOutputCap:number}
export type BudgetSweepStart={batchIds:string[],expectedCalls:number,expectedOutputCap:number,confirmed:boolean}
export type BudgetSweepStarted={batchIds:string[],queued:number,maxCallAttempts:number,requestedOutputCap:number}
export type BudgetDatasetAccess={groups:(id:string)=>Promise<BudgetSweepGroup[]>,start:(id:string,input:BudgetSweepStart)=>Promise<BudgetSweepStarted>,reports:(id:string)=>Promise<BudgetBatchEvidence[]>,recommend:(id:string,model:string,fp:string,offset:number,count:number)=>Promise<BudgetRecommendations>,preview:(id:string,input:BudgetSweepRequest)=>Promise<BudgetSweepPreview>,sweep:(id:string,input:BudgetSweepRequest)=>Promise<BudgetSweepResult>}

export type BudgetPairDiagnostic={ordinal:number,outcome:'BOTH_PASS'|'BOTH_FAIL'|'IMPROVEMENT'|'REGRESSION'|'UNVERIFIED',baselineTokens:string|null,candidateTokens:string|null,tokenDelta:string|null,baselineLatencyMs:number|null,candidateLatencyMs:number|null}
