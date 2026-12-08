export interface PlacementPage<T> { items:T[];total:number;page:number;size:number }
export interface InternshipDemand { jobId:string;companyId:string;companyName:string;title:string;preferredBatch:string|null;durationWeeks:number|null;waitingCandidateCount:number }
export interface PlacementCandidate { applicationId:string;userId:string;fullName:string }
export interface BatchOption { batchId:string;batchName:string }
export interface InternshipPlacement { id:string;jobId:string;userId:string;applicationId:string;batchId:string;status:'PLACED'|'CANCELLED';placedBy:string;placedAt:string;cancelledBy:string|null;cancelledAt:string|null }
export interface PlacementHistoryItem extends InternshipPlacement {fullName:string;jobTitle:string;companyName:string;batchName:string}
export interface CompanyIntern extends InternshipPlacement {fullName:string;jobTitle:string;batchName:string|null;mentorEmail:string|null;acceptedTaskCount:number|null;provisionalScore:number|null;syncedAt:string|null;progressStatus:'AVAILABLE'|'NOT_SYNCED'|'UNAVAILABLE'}
