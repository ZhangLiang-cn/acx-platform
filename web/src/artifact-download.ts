import type {TaskArtifact,ArtifactFormat} from './task-artifact'
export function validArtifact(a:TaskArtifact,id:string,format:ArtifactFormat='TXT'){
 return !!a&&/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(id)&&a.taskId===id&&a.filename==='acx-result-'+id+'.'+format.toLowerCase()&&Number.isSafeInteger(a.bytes)&&a.bytes>=1&&a.bytes<=(['TXT','MD'].includes(format)?64000:2000000)&&Number.isSafeInteger(a.stepNo)&&a.stepNo>=1&&typeof a.createdAt==='string'&&a.createdAt.length>0&&/^[0-9a-f]{64}$/.test(a.sha256)
}
export function artifactFormat(filename:string):ArtifactFormat{
 if(filename.endsWith('.txt'))return 'TXT'
 if(filename.endsWith('.docx'))return 'DOCX'
 if(filename.endsWith('.xlsx'))return 'XLSX'
 if(filename.endsWith('.pptx'))return 'PPTX'
 if(filename.endsWith('.pdf'))return 'PDF'
 if(filename.endsWith('.md'))return 'MD'
 if(filename.endsWith('.zip'))return 'ZIP'
 throw Error('不支持的交付文件格式')
}
export async function verifyArtifact(a:TaskArtifact,blob:Blob){
 if(blob.size!==a.bytes)throw Error('下载字节数不一致')
 if(globalThis.crypto?.subtle){
  const digest=await crypto.subtle.digest('SHA-256',await blob.arrayBuffer())
  const actual=Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,'0')).join('')
  if(actual!==a.sha256)throw Error('浏览器文件指纹验证失败')
  return 'sha256' as const
 }
 return 'bytes' as const
}
export function saveArtifact(blob:Blob,filename:string){
 const url=URL.createObjectURL(blob)
 const anchor=document.createElement('a');anchor.href=url;anchor.download=filename;anchor.click();setTimeout(()=>URL.revokeObjectURL(url),1000)
}
