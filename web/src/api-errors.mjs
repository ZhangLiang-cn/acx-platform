export const HTTP_HINTS=Object.freeze({
  400:'请求参数不合法，请检查输入。',
  401:'认证失败，请检查管理密钥。',
  402:'模型服务额度不足或需要付费，请检查供应商账户。',
  403:'访问被拒绝，请检查权限。',
  404:'请求的资源不存在，可能已被删除。',
  409:'资源状态已变化，请刷新后再操作。',
  408:'请求超时，服务端可能仍在处理，请先核实结果。',
  413:'提交内容超出服务端限制。',
  422:'请求内容无法处理，请检查字段和格式。',
  429:'请求过于频繁，请稍后再试。',
  500:'服务端执行失败，请查看日志。',
  502:'上游服务响应异常。',
  503:'服务暂不可用。',
  504:'上游响应超时，操作结果可能未知。'
});
export function responseError(status,data){
  const code=data?.error?.code;
  if(status===409&&code==='DUPLICATE_REQUEST') return '该请求编号已被占用，本次重复执行已拦截。请追踪原始请求，不要直接重新提交。';
  if(status===503&&code==='CLAIM_UNAVAILABLE') return '执行声明暂不可用，本次未发起模型推理；请先查询请求编号并检查数据库连接。';
  if(status===400&&code==='INVALID_REQUEST_ID') return '请求编号无效，重复执行防护未通过，未发起模型推理。';
  const detail=[data?.message,data?.error?.message,data?.detail].find(v=>typeof v==='string'&&v.trim());
  // Upstream detail can be English or omit the retry/charging warning.
  // Preserve existing Chinese validation messages, but never lose actionable guidance for critical failures.
  const hint=HTTP_HINTS[status];
  const critical=[402,408,429,503,504].includes(status);
  if(critical&&detail&&hint) return hint+' '+detail.trim();
  if(status>=500&&!hint){
    const fallback='服务端异常（HTTP '+status+'），请核实操作结果。';
    return detail?fallback+' '+detail.trim():fallback;
  }
  return detail?.trim()||hint||('请求失败（HTTP '+status+'）');
}
export function transportError(write,timeout,reading=false){
  if(timeout) return reading
    ? (write?'响应读取超时，操作结果未知，请先刷新核实。':'响应读取超时，请刷新。')
    : (write?'请求等待超时，服务端可能仍在执行或计费。请先刷新核实，不要直接重试。':'读取超时，请检查服务状态后刷新。');
  return write?'网络连接中断，操作结果未知。请刷新确认后再决定是否重试。':'无法连接 ACX 服务，请检查网络及服务运行状态。';
}
