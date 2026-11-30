export function inferenceBudget({mode,adaptive,budget,review,escalate}){
 const perCall=mode==='enhanced'&&adaptive===true?0:budget;
 const valid=['direct','enhanced'].includes(mode)&&!(mode==='enhanced'&&review&&escalate)&&([256,512,1024,2048].includes(perCall)||(mode==='enhanced'&&adaptive===true&&perCall===0));
 const calls=mode==='enhanced'&&(review||escalate)?2:1;
 return {perCall,calls,maxOutput:valid?(perCall||2048)*calls:null,valid};
}
export function inferenceBlockReason({uncertain,connected,prompt,budgetValid,routeBlocked,automatic,registered,requiresSharing,sharingConfirmed}){
 if(uncertain)return '上次请求结果未知，请先确认风险。';
 if(!connected)return '请先连接平台。';
 if(typeof prompt!=='string'||!prompt.trim())return '请输入任务描述。';
 if(prompt.length>16000)return '任务描述超过 16,000 字符。';
 if(!budgetValid)return '请选择有效的输出预算。';
 if(routeBlocked)return '暂无符合当前路由策略的候选模型。';
 if(!automatic&&!registered)return '请选择当前已注册的模型。';
 if(requiresSharing&&!sharingConfirmed)return '请确认资料共享授权。';
 return '';
}

/** Compare reported generation usage against the requested cap, not the billed cost. */
export function outputBudgetUsage(perCall,calls,completionTokens){
 if(!Number.isSafeInteger(perCall)||perCall<=0||!Number.isSafeInteger(calls)||calls<=0)return null;
 const limit=perCall*calls;
 if(!Number.isSafeInteger(limit))return null;
 const known=Number.isSafeInteger(completionTokens)&&completionTokens>=0;
 return {limit,used:known?completionTokens:null,percent:known?100*completionTokens/limit:null,overLimit:known&&completionTokens>limit};
}

export function attemptBudgetStatus(cap,completion){
 if(!Number.isSafeInteger(cap)||cap<=0)return null;
 if(!Number.isSafeInteger(completion)||completion<0)return 'UNKNOWN';
 return completion>cap?'EXCEEDED':'WITHIN';
}
