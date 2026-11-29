export function canonicalTag(name){if(typeof name!=='string')return null;const n=name.trim().toLowerCase();return n.lastIndexOf(':')>n.lastIndexOf('/')?n:n+':latest'}
export function localRegistration(models,name){const tag=canonicalTag(name);return tag===null?null:models.find(m=>m.type==='LOCAL'&&canonicalTag(m.name)===tag)??null}
export function ollamaEndpoint(endpoints){return endpoints.find(e=>e.type==='LOCAL'&&e.url==='http://ollama:11434/v1')??null}
