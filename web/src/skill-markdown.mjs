// Deliberately restricted SKILL.md front matter: plain or JSON-quoted single-line scalars.
export function parseSkillMarkdown(source){
 if(typeof source!=='string'||source.length>100000)throw Error('技能文件无效或过大');
 const lines=source.replace(/^\uFEFF/,'').replace(/\r\n?/g,'\n').split('\n');
 if(lines[0].trim()!=='---')throw Error('SKILL.md 缺少 YAML 头部');
 const end=lines.findIndex((line,i)=>i>0&&line.trim()==='---');
 if(end<0)throw Error('SKILL.md 头部未闭合');
 const fields=Object.create(null);
 for(const line of lines.slice(1,end)){
  if(!line.trim()||line.trimStart().startsWith('#'))continue;
  const m=/^([a-zA-Z][a-zA-Z0-9_-]*):\s*(.*?)\s*$/.exec(line);
  if(!m||Object.hasOwn(fields,m[1]))throw Error('仅支持无重复字段的单行 YAML 头部');
  let value=m[2];
  if(value.startsWith('"')){try{value=JSON.parse(value)}catch{throw Error('头部引号格式无效')}}
  else if(value.startsWith("'")&&value.endsWith("'"))value=value.slice(1,-1).replace(/''/g,"'");
  else if(/^[>|[\]{&*!]/.test(value))throw Error('暂不支持复杂 YAML 值');
  if(typeof value!=='string')throw Error('头部字段必须是文本');
  fields[m[1]]=value.trim();
 }
 const id=fields.name,description=fields.description,instructions=lines.slice(end+1).join('\n').trim();
 if(!/^[a-z0-9][a-z0-9-]{1,62}$/.test(id||'')||!description||description.length>1000||!instructions||instructions.length>12000)throw Error('SKILL.md 名称、描述或正文不符合 ACX 字段限制');
 return {id,name:id,description,instructions,format:'acx-text-skill',version:1};
}

/** Portable text-only export; ACX display names are not part of the standard identity. */
export function exportSkillMarkdown(skill){
 if(!skill||typeof skill.id!=='string'||!/^[a-z0-9][a-z0-9-]{1,62}$/.test(skill.id)||typeof skill.description!=='string'||!skill.description.trim()||skill.description.length>1000||typeof skill.instructions!=='string'||!skill.instructions.trim()||skill.instructions.length>12000)throw Error('技能字段不符合导出限制');
 const result=['---','name: '+skill.id,'description: '+JSON.stringify(skill.description.trim()),'---','',skill.instructions.trim(),''].join('\n');
 parseSkillMarkdown(result);
 return result;
}
