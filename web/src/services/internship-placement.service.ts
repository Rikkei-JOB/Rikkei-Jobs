import {api} from './api';
import type {PlacementPage,InternshipDemand,PlacementCandidate,BatchOption,InternshipPlacement,CompanyIntern,PlacementHistoryItem} from '@/interface/internship-placement';
type Params={page:number;size?:number};
export const internshipPlacementService={
  demands:async(params:Params&{q?:string},signal?:AbortSignal)=>(await api.get<PlacementPage<InternshipDemand>>('/staff/internship-demands',{params,signal})).data,
  candidates:async(jobId:string,params:Params,signal?:AbortSignal)=>(await api.get<PlacementPage<PlacementCandidate>>(`/staff/internship-demands/${jobId}/candidates`,{params,signal})).data,
  batches:async(signal?:AbortSignal)=>(await api.get<BatchOption[]>('/staff/internship-batches',{signal})).data,
  placements:async(params:Params&{jobId?:string;status?:string},signal?:AbortSignal)=>(await api.get<PlacementPage<PlacementHistoryItem>>('/staff/internship-placements',{params,signal})).data,
  place:async(input:{jobId:string;userId:string;batchId:string})=>(await api.post<InternshipPlacement>('/staff/internship-placements',input)).data,
  cancel:async(id:string)=>(await api.post<InternshipPlacement>(`/staff/internship-placements/${id}/cancel`)).data,
  myInterns:async(params:Params,signal?:AbortSignal)=>(await api.get<PlacementPage<CompanyIntern>>('/companies/me/interns',{params,signal})).data,
};
