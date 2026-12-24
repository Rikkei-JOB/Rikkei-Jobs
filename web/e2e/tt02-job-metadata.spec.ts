import {test,expect} from '@playwright/test';
import {EMPTY_JOB_FORM,toJobPayload,jobFormSchema} from '../src/schemas/job.schema';
test('internship metadata survives save and is cleared for other job types',()=>{
  const input={...EMPTY_JOB_FORM,title:'IOC',type:'INTERNSHIP' as const,preferredBatch:'IOC-12',durationWeeks:'12'};
  const parsed=jobFormSchema.parse(input);
  expect(toJobPayload(parsed)).toMatchObject({preferredBatch:'IOC-12',durationWeeks:12});
  expect(toJobPayload({...parsed,type:'FULLTIME'})).toMatchObject({preferredBatch:null,durationWeeks:null});
  expect(jobFormSchema.safeParse({...input,durationWeeks:'0'}).success).toBe(false);
  const switched=jobFormSchema.safeParse({...input,type:'FULLTIME',durationWeeks:'0',preferredBatch:'x'.repeat(101)});
  expect(switched.success).toBe(true);
  if(switched.success)expect(toJobPayload(switched.data)).toMatchObject({durationWeeks:null,preferredBatch:null});
});
