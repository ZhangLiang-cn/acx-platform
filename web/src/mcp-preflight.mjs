const own=(obj,key)=>Object.prototype.hasOwnProperty.call(obj,key)
const object=v=>v!==null&&typeof v==='object'&&!Array.isArray(v)
export function preflightMcp(raw,schema){
 let args,bytes=null
 try{args=JSON.parse(raw);bytes=new TextEncoder().encode(JSON.stringify(args)).length}catch{return {bytes,issues:['参数必须为有效的 JSON 对象']}}
 if(!object(args))return {bytes,issues:['参数必须为有效的 JSON 对象']}
 if(bytes>32768)return {bytes,issues:['工具参数超过 32 KiB']}
 const issues=[]
 function inspect(rule,value,path,depth){
  if(issues.length>=20)return
  if(depth>16){issues.push(path+'：参数嵌套过深');return}
  const type=rule.type
  const matches={object:object(value),array:Array.isArray(value),string:typeof value==='string',boolean:typeof value==='boolean',number:typeof value==='number'&&Number.isFinite(value),integer:typeof value==='number'&&Number.isInteger(value),null:value===null}
  if(type!=null&&(typeof type!=='string'||!own(matches,type)||!matches[type])){issues.push(path+'：类型不符合 Schema');return}
  if(object(value)){
   const props=object(rule.properties)?rule.properties:{}
   if(Array.isArray(rule.required))for(const key of rule.required){if(typeof key==='string'&&!own(value,key)&&issues.length<20)issues.push(path+'：缺少必填参数 '+key)}
   for(const [key,child] of Object.entries(value)){
    if(issues.length>=20)break
    const childRule=own(props,key)?props[key]:rule.additionalProperties
    if(childRule===false)issues.push(path+'.'+key+'：不允许的参数')
    else if(object(childRule))inspect(childRule,child,path+'.'+key,depth+1)
   }
  }
  if(Array.isArray(value)&&object(rule.items))for(let i=0;i<value.length&&issues.length<20;i++)inspect(rule.items,value[i],path+'['+i+']',depth+1)
 }
 if(object(schema))inspect(schema,args,'参数',0)
 return {bytes,issues}
}
