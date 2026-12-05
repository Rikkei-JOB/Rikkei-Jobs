import { test, expect, type Page } from "@playwright/test";
import { chooseOption } from "./select-menu";
import { mkdirSync } from "node:fs";

test.use({ timezoneId: "America/New_York" });
const now="2030-01-01T00:00:00Z";
async function fixture(page: Page, selected=false, timeout: "committed" | "uncommitted" | null=null, conflict=false, completed=false) {
  await page.clock.install({ time: new Date(now) });
  const user={id:"hr",role:"HR",companyId:"company",fullName:"HR",mustChangePassword:false};
  await page.addInitScript(user=>localStorage.setItem("rikkei-jobs-auth",JSON.stringify({state:{token:"test",user},version:0})),user);
  let slots=[{id:"a",roundId:"round",proposalId:"p",startAt:"2030-01-02T02:00:00Z",endAt:"2030-01-02T03:00:00Z",status:"OPEN"},{id:"b",roundId:"round",proposalId:"p",startAt:"2030-01-02T07:00:30.123456Z",endAt:"2030-01-02T08:00:30.123456Z",status:"OPEN"},{id:"c",roundId:"round",proposalId:"p",startAt:"2030-01-03T03:00:00Z",endAt:"2030-01-03T04:00:00Z",status:"OPEN"}];
  let schedule: unknown=selected?{id:"schedule",roundId:"round",slotId:"a",startAt:slots[0].startAt,endAt:slots[0].endAt,status:"SCHEDULED",meetUrl:null}:null;
  if(selected)slots=slots.map(s=>({...s,status:s.id==="a"?"PICKED":"CANCELLED"}));
  let mutationId: string|null=null;
  const writes: Record<string,unknown>[]=[];
  await page.route("**/api/v1/**",route=>{
    const headers={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"Authorization,Content-Type","Access-Control-Allow-Methods":"GET,PUT,OPTIONS"};
    if(route.request().method()==="OPTIONS")return route.fulfill({headers,status:204});
    const path=new URL(route.request().url()).pathname;
    let json: unknown={};
    if(path.endsWith("/auth/me"))json=user;
    if(path.endsWith("/applications/app"))json={id:"app",jobId:"job",jobTitle:"Java Developer",companyId:"company",companyName:"Rikkei",candidate:{userId:"candidate",fullName:"Ứng viên"},status:"INTERVIEW",createdAt:now,rounds:[{id:"round",applicationId:"app",roundNo:1,name:"Kỹ thuật",interviewerEmail:"mentor@example.test",scheduledAt:null,result:completed?"PASS":"PENDING",score:null,note:null,slots,schedule,slotMutationId:mutationId}],roundRevisions:[],history:[],allowedTransitions:[],matchStatus:"UNAVAILABLE",offer:null};
    if(path.endsWith("/rounds/round/slots")&&route.request().method()==="PUT"){
      const body=route.request().postDataJSON();writes.push(body);
      if(conflict)return route.fulfill({headers,status:409,json:{message:"Lịch đã được ứng viên hoặc HR khác thay đổi."}});
      const shouldCommit=timeout!=="uncommitted"||writes.length>1;
      if(shouldCommit){
        const desired=body.slots.map((s:{id?:string;startAt:string;endAt:string},i:number)=>({...s,id:s.id||`new-${i}`,roundId:"round",proposalId:"new-p",status:"OPEN"}));
        slots=desired;mutationId=body.mutationId;schedule=null;
      }
      if(timeout&&writes.length===1)return route.abort("failed");
      json={proposalId:"new-p",roundId:"round",slots,mutationId};
    }
    return route.fulfill({headers,json});
  });
  await page.goto("/hr/recruitment/app?tab=interviews");
  await page.getByRole("button",{name:"Xem lịch",exact:true}).click();
  return writes;
}

