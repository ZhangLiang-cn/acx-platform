import type {TaskArtifact} from './task-artifact'
export function validArtifact(a:TaskArtifact,id:string){
 return a.taskId===id&&a.filename==='acx-result-'+id+'.txt'&&Number.isSafeInteger(a.bytes)&&a.bytes>=1&&a.bytes<=64000&&/^[0-9a-f]{64}$/.test(a.sha256)
}
export async function verifyArtifact(a:TaskArtifact,blob:Blob){
 if(blob.size!==a.bytes)throw Error('下载字节数不一致')
 if(globalThis.crypto?.subtle){
  const digest=await crypto.subtle.digest('SHA-256',await blob.arrayBuffer())
  const actual=Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,'0')).join('')
  if(actual!==a.sha256)throw Error('浏览器文件指纹验证失败')
 }
}
export function saveArtifact(blob:Blob,filename:string){
 const url=URL.createObjectURL(blob)
 const anchor=document.createElement('a');anchor.href=url;anchor.download=filename;anchor.click();setTimeout(()=>URL.revokeObjectURL(url),1000)
}
