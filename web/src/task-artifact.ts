export type ArtifactFormat='TXT'|'DOCX'|'XLSX'|'MD'|'ZIP'|'PPTX'|'PDF'
export type TaskArtifact={taskId:string,stepNo:number,filename:string,bytes:number,sha256:string,createdAt:string}
export type TaskArtifactAccess={ensure:(id:string)=>Promise<TaskArtifact>,variant:(id:string,format:ArtifactFormat)=>Promise<TaskArtifact>,download:(artifact:TaskArtifact)=>Promise<Blob>}

export type TaskArtifactEntry={artifact:TaskArtifact,title:string,modelName:string}
export type TaskArtifactPage={items:TaskArtifactEntry[],more:boolean,page:number}
export type ArtifactLibraryAccess={list:(query:string,page:number)=>Promise<TaskArtifactPage>,variant:(id:string,format:ArtifactFormat)=>Promise<TaskArtifact>,download:(artifact:TaskArtifact)=>Promise<Blob>}

export const artifactFormats:ReadonlyArray<{value:ArtifactFormat,label:string}>=[{value:'TXT',label:'TXT · 原始文本'},{value:'DOCX',label:'Word · DOCX'},{value:'XLSX',label:'Excel · XLSX'},{value:'PPTX',label:'PowerPoint · PPTX'},{value:'PDF',label:'PDF · A4 文档'},{value:'MD',label:'Markdown · 原始内容'},{value:'ZIP',label:'ZIP · 原文与校验清单'}]