test("batch manager computes Vietnam end time and saves edits once while retaining untouched IDs",async({page})=>{
  const writes=await fixture(page);
  const dialog=page.getByRole("dialog");
  await dialog.getByRole("button",{name:"Sửa",exact:true}).first().click();
  await chooseOption(dialog.getByLabel("Thời lượng khung 1",{exact:true}),"90");
  await expect(dialog.getByText(/Kết thúc lúc 10:30/)).toBeVisible();
  await dialog.getByRole("button",{name:"Xong",exact:true}).click();
  await dialog.getByRole("button",{name:"Xoá",exact:true}).first().click();
  await dialog.getByRole("button",{name:"Hoàn tác",exact:true}).click();
  expect(writes).toHaveLength(0);
  await dialog.getByRole("button",{name:"Lưu thay đổi",exact:true}).click();
  await expect.poll(()=>writes.length).toBe(1);
  expect(writes[0].slots).toEqual(expect.arrayContaining([{id:"a",startAt:"2030-01-02T02:00:00Z",endAt:"2030-01-02T03:30:00.000Z"},{id:"b",startAt:"2030-01-02T07:00:30.123456Z",endAt:"2030-01-02T08:00:30.123456Z"}]));
});

test("adding same-day slots and duplicating next-day slots stays local until save",async({page})=>{
  const writes=await fixture(page);const d=page.getByRole("dialog");
  await d.getByRole("button",{name:"Thêm khung cùng ngày",exact:true}).first().click();
  await expect(d.getByLabel("Ngày phỏng vấn khung 4",{exact:true})).toHaveValue("2030-01-02");
  await d.getByRole("button",{name:"Xong",exact:true}).click();
  await d.getByRole("button",{name:"Nhân bản",exact:true}).first().click();
  await expect(d.getByLabel("Ngày phỏng vấn khung 5",{exact:true})).toHaveValue("2030-01-03");
  await d.getByRole("button",{name:"Xong",exact:true}).click();
  await expect(d.getByRole("button",{name:"Thêm khung giờ",exact:true})).toBeDisabled();
  expect(writes).toHaveLength(0);
  await d.getByRole("button",{name:"Huỷ thay đổi",exact:true}).click();
  await expect(d.getByText("3 / 5 khung giờ",{exact:true})).toBeVisible();
});

test("deleting all slots requires an explicit second confirmation",async({page})=>{
  const writes=await fixture(page);const d=page.getByRole("dialog");
  for(let i=0;i<3;i++)await d.getByRole("button",{name:"Xoá",exact:true}).first().click();
  await d.getByRole("button",{name:"Lưu thay đổi",exact:true}).click();expect(writes).toHaveLength(0);
  await d.getByRole("button",{name:"Xác nhận xoá hết",exact:true}).click();
  await expect.poll(()=>writes.length).toBe(1);expect(writes[0]).toMatchObject({slots:[],confirmEmpty:true});
});

test("confirmed schedule changes need a reason and preserve the booking before save",async({page})=>{
  const writes=await fixture(page,true);const d=page.getByRole("dialog");
  await expect(d.getByText("Đã xác nhận",{exact:true})).toBeVisible();
  await d.getByRole("button",{name:"Đổi lịch phỏng vấn",exact:true}).click();
  await d.getByLabel("Ngày phỏng vấn khung 1",{exact:true}).fill("2030-01-04");
  await d.getByLabel("Lý do đổi lịch",{exact:true}).fill("Người phỏng vấn đổi lịch");
  await d.getByRole("checkbox",{name:/Lịch hiện tại chỉ bị huỷ/}).check();
  await d.getByRole("button",{name:"Xong",exact:true}).click();expect(writes).toHaveLength(0);
  await d.getByRole("button",{name:"Lưu thay đổi",exact:true}).click();
  await expect.poll(()=>writes.length).toBe(1);expect(writes[0]).toMatchObject({expectedScheduleId:"schedule",reason:"Người phỏng vấn đổi lịch"});
});

