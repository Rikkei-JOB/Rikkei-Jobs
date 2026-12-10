import { test, expect, type Page } from "@playwright/test";
const cors={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"Authorization,Content-Type","Access-Control-Allow-Methods":"GET,POST,PUT,DELETE,OPTIONS"};
async function auth(page:Page,role="HR",companyId="company-a"){
  const user={id:"actor",fullName:"Người kiểm thử",email:"hr@example.test",role,companyId:role==="HR"?companyId:null,mustChangePassword:false};
  await page.addInitScript(user=>localStorage.setItem("rikkei-jobs-auth",JSON.stringify({state:{token:"test-token",user},version:0})),user);
  await page.route("**/api/v1/**",route=>{
    if(route.request().method()==="OPTIONS")return route.fulfill({status:204,headers:cors});
    if(new URL(route.request().url()).pathname.endsWith("/auth/me"))return route.fulfill({headers:cors,json:user});
    return route.fulfill({headers:cors,json:{}});
  });
}
const settings={enabled:true,clientId:"google-client",secretConfigured:true,ready:true,redirectUri:"http://127.0.0.1:3101/hr/company/google/callback",revision:1,credentialGeneration:1,updatedAt:"2026-12-10T00:00:00Z"};
const connected={status:"CONNECTED",email:"tuyendung@company-a.test",version:1,connectedAt:"2026-12-10T00:00:00Z",updatedAt:"2026-12-10T00:00:00Z"};
const adminApi="**/api/v1/recruitment/admin/integrations/google-oauth";
const hrApi="**/api/v1/recruitment/companies/me/integrations/google";
test("Admin cập nhật OAuth, không hiện lại secret",async({page})=>{
  await auth(page,"ADMIN");let saved:Record<string,unknown>|undefined;
  await page.route(adminApi,route=>{
    if(route.request().method()==="PUT"){saved=route.request().postDataJSON();return route.fulfill({headers:cors,json:{...settings,revision:2}});}
    return route.fulfill({headers:cors,json:settings});
  });
  await page.goto("/admin/google-oauth");
  await expect(page.getByRole("heading",{name:"Google OAuth",exact:true})).toBeVisible();
  await expect(page.getByLabel("Client Secret",{exact:true})).toHaveValue("");
  await page.getByLabel("Client Secret",{exact:true}).fill("synthetic-new-secret");
  await page.getByRole("button",{name:"Lưu cấu hình"}).click();
  await expect(page.getByRole("status").filter({hasText:"Đã lưu cấu hình"})).toBeVisible();
  expect(saved?.expectedRevision).toBe(1);expect(saved?.clientSecret).toBe("synthetic-new-secret");
  await expect(page.getByLabel("Client Secret",{exact:true})).toHaveValue("");
});
test("Staff không được vào cấu hình Admin hoặc kết nối HR",async({page})=>{
  await auth(page,"STAFF");let calls=0;
  await page.route(adminApi,route=>{calls++;return route.fulfill({headers:cors,json:settings});});
  await page.route(hrApi,route=>{calls++;return route.fulfill({headers:cors,json:connected});});
  await page.goto("/admin/google-oauth");await expect(page.getByText(/không có quyền/i).first()).toBeVisible();
  await page.goto("/hr/company/google");await expect(page.getByText(/không có quyền/i).first()).toBeVisible();expect(calls).toBe(0);
});
test("HR xem email và phải xác nhận trước khi ngắt",async({page})=>{
  await auth(page);let disconnected=false,deletes=0;
  await page.route(hrApi,route=>{
    if(route.request().method()==="DELETE"){deletes++;disconnected=true;return route.fulfill({status:204,headers:cors});}
    return route.fulfill({headers:cors,json:disconnected?{...connected,status:"NOT_CONNECTED",email:null,version:2}:connected});
  });
  await page.goto("/hr/company/google");await expect(page.getByText("tuyendung@company-a.test")).toBeVisible();
  await page.getByRole("button",{name:"Ngắt kết nối",exact:true}).click();expect(deletes).toBe(0);
  await page.getByRole("dialog").getByRole("button",{name:"Ngắt kết nối",exact:true}).click();
  await expect(page.getByRole("button",{name:"Kết nối Google",exact:true})).toBeVisible();expect(deletes).toBe(1);
});
test("Callback chỉ gửi code một lần và xóa query khỏi URL",async({page})=>{
  await auth(page);await page.addInitScript(()=>sessionStorage.setItem("company-google-oauth",JSON.stringify({state:"expected-state",actorId:"actor",companyId:"company-a",expiresAt:"2099-01-01T00:00:00Z"})));
  let completes=0;
  await page.route(hrApi+"/complete",route=>{completes++;expect(route.request().postDataJSON()).toEqual({code:"one-time-code",state:"expected-state"});return route.fulfill({headers:cors,json:connected});});
  await page.goto("/hr/company/google/callback?code=one-time-code&state=expected-state");
  await expect(page.getByRole("status").filter({hasText:"Đã kết nối Google"})).toBeVisible();
  expect(new URL(page.url()).search).toBe("");expect(completes).toBe(1);
  await page.reload();await expect(page.getByRole("alert").filter({hasText:"Phiên cấp quyền"})).toBeVisible();expect(completes).toBe(1);
});
test("Callback sai state không gọi API",async({page})=>{
  await auth(page);let completes=0;await page.route(hrApi+"/complete",route=>{completes++;return route.fulfill({headers:cors,json:connected});});
  await page.goto("/hr/company/google/callback?code=private-code&state=wrong");
  await expect(page.getByRole("alert").filter({hasText:"Phiên cấp quyền"})).toBeVisible();expect(completes).toBe(0);expect(new URL(page.url()).search).toBe("");
});
test("Giao diện HR trên mobile không tràn ngang",async({page})=>{
  await auth(page);await page.route(hrApi,route=>route.fulfill({headers:cors,json:connected}));
  for(const width of [360,768,1440]){
    await page.setViewportSize({width,height:900});await page.goto("/hr/company/google");
    await expect(page.getByRole("heading",{name:"Google Meet doanh nghiệp"})).toBeVisible();
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);
    await page.screenshot({path:`test-results/company-google-${width}.png`,fullPage:true});
  }
});

