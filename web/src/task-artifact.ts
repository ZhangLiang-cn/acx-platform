export type TaskArtifact={taskId:string,stepNo:number,filename:string,bytes:number,sha256:string,createdAt:string}
export type TaskArtifactAccess={ensure:(id:string)=>Promise<TaskArtifact>,download:(artifact:TaskArtifact)=>Promise<Blob>}