for(const outcome of ["committed","uncommitted"] as const)test(`timeout reconciliation handles ${outcome} without blindly retrying`,async({page})=>{
  const writes=await fixture(page,false,outcome);const d=page.getByRole("dialog");
  await d.getByRole("button",{name:"Sửa",exact:true}).first().click();await chooseOption(d.getByLabel("Thời lượng khung 1",{exact:true}),"90");
  await d.getByRole("button",{name:"Xong",exact:true}).click();await d.getByRole("button",{name:"Lưu thay đổi",exact:true}).click();
  await expect(d.getByRole("button",{name:"Lưu thay đổi",exact:true})).toBeDisabled();
  await d.getByRole("button",{name:"Kiểm tra lại kết quả",exact:true}).click();
  if(outcome==="committed")await expect(d).toHaveCount(0);
  else{await expect(d.getByRole("button",{name:"Lưu thay đổi",exact:true})).toBeEnabled();await d.getByRole("button",{name:"Lưu thay đổi",exact:true}).click();await expect.poll(()=>writes.length).toBe(2);}
});

test("clearing a stored time or entering a past date neither crashes nor silently deletes the slot",async({page})=>{
  const writes=await fixture(page);const d=page.getByRole("dialog");
  await d.getByRole("button",{name:"Sửa",exact:true}).first().click();
  await d.getByLabel("Ngày phỏng vấn khung 1").fill("");
  await d.getByRole("button",{name:"Lưu thay đổi",exact:true}).click();
  await expect(d.getByRole("alert")).toBeVisible();expect(writes).toHaveLength(0);
  await d.getByLabel("Ngày phỏng vấn khung 1").fill("2029-12-31");
  await d.getByRole("button",{name:"Lưu thay đổi",exact:true}).click();
  await expect(d.getByRole("alert")).toContainText("tương lai");expect(writes).toHaveLength(0);
});

test("stale save keeps the draft and blocks another write until the latest schedule is loaded",async({page})=>{
  const writes=await fixture(page,false,null,true);const d=page.getByRole("dialog");
  await d.getByRole("button",{name:"Sửa",exact:true}).first().click();await chooseOption(d.getByLabel("Thời lượng khung 1"),"90");
  await d.getByRole("button",{name:"Lưu thay đổi",exact:true}).click();
  await expect(d.getByRole("button",{name:"Tải lịch mới và bỏ bản nháp"})).toBeVisible();
  await expect(d.getByRole("button",{name:"Lưu thay đổi",exact:true})).toBeDisabled();
  await expect(d.getByLabel("Thời lượng khung 1")).toContainText("90 phút");expect(writes).toHaveLength(1);
});

test("completed rounds retain read-only schedule history without edit controls",async({page})=>{
  const writes=await fixture(page,true,null,false,true);const d=page.getByRole("dialog");
  await d.getByText(/Lịch sử khung giờ/).click();
  await expect(d.getByText("Đã huỷ",{exact:true}).first()).toBeVisible();
  for(const name of ["Thêm khung giờ","Đổi lịch phỏng vấn","Lưu thay đổi","Sửa","Xoá"])
    await expect(d.getByRole("button",{name,exact:true})).toHaveCount(0);
  expect(writes).toHaveLength(0);
});

for(const [name,width,height] of [["desktop",1440,1000],["tablet",834,1112],["mobile",390,844]] as const)test(`slot manager responsive ${name}`,async({page})=>{
  await page.setViewportSize({width,height});await fixture(page);const d=page.getByRole("dialog");
  await d.getByRole("button",{name:"Sửa",exact:true}).first().click();
  await chooseOption(d.getByLabel("Thời lượng khung 1"),"90");
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);
  const save=await d.getByRole("button",{name:"Lưu thay đổi",exact:true}).boundingBox();
  expect(save!.y+save!.height).toBeLessThanOrEqual(height);
  mkdirSync("../docs/design/interview-slot-manager",{recursive:true});
  await page.screenshot({path:`../docs/design/interview-slot-manager/${name}.png`,style:"nextjs-portal{display:none!important}"});
});