test("HR vẫn ngắt được kết nối khi nền tảng tắt OAuth",async({page})=>{
  await auth(page);
  await page.route(hrApi,route=>route.fulfill({headers:cors,json:{...connected,status:"PLATFORM_DISABLED",canDisconnect:true}}));
  await page.goto("/hr/company/google");
  await expect(page.getByText(/liên hệ Admin nền tảng/)).toBeVisible();
  await expect(page.getByRole("button",{name:"Ngắt kết nối",exact:true})).toBeVisible();
});

test("Xác nhận ngắt giữ phiên bản đã xem dù HR khác vừa thay tài khoản",async({page})=>{
  await auth(page);
  let latest={...connected},reads=0;
  await page.route(hrApi,route=>{
    if(route.request().method()==="DELETE"){
      expect(route.request().postDataJSON().expectedVersion).toBe(1);
      return route.fulfill({status:409,headers:cors,json:{code:"CONFLICT",message:"Kết nối đã thay đổi. Vui lòng tải lại."}});
    }
    reads++;return route.fulfill({headers:cors,json:latest});
  });
  await page.goto("/hr/company/google");
  await page.getByRole("button",{name:"Ngắt kết nối",exact:true}).click();
  latest={...connected,email:"recruiting-new@example.test",version:2};
  await page.clock.setFixedTime(new Date(Date.now()+61_000));
  await page.evaluate(()=>window.dispatchEvent(new Event("offline")));
  await page.evaluate(()=>window.dispatchEvent(new Event("online")));
  await expect.poll(()=>reads).toBeGreaterThan(1);
  await expect(page.getByText("recruiting-new@example.test",{exact:true})).toBeVisible();
  await expect(page.getByRole("dialog")).toContainText("tuyendung@company-a.test");
  await page.getByRole("dialog").getByRole("button",{name:"Ngắt kết nối",exact:true}).click();
  await expect(page.getByRole("alert").filter({hasText:"Kết nối đã thay đổi"})).toBeVisible();
});
