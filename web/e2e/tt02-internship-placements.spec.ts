import {test,expect,type Page} from '@playwright/test';
import {mkdir} from 'node:fs/promises';
async function setup(page:Page, role:'STAFF'|'HR') {
  const user={id:'staff-tt02',role,companyId:role==='HR'?'company-a':null,fullName:'Hoàng Thu Hà',email:'staff@rikkeijobs.test',mustChangePassword:false};
  await page.addInitScript(user=>localStorage.setItem('rikkei-jobs-auth',JSON.stringify({state:{token:'test-token',user},version:0})),user);
  let placed=false;
  const settings={hideJob:false,hideBatch:false,total:1};
  await page.route('**/api/v1/**',async route=>{
    const path=new URL(route.request().url()).pathname;
    const headers={'Access-Control-Allow-Origin':'*','Access-Control-Allow-Headers':'Authorization,Content-Type','Access-Control-Allow-Methods':'GET,POST,OPTIONS'};
    if(route.request().method()==='OPTIONS')return route.fulfill({status:204,headers});
    let json:unknown=[];
    if(path.endsWith('/auth/me'))json=user;
    else if(path.endsWith('/internship-demands'))json={items:settings.hideJob?[]:[{jobId:'job-1',title:'Thực tập Java',companyName:'Công ty A',waitingCandidateCount:placed?0:1}],total:settings.total,page:1,size:20};
    else if(path.endsWith('/candidates'))json={items:placed?[]:[{userId:'user-2',applicationId:'app-2',fullName:'Trần Thị Bình'}],total:placed?0:1,page:1,size:20};
    else if(path.endsWith('/internship-batches'))json=settings.hideBatch?[]:[{batchId:'IOC-12',batchName:'IOC tháng 12'}];
    else if(path.endsWith('/internship-placements')&&route.request().method()==='POST') {
      expect(route.request().postDataJSON()).toEqual({jobId:'job-1',userId:'user-2',batchId:'IOC-12'});placed=true;json={id:'p1',status:'PLACED'};
    } else if(path.endsWith('/internship-placements'))json={items:[],total:0,page:1,size:20};
    else if(path.endsWith('/companies/me/interns'))json={items:[{id:'p1',fullName:'Trần Thị Bình',batchId:'IOC-12',batchName:'IOC tháng 12',mentorEmail:'mentor1@rikkeijobs.test',acceptedTaskCount:3,provisionalScore:8.5,progressStatus:'AVAILABLE'}],total:1,page:1,size:20};
    return route.fulfill({headers,json});
  });
  return settings;
}
test('STAFF selects hired candidate and IOC batch then places',async({page})=>{
  await setup(page,'STAFF');await page.goto('/staff/internship-placements');
  await page.getByLabel('Nhu cầu thực tập').selectOption('job-1');
  await page.getByLabel('Ứng viên đã nhận việc').selectOption('user-2');
  await page.getByLabel('Đợt IOC').selectOption('IOC-12');
  await screenshots(page,'staff');
  await page.getByRole('button',{name:'Ghép',exact:true}).click();
  await expect(page.getByRole('status')).toContainText('Ghép thành công');
});
test('HR sees placement progress instead of recruitment pipeline',async({page})=>{
  await setup(page,'HR');await page.goto('/hr/interns');
  await expect(page.getByRole('heading',{name:'Thực tập sinh của tôi'})).toBeVisible();
  await expect(page.getByText('Trần Thị Bình').filter({visible:true})).toBeVisible();
  await expect(page.getByText('8,50').filter({visible:true})).toBeVisible();
  await page.setViewportSize({width:360,height:1000});
  await expect(page.getByText('8,50').filter({visible:true})).toBeInViewport({ratio:1});
  await screenshots(page,'hr');
});

async function screenshots(page:Page,role:string){
  await mkdir('../docs/design/tt02-internship-placements',{recursive:true});
  for(const width of [360,768,1440]){
    await page.setViewportSize({width,height:1000});
    await page.addStyleTag({content:'nextjs-portal { display: none !important; }'});
    await page.screenshot({path:`../docs/design/tt02-internship-placements/${role}-${width}.png`,fullPage:true});
  }
}

for(const evicted of ['job','batch'] as const)test(`STAFF cannot submit after selected ${evicted} disappears on refresh`,async({page})=>{
  const fixture=await setup(page,'STAFF');await page.goto('/staff/internship-placements');
  await page.getByLabel('Nhu cầu thực tập').selectOption('job-1');
  await page.getByLabel('Ứng viên đã nhận việc').selectOption('user-2');
  await page.getByLabel('Đợt IOC').selectOption('IOC-12');
  await expect(page.getByRole('button',{name:'Ghép',exact:true})).toBeEnabled();
  if(evicted==='job')fixture.hideJob=true;else fixture.hideBatch=true;
  await page.getByRole('button',{name:'Tải lại dữ liệu'}).click();
  await expect(page.getByText(evicted==='job'?'Chưa có nhu cầu thực tập đã duyệt.':'Chưa có đợt IOC để chọn.')).toBeVisible();
  await expect(page.getByRole('button',{name:'Ghép',exact:true})).toBeDisabled();
});
test('STAFF can return from an emptied second demand page',async({page})=>{
  const fixture=await setup(page,'STAFF');fixture.total=21;
  await page.goto('/staff/internship-placements');await page.getByRole('button',{name:'Trang sau',exact:true}).click();
  fixture.hideJob=true;fixture.total=20;
  await page.getByRole('button',{name:'Tải lại dữ liệu'}).click();
  await expect(page.getByText('Chưa có nhu cầu thực tập đã duyệt.')).toBeVisible();
  await expect(page.getByRole('button',{name:'Trang trước',exact:true})).toBeEnabled();
});
