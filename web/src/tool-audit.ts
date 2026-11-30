export type ToolAuditBucket={kind:'LOCAL'|'MCP',total:number,completed:number,failed:number,p95Ms?:number|null}
export type ToolAuditSummary={hours:number,asOf:string,buckets:ToolAuditBucket[]}
