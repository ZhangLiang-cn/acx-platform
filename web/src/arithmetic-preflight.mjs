// Mirror the server's strict binary arithmetic grammar; this is a preflight hint only.
export function normalizeArithmeticInput(input){
 return input.replace(/[０-９]/g,c=>String(c.charCodeAt(0)-'０'.charCodeAt(0))).replace(/[＋－−＊／．＝　]/g,c=>({'＋':'+','－':'-','−':'-','＊':'*','／':'/','．':'.','＝':'=','　':' '})[c]||c)
}
export function isArithmeticCandidate(input){
 return typeof input==='string'&&input.length<=180&&/^(?:计算[：:]?[ \t\r\n\f\v]*)?[+-]?[0-9]{1,40}(?:\.[0-9]{1,30})?[ \t\r\n\f\v]*[+\-*/×÷][ \t\r\n\f\v]*[+-]?[0-9]{1,40}(?:\.[0-9]{1,30})?[ \t\r\n\f\v]*[=？?]?$/.test(normalizeArithmeticInput(input).replace(/^[ \t\r\n\f\v]+|[ \t\r\n\f\v]+$/g,''))
}
