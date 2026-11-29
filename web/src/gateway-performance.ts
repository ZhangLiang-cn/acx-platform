export type PerformanceGroup={location:'LOCAL'|'CLOUD',mode:'SYNC'|'STREAM',count:number,succeeded:number,failed:number,p50Ms:number|null,p95Ms:number|null,throughputSamples:number,outputTokensPerSecond:number|null,firstTextSamples:number,firstTextP95Ms:number|null}
export type PerformanceSnapshot={capacityPerGroup:number,asOf:string,groups:PerformanceGroup[]}
