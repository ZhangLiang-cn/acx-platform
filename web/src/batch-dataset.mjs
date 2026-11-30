export function parseDataset(raw){
 if(typeof raw!=='string'||raw.length>400000||new TextEncoder().encode(raw).length>400000)throw new Error('测试集不能超过 400 KB')
 let rows
 try{rows=JSON.parse(raw)}catch{throw new Error('请输入有效的 JSON 数组')}
 if(!Array.isArray(rows)||rows.length<1||rows.length>10)throw new Error('每批须包含 1–10 道题')
 return rows.map((r,i)=>{
  if(!r||typeof r.question!=='string'||!r.question.trim()||r.question.length>8000)throw new Error('第 '+(i+1)+' 题：question 必须为 1–8000 字符的非空文本')
  if(typeof r.expected!=='string'||!r.expected.trim()||r.expected.length>2000)throw new Error('第 '+(i+1)+' 题：expected 必须为 1–2000 字符的非空文本')
  return {question:r.question,expected:r.expected,state:'PENDING'}
 })
}

// A prepared queue is an immutable execution snapshot, not the current editor draft.
export function isBatchQueueStale(rowCount,current,prepared){
 return rowCount>0&&(current.input!==prepared.input||current.model!==prepared.model||current.budget!==prepared.budget);
}
