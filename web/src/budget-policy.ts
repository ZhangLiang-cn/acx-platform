export type BudgetPolicy={id:string,title:string,low:number,medium:number,high:number,createdAt:string}
export type BudgetCreate={title:string,low:number,medium:number,high:number}
export type BudgetSelection={activeId:string|null,revision:number,policy:BudgetPolicy|null}
export type BudgetSwitch={targetId:string|null,expectedRevision:number,experimentalConsent:boolean,note:string}
export type BudgetEvent={revision:number,previousId:string|null,activeId:string|null,note:string,createdAt:string}
