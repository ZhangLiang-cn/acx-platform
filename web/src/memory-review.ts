export type MemoryReviewRequest={title:string,content:string,excludeId?:string}
export type MemoryReviewMatch={id:string,title:string,source:string,revision:number,reason:string,overlap:number,excerpt:string}
export type MemoryReviewReport={matches:MemoryReviewMatch[],reviewed:number,matching:number,truncated:boolean,method:string}
