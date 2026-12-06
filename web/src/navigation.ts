// Single navigation registry: labels are presentation, ids preserve existing business routes.
export const groups=['工作空间','认知增强','能力中心','系统管理'] as const
export const navigation=[
 {id:'dashboard',label:'工作台',icon:'home',group:'工作空间'},
 {id:'chat',label:'智能对话',icon:'chat',group:'工作空间'},
 {id:'tasks',label:'任务中心',icon:'workflow',group:'工作空间'},
 {id:'context',label:'知识与记忆',icon:'book',group:'工作空间'},
 {id:'cognitive',label:'认知增强',icon:'brain',group:'认知增强'},
 {id:'evolution',label:'自主进化',icon:'evolution',group:'认知增强'},
 {id:'compare',label:'能力对照',icon:'compare',group:'认知增强'},
 {id:'lab',label:'评测实验室',icon:'flask',group:'认知增强'},
 {id:'history',label:'实验历史',icon:'history',group:'认知增强'},
 {id:'models',label:'模型中心',icon:'layers',group:'能力中心'},
 {id:'experts',label:'专家中心',icon:'expert',group:'能力中心'},
 {id:'skills',label:'技能中心',icon:'skill',group:'能力中心'},
 {id:'connectors',label:'连接器',icon:'plug',group:'能力中心'},
 {id:'tools',label:'工具中心',icon:'tool',group:'能力中心'},
 {id:'resources',label:'推理资源',icon:'cpu',group:'系统管理'},
 {id:'overview',label:'运行概览',icon:'grid',group:'系统管理'},
 {id:'traces',label:'运行监控',icon:'activity',group:'系统管理'},
 {id:'settings',label:'系统设置',icon:'settings',group:'系统管理'}
] as const
export const navigationIcons:Record<string,string>={
 home:'M3 10 12 3l9 7v10H3z M9 20v-7h6v7',
 chat:'M20 11a7 7 0 0 1-7 7H7l-4 3v-7a8 8 0 1 1 17-3Z',
 workflow:'M3 3h7v7H3z M14 14h7v7h-7z M6.5 10v7.5H14 M17.5 14V6.5H10',
 book:'M4 3h15v18H6a2 2 0 0 1-2-2z M8 3v18 M11 8h5 M11 12h5',
 brain:'M12 4a4 4 0 0 0-7 3 4 4 0 0 0-1 7 4 4 0 0 0 4 5c1 2 4 2 4-1V4z M12 4a4 4 0 0 1 7 3 4 4 0 0 1 1 7 4 4 0 0 1-4 5c-1 2-4 2-4-1 M7 8l2 2 M15 10l2-2 M7 15h2 M15 15h2',
 evolution:'M3 12a9 9 0 1 1 5 8 M3 5v7h7 M12 16V8m-3 3 3-3 3 3',
 compare:'M4 5h6v14H4z M14 5h6v14h-6z M8 9h4 M12 15h4',
 flask:'M9 3h6 M10 3v7l-6 9a1 1 0 0 0 1 2h14a1 1 0 0 0 1-2l-6-9V3 M7 15h10',
 history:'M3 12a9 9 0 1 0 3-7 M3 3v6h6 M12 7v6l4 2',
 database:'M20 5.5C20 7.4 16.4 9 12 9S4 7.4 4 5.5 7.6 2 12 2s8 1.6 8 3.5ZM4 5.5v13C4 20.4 7.6 22 12 22s8-1.6 8-3.5v-13 M4 12c0 2 3.6 3.5 8 3.5s8-1.5 8-3.5',
 reason:'M12 2a3 3 0 1 0 0 6 3 3 0 0 0 0-6 M6 15a3 3 0 1 0 0 6 3 3 0 0 0 0-6 M18 15a3 3 0 1 0 0 6 3 3 0 0 0 0-6 M10.5 7.7 7.5 15 M13.5 7.7l3 7.3 M9 18h6',
 shield:'M12 22s7-3.5 7-10V5l-7-3-7 3v7c0 6.5 7 10 7 10Z M9 11l2 2 4-4',
 document:'M6 3h9l4 4v14H6z M15 3v5h4 M9 12h7 M9 16h7',
 attachment:'m20.5 11.5-8.4 8.4a5 5 0 0 1-7.1-7.1l9.3-9.3a3 3 0 0 1 4.2 4.3l-9.2 9.2a1 1 0 0 1-1.5-1.5l8.4-8.4',
 send:'M22 2 7 14l-3 7 6-6 6 7 6-20ZM22 2 2 8l5 6',
 layers:'M12 3 3 8l9 5 9-5z M3 12l9 5 9-5 M3 16l9 5 9-5',
 expert:'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8 M4 21v-2a8 8 0 0 1 16 0v2 M15 16l2 2 4-4',
 skill:'M3 7h6V4h5v3h7v6h-3v4h3v4H3v-6h3v-4H3z',
 plug:'M8 3v5m8-5v5 M5 8h14v3a7 7 0 0 1-7 7v3 M5 11a7 7 0 0 0 7 7',
 tool:'M14 6a5 5 0 0 0-6 6L3 17l4 4 5-5a5 5 0 0 0 6-6l-3 3-4-4z',
 cpu:'M6 6h12v12H6z M9 9h6v6H9z M9 2v4m6-4v4M9 18v4m6-4v4M2 9h4m-4 6h4m12-6h4m-4 6h4',
 grid:'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
 activity:'M3 12h4l3-7 4 14 3-7h4',
 settings:'M10 3h4l1 3 3 1 3 3v4l-3 3-3 1-1 3h-4l-1-3-3-1-3-3v-4l3-3 3-1z M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6'
}
export type Feature={id:string,title:string,description:string,status:'已接通'|'部分接通'|'待开发',route?:string,action?:string,scope:string[]}
export const cognitiveFeatures:Feature[]=[
 {id:'self',title:'自我认知',description:'维护模型能力画像、当前限制和可用资源，明确模型能做什么。',status:'部分接通',route:'models',action:'查看能力档案',scope:['模型能力档案','能力缺口识别','运行边界与自我状态']},
 {id:'goals',title:'目标管理',description:'将用户目标转成有约束、可核验的执行计划。',status:'部分接通',route:'tasks',action:'进入任务中心',scope:['目标与约束','计划审批','目标偏离检测']},
 {id:'orchestration',title:'思维调度',description:'按任务难度选择模型、技能和推理路径。',status:'部分接通',route:'chat',action:'使用认知增强',scope:['任务复杂度','模型路由','推理路径编排']},
 {id:'meta',title:'元认知',description:'评估推理结果的可靠性、信息缺口和资源消耗。',status:'部分接通',route:'compare',action:'运行能力对照',scope:['不确定性表达','输出结构验证','独立结果核验']},
 {id:'reflection',title:'自主反思',description:'在预算内复核初稿并修正发现的问题。',status:'已接通',route:'chat',action:'进入深度反思',scope:['深度反思','自适应反思','初稿与复核结果保护']},
 {id:'memory',title:'记忆演化',description:'维护可检索、有版本和时效限制的长期记忆。',status:'部分接通',route:'context',action:'管理记忆',scope:['记忆候选','冲突审查','版本和生命周期']},
 {id:'experience',title:'经验复用',description:'将经过验证的经验用于相似任务，避免重复消耗。',status:'部分接通',route:'skills',action:'查看技能库',scope:['文本技能复用','经验关联','适用范围验证']},
 {id:'learning',title:'自主学习',description:'从真实运行反馈中识别问题，生成、测试并审核改进候选。',status:'部分接通',route:'evolution',action:'查看自主进化',scope:['反馈归因','隔离对照','人工晋级与回滚']},
 {id:'hallucination',title:'幻觉治理',description:'通过证据检索、引用核验和输出检查降低未经支持的结论。',status:'部分接通',route:'context',action:'管理证据资料',scope:['知识检索','引用检查','事实一致性验证']},
 {id:'efficiency',title:'资源优化',description:'约束推理预算、并发和缓存，评估每次成功任务的资源开销。',status:'部分接通',route:'resources',action:'查看推理资源',scope:['输出预算','并发与缓存','真实成本对照']}
]
export const hubFeatures:Record<string,Feature[]>={
 experts:[
  {id:'catalog',title:'专家目录',description:'集中管理专业角色、专业知识和适用任务。',status:'待开发',scope:['专家名称与角色','专业领域','专家能力版本']},
  {id:'expert-config',title:'专家配置',description:'为专家配置模型、技能、知识与执行权限。',status:'待开发',scope:['模型绑定','技能组合','权限边界']},
  {id:'expert-test',title:'专家评测',description:'以任务样本验证专家能力与稳定性。',status:'待开发',route:'lab',action:'使用现有评测实验室',scope:['专业基准','质量评估','版本对照']}
 ],
 connectors:[
  {id:'mcp',title:'远程工具连接',description:'管理已配置的远程连接器，查看发现、权限和执行记录。',status:'已接通',route:'tools',action:'进入工具中心',scope:['连接状态','工具发现','执行审批与审计']},
  {id:'api',title:'应用接口连接',description:'管理第三方应用接口与认证配置。',status:'待开发',scope:['连接器登记','凭据配置','接口授权']},
  {id:'data',title:'数据源连接',description:'统一管理文件、数据库和外部知识源。',status:'待开发',route:'context',action:'使用现有知识库',scope:['数据源目录','同步策略','访问范围']}
 ],
 resources:[
  {id:'pool',title:'模型资源池',description:'查看本地模型的驻留与并发状态。',status:'已接通',route:'models',action:'管理本地模型',scope:['本地资源','模型下载','驻留状态']},
  {id:'budget',title:'推理预算',description:'管理模型调用预算及成本估算。',status:'部分接通',route:'lab',action:'查看预算实验',scope:['输出上限','同预算评测','计价配置']},
  {id:'node',title:'计算节点',description:'规划多节点资源纳管及任务调度。',status:'待开发',scope:['节点登记','资源配额','分布式调度']},
  {id:'compression',title:'模型压缩',description:'评估量化模型、硬件开销及精度变化。',status:'待开发',scope:['量化基准','资源消耗','精度对照']}
 ],
 settings:[
  {id:'general',title:'平台配置',description:'集中管理基础配置与运行环境。',status:'部分接通',route:'models',action:'查看模型配置',scope:['模型端点','运行环境','系统偏好']},
  {id:'access',title:'账号与权限',description:'管理认证边界，后续扩展多租户及角色权限。',status:'部分接通',scope:['管理密钥','监控访问','用户与角色']},
  {id:'backup',title:'数据与备份',description:'查看数据存储和备份状态。',status:'部分接通',scope:['存储概览','备份信息','恢复管理']},
  {id:'audit',title:'日志与审计',description:'查询请求运行记录和异常。',status:'已接通',route:'traces',action:'查看运行监控',scope:['请求轨迹','异常记录','审计查询']},
  {id:'release',title:'版本与更新',description:'规划版本升级及变更记录管理。',status:'待开发',scope:['版本信息','升级检查','回滚管理']}
 ]
}
