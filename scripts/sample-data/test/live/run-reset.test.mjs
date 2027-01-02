import test from 'node:test';
import assert from 'node:assert/strict';
import { request } from 'node:http';
import { randomUUID } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import bcrypt from 'bcryptjs';
import { withRunProjects } from '../support/stack.mjs';
import { executeRun, deliver } from '../../src/runs/lifecycle.mjs';
import { projectSpec, projectCommands } from '../../src/runs/project.mjs';
import { runRegistry } from '../../src/runs/registry.mjs';
import { routeManager } from '../../edge/routes.mjs';
import { buildTimeline } from '../../src/domain/calendar.mjs';

function session(origin) {
  let cookies = [], token;
  return async (path,body,expected=200,other=origin) => {
    const form = path === '/_sample';
    const headers = {Host:new URL(other).host,Origin:other,Cookie:cookies.join('; '),
      'Content-Type':form ? 'application/x-www-form-urlencoded' : 'application/json'};
    if (token) headers.Authorization = 'Bearer '+token;
    const res = await new Promise((resolve,reject) => {
      const req = request({hostname:'127.0.0.1',port:new URL(other).port,path,
        method:body?'POST':'GET',headers},resolve);
      req.on('error',reject).end(form ? new URLSearchParams(body).toString() : JSON.stringify(body));
    });
    for (const cookie of res.headers['set-cookie'] ?? []) cookies.push(cookie.split(';')[0]);
    const chunks = [];
    for await (const chunk of res) chunks.push(chunk);
    assert.equal(res.statusCode,expected,path);
    if (res.statusCode !== 200 && res.statusCode !== 201) return;
    const data = JSON.parse(Buffer.concat(chunks).toString());
    if (data.accessToken) token=data.accessToken;
    return data;
  };
}

async function offer(run,host,origin,secret) {
  const open = async () => {
    const call=session(origin);
    await call('/_sample',{subject:run.owner,password:secret},303);
    return call;
  };
  const {SAMPLE_PASSWORD:password} = JSON.parse(await readFile(join(projectSpec(run,host).directory,'private.json')));
  const items = buildTimeline(structuredClone(run.snapshot.items),run.anchor);
  const hr=await open();
  await hr('/api/v1/auth/login',{email:items.find(i => i.kind==='hr').data.email,password});
  const app=items.find(i => i.data.scenario==='UT-OFFER-01').data;
  const sent=await hr('/api/v1/recruitment/applications/'+app.id+'/offer',app.offerRequest,201);
  const candidate=await open();
  const account=items.find(i => i.kind==='candidate').data.lmsCode;
  const state=randomUUID().replaceAll('-','');
  const {callback}=await candidate('/lms-demo/authorize',{state,account,password,remember:false});
  const ticket=new URLSearchParams(new URL(callback).hash.slice(1)).get('ticket');
  await candidate('/api/v1/auth/sso',{ticket});
  return {hr,accept:async () => {
    const accepted=await candidate('/api/v1/recruitment/me/offers/'+sent.id+'/accept',{});
    assert.equal(accepted.status,'ACCEPTED');
  }};
}

test('reset and clean A while B keeps the same offer and session', {timeout:540000}, () =>
  withRunProjects(2,async (projects,pool) => {
    const [a,b]=projects;
    const password=randomUUID();
    const hash=await bcrypt.hash(password,10);
    const actor=run => ({subject:run.owner,environments:['local'],permissions:['read','manage:run']});
    const registry=runRegistry(pool,a.run.release);
    const host={...a.host,pool,release:a.run.release,version:'v2',
      withLock:async (_,work) => work(),withRouteLock:async work => work(),
      access:async run => ({actor:actor(run),hash,run:await registry.get(actor(run),'local',run.runId,'open')})};
    const routes=routeManager(host);
    const next={...a.run,generation:2};
    const project=projectSpec(next,host);
    projects.push({project,commands:() => projectCommands(project,host)});
    const call=async (action,dryRun=false) => executeRun(host,actor(a.run),{action,dryRun,runId:a.run.runId,
      scope:'run',env:'local',group:'all',size:'compact'});
    try {
      const origin=await routes.publishRoute(a.run);
      const other=await routes.publishRoute(b.run);
      const initial=await call('verify',true);
      assert.equal(initial.exitCode,0,JSON.stringify(initial.conflicts.slice(0,3)));
      const preview=await call('update',true);
      assert.equal(preview.exitCode,0,JSON.stringify(preview.conflicts.slice(0,3)));
      const first=await offer(a.run,host,origin,password);
      await first.accept();
      const second=await offer(b.run,host,other,password);
      assert.equal((await call('update',true)).exitCode,3);
      const after=await call('reset');
      assert.equal(after.exitCode,0,JSON.stringify(after.conflicts));
      assert.equal(after.generation,2);
      assert.equal(after.runId,a.run.runId);
      assert.notEqual(after.origin,origin);
      await first.hr('/api/v1/auth/me',undefined,401,after.origin);
      assert.equal(await deliver(host,actor(a.run),a.run,async () => assert.fail()),false);
      await offer(next,host,after.origin,password);
      const clean=await call('clean');
      assert.equal(clean.exitCode,0,JSON.stringify(clean.conflicts));
      assert.ok(clean.bytes>0);
      await second.accept();
    } finally {
      for (const run of [a.run,b.run,next]) await routes.unpublishRoute(run);
    }
  }));
