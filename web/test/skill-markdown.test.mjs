import test from 'node:test';
import assert from 'node:assert/strict';
import {parseSkillMarkdown,exportSkillMarkdown} from '../src/skill-markdown.mjs';
test('imports BOM and CRLF with quoted Chinese description',()=>{
 const data=parseSkillMarkdown('\uFEFF---\r\nname: code-review\r\ndescription: "代码审查：检查边界"\r\n---\r\n# 指令\r\n检查代码');
 assert.equal(data.id,'code-review');
 assert.equal(data.description,'代码审查：检查边界');
 assert.equal(data.instructions,'# 指令\n检查代码');
});
test('exports and reimports multiline instructions and escaped descriptions',()=>{
 const skill={id:'data-analysis',name:'数据分析',description:'分析 "数据"\n检查异常',instructions:'# Steps\n- Validate data'};
 const result=parseSkillMarkdown(exportSkillMarkdown(skill));
 for(const key of ['id','description','instructions'])assert.equal(result[key],skill[key]);
 assert.equal(result.name,skill.id);
 assert.equal(result.version,1);
});
test('rejects missing, duplicate or unsupported structured fields',()=>{
 for(const source of ['# invalid','---\nname: test','---\nname: test\nname: other\ndescription: text\n---\nbody','---\nname: test\ndescription: |\n---\nbody','---\nname: test\ndescription: [one,two]\n---\nbody','---\nname: TEST\ndescription: text\n---\nbody','---\nname: test\ndescription: text\n---\n  '])assert.throws(()=>parseSkillMarkdown(source));
});
test('enforces instruction and description limits',()=>{
 assert.throws(()=>exportSkillMarkdown({id:'test',description:'a'.repeat(1001),instructions:'body'}));
 assert.throws(()=>parseSkillMarkdown('---\nname: test\ndescription: text\n---\n'+'x'.repeat(12001)));
});
