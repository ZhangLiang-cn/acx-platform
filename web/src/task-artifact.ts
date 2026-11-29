export type TaskArtifact={taskId:string,stepNo:number,filename:string,bytes:number,sha256:string,createdAt:string}
export type TaskArtifactAccess={ensure:(id:string)=>Promise<TaskArtifact>,download:(artifact:TaskArtifact)=>Promise<Blob>}

export type TaskArtifactEntry={artifact:TaskArtifact,title:string,modelName:string}
export type TaskArtifactPage={items:TaskArtifactEntry[],more:boolean,page:number}
export type ArtifactLibraryAccess={list:(query:string,page:number)=>Promise<TaskArtifactPage>,download:(artifact:TaskArtifact)=>Promise<Blob>}
