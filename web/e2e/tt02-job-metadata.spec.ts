import {test,expect} from '@playwright/test';
import {EMPTY_JOB_FORM,toJobPayload,jobFormSchema} from '../src/schemas/job.schema';
test('internship metadata survives save and is cleared for other job types',()=>{
  const input={...EMPTY_JOB_FORM,title:'IOC',type:'INTERNSHIP' as const,preferredBatch:'IOC-12',durationWeeks:'12'};
  const parsed=jobFormSchema.parse(input);
  expect(toJobPayload(parsed)).toMatchObject({preferredBatch:'IOC-12',durationWeeks:12});
  expect(toJobPayload({...parsed,type:'FULLTIME'})).toMatchObject({preferredBatch:null,durationWeeks:null});
  expect(jobFormSchema.safeParse({...input,durationWeeks:'0'}).success).toBe(false);
});
