import {test,expect,type Page} from '@playwright/test';
import {mkdir} from 'node:fs/promises';
async function setup(page:Page, role:'STAFF'|'HR') {
  const user={id:'staff-tt02',role,companyId:role==='HR'?'company-a':null,fullName:'Hoàng Thu Hà',email:'staff@rikkeijobs.test',mustChangePassword:false};
  await page.addInitScript(user=>localStorage.setItem('rikkei-jobs-auth',JSON.stringify({state:{token:'test-token',user},version:0})),user);
  let placed=false;
  const settings={hideJob:false,hideBatch:false,total:1,historyCalls:0,cancelled:false,lastQ:"",lastPage:"",moreCandidates:false,hideCandidate:false,conflictOnPlace:false,pmUnavailableOnPlace:false,extraJobs:false,failCancel:false,slowPlacement:false,demandsDown:false,batchesDown:false,longNames:false,slowDemand:false,releaseDemand:null as null|(()=>void),releasePlacement:null as null|(()=>void)};
  await page.route('**/api/v1/**',async route=>{
    const path=new URL(route.request().url()).pathname;
    const headers={'Access-Control-Allow-Origin':'*','Access-Control-Allow-Headers':'Authorization,Content-Type','Access-Control-Allow-Methods':'GET,POST,OPTIONS'};
    if(route.request().method()==='OPTIONS')return route.fulfill({status:204,headers});
    let json:unknown=[];
    if(path.endsWith('/auth/me'))json=user;
    else if(path.endsWith('/internship-demands')){if(settings.demandsDown)return route.fulfill({status:503,headers,json:{code:'EXTERNAL_UNAVAILABLE',message:'Không tải được nhu cầu'}});if(settings.slowDemand)await new Promise<void>(resolve=>{settings.releaseDemand=resolve;});settings.lastQ=new URL(route.request().url()).searchParams.get('q')||'';settings.lastPage=new URL(route.request().url()).searchParams.get('page')||'';json={items:settings.hideJob?[]:[{jobId:'job-1',title:settings.longNames?'Thực tập Java '+ 'Phát triển phần mềm '.repeat(12):'Thực tập Java',companyName:settings.longNames?'Công ty A '+ 'Công nghệ và giải pháp '.repeat(8):'Công ty A',preferredBatch:'IOC-12',durationWeeks:12,waitingCandidateCount:placed?0:2},...(settings.extraJobs?[{jobId:'job-2',title:'Thực tập Frontend',companyName:'Rikkei Digital',durationWeeks:10,preferredBatch:'IOC-FE-2027-01',waitingCandidateCount:4},{jobId:'job-3',title:'Thực tập Kiểm thử phần mềm',companyName:'Công ty B',durationWeeks:8,waitingCandidateCount:0}]:[])],total:settings.total,page:1,size:20};}
    else if(path.endsWith('/candidates'))json={items:[...(!placed&&!settings.hideCandidate?[{userId:'user-2',applicationId:'app-2',fullName:'Trần Thị Bình'}]:[]),...(settings.moreCandidates?[{userId:'user-3',applicationId:'app-3',fullName:'Lê Minh Châu'}]:[])],total:settings.moreCandidates?((placed||settings.hideCandidate)?1:2):((placed||settings.hideCandidate)?0:1),page:1,size:20};
    else if(path.endsWith('/internship-batches')){if(settings.batchesDown)return route.fulfill({status:503,headers,json:{code:'EXTERNAL_UNAVAILABLE',message:'Không tải được đợt IOC'}});json=settings.hideBatch?[]:[{batchId:'IOC-12',batchName:'IOC tháng 12'}];}
    else if(path.endsWith('/internship-placements')&&route.request().method()==='POST') {
      if(settings.conflictOnPlace){placed=true;return route.fulfill({status:409,headers,json:{code:'CONFLICT',message:'Ứng viên đã được ghép bởi cán bộ khác'}});}
      if(settings.pmUnavailableOnPlace)return route.fulfill({status:503,headers,json:{code:'EXTERNAL_UNAVAILABLE',message:'PM tạm thời không khả dụng'}});
      if(settings.slowPlacement)await new Promise<void>(resolve=>{settings.releasePlacement=resolve;});
      expect(route.request().postDataJSON()).toEqual({jobId:'job-1',userId:'user-2',batchId:'IOC-12'});placed=true;json={id:'p1',status:'PLACED'};
     } else if(path.endsWith('/cancel')) {if(settings.failCancel)return route.fulfill({status:503,headers,json:{code:'EXTERNAL_UNAVAILABLE',message:'Không thể hủy lúc này'}});settings.cancelled=true;json={id:'p-history',status:'CANCELLED'};}
    else if(path.endsWith('/internship-placements')){
      settings.historyCalls++;
      const status=new URL(route.request().url()).searchParams.get('status');
      const item={id:'p-history',userId:'user-1',jobId:'job-1',fullName:'Nguyễn Văn An',jobTitle:'Thực tập Java',companyName:'Công ty A',batchName:'IOC tháng 12',batchId:'IOC-12',status:settings.cancelled?'CANCELLED':'PLACED',placedAt:'2026-12-08T01:00:00Z'};
      const items=status&&status!==item.status?[]:[item];json={items,total:items.length,page:1,size:20};
    }
    else if(path.endsWith('/companies/me/interns'))json={items:[
      {id:'p1',userId:'user-2',fullName:'Trần Thị Bình',jobTitle:'Thực tập Java',batchId:'IOC-12',batchName:'IOC tháng 12',mentorEmail:'mentor1@rikkeijobs.test',acceptedTaskCount:3,provisionalScore:8.5,progressStatus:'AVAILABLE'},
      {id:'p2',userId:'user-3',fullName:'Lê Minh Châu',jobTitle:'Thực tập Frontend',batchId:'IOC-12',acceptedTaskCount:0,provisionalScore:null,progressStatus:'AVAILABLE'},
      {id:'p3',userId:'user-4',fullName:'Phạm Văn Hoa',jobTitle:'Thực tập Kiểm thử',batchId:'IOC-12',acceptedTaskCount:null,provisionalScore:null,progressStatus:'NOT_SYNCED'},
    ],total:3,page:1,size:20};
    return route.fulfill({headers,json});
  });
  return settings;
}
test('STAFF selects hired candidate and IOC batch then places',async({page})=>{
  const settings=await setup(page,'STAFF');settings.moreCandidates=true;settings.extraJobs=true;settings.total=3;await page.goto('/staff/internship-placements');
  await page.getByRole('radio',{name:/Thực tập Java/}).check();
  await page.getByLabel('Ứng viên đã nhận việc').selectOption('user-2');
  await page.getByLabel('Đợt IOC').selectOption('IOC-12');
  await screenshots(page,'staff');
  await page.getByRole('button',{name:'Ghép vào đợt IOC',exact:true}).click();
  await expect(page.getByRole('status')).toContainText('Trần Thị Bình');
  await expect(page.getByLabel('Đợt IOC')).toHaveValue('IOC-12');
  await expect(page.getByLabel('Ứng viên đã nhận việc')).toHaveValue('');
  await page.getByLabel('Ứng viên đã nhận việc').selectOption('user-3');
  await expect(page.getByRole('button',{name:'Ghép vào đợt IOC'})).toBeEnabled();
});
test('HR sees placement progress instead of recruitment pipeline',async({page})=>{
  await setup(page,'HR');await page.goto('/hr/interns');
  await expect(page.getByRole('heading',{name:'Thực tập sinh của tôi'})).toBeVisible();
  await expect(page.getByText('Trần Thị Bình').filter({visible:true})).toBeVisible();
  await expect(page.getByText('8,50').filter({visible:true})).toBeVisible();
  await expect(page.getByText('Trang 1 / 1')).toBeVisible();
  await expect(page.getByText('3 thực tập sinh',{exact:true})).toBeVisible();
  await expect(page.getByRole('link',{name:'Xem chi tiết Trần Thị Bình'})).toHaveAttribute('href','/hr/interns/user-2');
  for (const width of [768,360]) {
    await page.setViewportSize({width,height:1000});
    await expect(page.getByText('8,50').filter({visible:true})).toBeVisible();
    await expect(page.getByText('0 task đã nghiệm thu').filter({visible:true})).toBeVisible();
    await expect(page.getByText('Chưa có điểm',{exact:true}).filter({visible:true})).toBeVisible();
    await expect(page.getByText('Chưa đồng bộ tiến độ').filter({visible:true})).toBeVisible();
    await expect(page.getByRole('link',{name:'Xem chi tiết Trần Thị Bình'})).toBeVisible();
    await expect.poll(()=>page.evaluate(()=>document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
  }
  await screenshots(page,'hr');
});

async function screenshots(page:Page,role:string){
  if(process.env.TT02_CAPTURE_SCREENSHOTS!=='1'||role==='hr')return;
  await mkdir('../docs/screenshots/TT-02',{recursive:true});
  for(const width of [360,768,1440]){
    await page.setViewportSize({width,height:1000});
    await page.addStyleTag({content:'nextjs-portal { display: none !important; }'});
    await page.screenshot({path:`../docs/screenshots/TT-02/${role}-${width}.png`,fullPage:true});
  }
}

for(const evicted of ['job','batch'] as const)test(`STAFF cannot submit after selected ${evicted} disappears on refresh`,async({page})=>{
  const fixture=await setup(page,'STAFF');await page.goto('/staff/internship-placements');
  await page.getByRole('radio',{name:/Thực tập Java/}).check();
  await page.getByLabel('Ứng viên đã nhận việc').selectOption('user-2');
  await page.getByLabel('Đợt IOC').selectOption('IOC-12');
  await expect(page.getByRole('button',{name:'Ghép vào đợt IOC',exact:true})).toBeEnabled();
  if(evicted==='job')fixture.hideJob=true;else fixture.hideBatch=true;
  await page.getByRole('button',{name:'Tải lại',exact:true}).click();
  await expect(page.getByText(evicted==='job'?'Chưa có nhu cầu thực tập đã duyệt.':'Chưa có đợt IOC để chọn.')).toBeVisible();
  if(evicted==='job')await expect(page.getByText('Chọn một nhu cầu để bắt đầu ghép ứng viên.')).toBeVisible();
  else await expect(page.getByRole('button',{name:'Ghép vào đợt IOC',exact:true})).toBeDisabled();
});
test('STAFF can return from an emptied second demand page',async({page})=>{
  const fixture=await setup(page,'STAFF');fixture.total=21;
  await page.goto('/staff/internship-placements');await page.getByRole('button',{name:'Trang sau',exact:true}).click();
  fixture.hideJob=true;fixture.total=20;
  await page.getByRole('button',{name:'Tải lại',exact:true}).click();
  await expect(page.getByText('Chưa có nhu cầu thực tập đã duyệt.')).toBeVisible();
  await expect(page.getByRole('button',{name:'Trang trước',exact:true})).toBeEnabled();
});

test('history loads on demand, shows names and confirms cancellation',async({page})=>{
  const settings=await setup(page,'STAFF');await page.goto('/staff/internship-placements');
  await expect(page.getByRole('radio',{name:/Thực tập Java/})).toBeVisible();
  expect(settings.historyCalls).toBe(0);
  await page.getByRole('tab',{name:'Lịch sử phân công'}).click();
  await expect(page.getByText('Nguyễn Văn An').filter({visible:true})).toBeVisible();
  await screenshots(page,'staff-history');
  await page.getByRole('button',{name:'Hủy phân công',exact:true}).filter({visible:true}).click();
  const dialog=page.getByRole('dialog');await expect(dialog).toContainText('Nguyễn Văn An');
  await expect(dialog).toContainText('Ứng viên vẫn thuộc đợt IOC');
  await screenshots(page,'staff-cancel');
  await page.keyboard.press('Escape');await expect(dialog).not.toBeVisible();
  await expect(page.getByRole('button',{name:'Hủy phân công',exact:true}).filter({visible:true})).toBeFocused();
  await page.getByRole('button',{name:'Hủy phân công',exact:true}).filter({visible:true}).click();
  settings.failCancel=true;
  await dialog.getByRole('button',{name:'Hủy phân công',exact:true}).click();
  await expect(dialog.getByRole('alert')).toContainText('Không thể hủy lúc này');
  settings.failCancel=false;
  await dialog.getByRole('button',{name:'Hủy phân công',exact:true}).click();
  await expect(dialog).not.toBeVisible();await expect(page.getByRole('heading',{name:'Lịch sử phân công',exact:true})).toBeFocused();await expect(page.getByRole('status')).toContainText('Nguyễn Văn An');
  await page.getByLabel('Trạng thái phân công').selectOption('CANCELLED');
  await expect(page.getByText('Đã hủy', {exact:true}).filter({visible:true})).toBeVisible();
});
test('search sends server q and resets demand pagination',async({page})=>{
  const settings=await setup(page,'STAFF');settings.total=21;
  await page.goto('/staff/internship-placements');await page.getByRole('button',{name:'Trang sau',exact:true}).click();
  await page.getByLabel('Tìm nhu cầu').fill('Java & Spring');await page.getByRole('button',{name:'Tìm kiếm',exact:true}).click();
  await expect.poll(()=>settings.lastQ).toBe('Java & Spring');await expect.poll(()=>settings.lastPage).toBe('1');
  await expect(page).toHaveURL(/q=Java/);
});

test('pending placement locks context until response',async({page})=>{
  const settings=await setup(page,'STAFF');settings.slowPlacement=true;
  await page.goto('/staff/internship-placements');await page.getByRole('radio',{name:/Thực tập Java/}).check();
  await expect(page.getByLabel('Đợt IOC')).toHaveValue('');
  await page.getByLabel('Ứng viên đã nhận việc').selectOption('user-2');await page.getByLabel('Đợt IOC').selectOption('IOC-12');
  await page.getByRole('button',{name:'Ghép vào đợt IOC'}).click();
  try {
    await expect(page.getByRole('button',{name:'Đang ghép…'})).toBeDisabled();
    await expect(page.getByRole('radio',{name:/Thực tập Java/})).toBeDisabled();
    await expect(page.getByRole('tab',{name:'Lịch sử phân công'})).toBeDisabled();
    await expect(page.getByLabel('Tìm nhu cầu')).toBeDisabled();
    await expect.poll(()=>!!settings.releasePlacement).toBe(true);
  } finally {settings.releasePlacement?.();}
  await expect(page.getByRole('status')).toContainText('Trần Thị Bình');
});

for(const state of ['empty','error','long'] as const)test(`STAFF handles ${state} content on mobile`,async({page})=>{
  const settings=await setup(page,'STAFF');settings.hideJob=state==='empty';settings.demandsDown=state==='error';settings.longNames=state==='long';
  await page.setViewportSize({width:360,height:1000});await page.goto('/staff/internship-placements');
  if(state==='empty')await expect(page.getByText('Chưa có nhu cầu thực tập đã duyệt.')).toBeVisible();
  else if(state==='error')await expect(page.getByRole('alert').filter({hasText:'Không tải được nhu cầu'})).toContainText('Không tải được nhu cầu');
  else {await page.getByRole('radio',{name:/Thực tập Java/}).check();await page.getByLabel('Ứng viên đã nhận việc').selectOption('user-2');await page.getByLabel('Đợt IOC').selectOption('IOC-12');}
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBe(true);
  await screenshots(page,`staff-${state}`);
});
test('STAFF cannot place while batch source fails and can retry',async({page})=>{
  const settings=await setup(page,'STAFF');settings.batchesDown=true;
  await page.goto('/staff/internship-placements');await page.getByRole('radio',{name:/Thực tập Java/}).check();
  await expect(page.getByRole('alert').filter({hasText:'Không tải được đợt IOC'})).toContainText('Không tải được đợt IOC');
  await expect(page.getByRole('button',{name:'Ghép vào đợt IOC'})).toBeDisabled();
  settings.batchesDown=false;await page.getByRole('button',{name:'Thử lại',exact:true}).click();
  await expect(page.getByLabel('Đợt IOC')).toBeEnabled();
});
test('STAFF shows demand loading without querying history',async({page})=>{
  const settings=await setup(page,'STAFF');settings.slowDemand=true;
  await page.goto('/staff/internship-placements');
  try {await expect(page.getByLabel('Đang tải nhu cầu')).toBeVisible();await expect.poll(()=>!!settings.releaseDemand).toBe(true);expect(settings.historyCalls).toBe(0);await screenshots(page,'staff-loading');}
  finally {settings.slowDemand=false;settings.releaseDemand?.();}
  await expect(page.getByRole('radio',{name:/Thực tập Java/})).toBeVisible();
});

test('search preserves a selection still present in results',async({page})=>{
  await setup(page,'STAFF');await page.goto('/staff/internship-placements');await page.getByRole('radio',{name:/Thực tập Java/}).check();
  await page.getByLabel('Ứng viên đã nhận việc').selectOption('user-2');await page.getByLabel('Đợt IOC').selectOption('IOC-12');
  await page.getByRole('button',{name:'Tìm kiếm',exact:true}).click();
  await expect(page.getByLabel('Ứng viên đã nhận việc')).toHaveValue('user-2');
  await page.getByLabel('Tìm nhu cầu').fill('Java');await page.getByRole('button',{name:'Tìm kiếm',exact:true}).click();
  await expect(page.getByLabel('Ứng viên đã nhận việc')).toHaveValue('user-2');await expect(page.getByLabel('Đợt IOC')).toHaveValue('IOC-12');
});
test('evicted candidate remains unselected when they reappear',async({page})=>{
  const settings=await setup(page,'STAFF');await page.goto('/staff/internship-placements');await page.getByRole('radio',{name:/Thực tập Java/}).check();
  await page.getByLabel('Ứng viên đã nhận việc').selectOption('user-2');await page.getByLabel('Đợt IOC').selectOption('IOC-12');
  settings.hideCandidate=true;await page.getByRole('button',{name:'Tải lại',exact:true}).click();
  await expect(page.getByText('Không có ứng viên đã nhận việc chờ ghép.')).toBeVisible();
  settings.hideCandidate=false;await page.getByRole('button',{name:'Tải lại',exact:true}).click();
  await expect(page.getByLabel('Ứng viên đã nhận việc')).toHaveValue('');
  await expect(page.getByRole('button',{name:'Ghép vào đợt IOC'})).toBeDisabled();
});
test('placement conflict refreshes eligibility while PM failure preserves choices',async({page})=>{
  const settings=await setup(page,'STAFF');await page.goto('/staff/internship-placements');await page.getByRole('radio',{name:/Thực tập Java/}).check();
  await page.getByLabel('Ứng viên đã nhận việc').selectOption('user-2');await page.getByLabel('Đợt IOC').selectOption('IOC-12');
  settings.pmUnavailableOnPlace=true;await page.getByRole('button',{name:'Ghép vào đợt IOC'}).click();
  await expect(page.getByRole('alert').filter({hasText:'PM tạm thời'})).toBeVisible();
  await expect(page.getByLabel('Ứng viên đã nhận việc')).toHaveValue('user-2');await expect(page.getByLabel('Đợt IOC')).toHaveValue('IOC-12');
  settings.pmUnavailableOnPlace=false;settings.conflictOnPlace=true;await page.getByRole('button',{name:'Ghép vào đợt IOC'}).click();
  await expect(page.getByText('Không có ứng viên đã nhận việc chờ ghép.')).toBeVisible();
  await expect(page.getByRole('alert').filter({hasText:'Ứng viên đã được ghép'})).toBeVisible();
});
test('Back and Forward restore committed workspace views',async({page})=>{
  await setup(page,'STAFF');await page.goto('/staff/internship-placements');await page.getByLabel('Tìm nhu cầu').fill('Java');
  await page.getByRole('button',{name:'Tìm kiếm',exact:true}).click();await expect(page).toHaveURL(/q=Java/);
  await page.getByRole('tab',{name:'Lịch sử phân công'}).click();await expect(page).toHaveURL(/tab=history/);
  await page.goBack();await expect(page.getByRole('tab',{name:'Ghép ứng viên'})).toHaveAttribute('aria-selected','true');await expect(page.getByLabel('Tìm nhu cầu')).toHaveValue('Java');
  await page.goForward();await expect(page.getByRole('tab',{name:'Lịch sử phân công'})).toHaveAttribute('aria-selected','true');
});
test('tablet history uses readable cards',async({page})=>{
  await setup(page,'STAFF');await page.setViewportSize({width:768,height:1000});await page.goto('/staff/internship-placements');
  await page.getByRole('tab',{name:'Lịch sử phân công'}).click();await expect(page.getByRole('article').filter({hasText:'Nguyễn Văn An'})).toBeVisible();
  await expect(page.getByRole('table',{name:'Phân công thực tập sinh'})).not.toBeVisible();
});
