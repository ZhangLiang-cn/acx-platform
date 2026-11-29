export type McpRuntimeState={paused:boolean,revision:number}
export type McpRuntimeEvent={revision:number,paused:boolean,note:string,createdAt:string}
export type McpRuntimeChange={paused:boolean,expectedRevision:number,confirmed:boolean,note:string}
export type McpRuntimeAccess={read:()=>Promise<McpRuntimeState>,history:()=>Promise<McpRuntimeEvent[]>,change:(value:McpRuntimeChange)=>Promise<McpRuntimeState>}
