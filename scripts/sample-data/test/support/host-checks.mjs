import assert from 'node:assert/strict';
import test from 'node:test';
import { mkdir, readdir, symlink, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { launch, readRelease } from '../../src/host.mjs';
import { verifyCampusFile } from '../../src/engine/backup.mjs';
import { java } from '../../src/runs/project.mjs';

const stateDir = process.env.TEST_DIR;
const digest = 'sha256:'+'c'.repeat(64);
const images = Object.fromEntries([...java,'web','mock'].map(name => [name,name+'@'+digest]));
const infrastructure = {runner:'node@'+digest,postgres:'postgres@'+digest,mailhog:'mailhog@'+digest};
const config = { env:'local',stateDir,project:'fixture',revision:'a'.repeat(40),releaseId:'release',
  version:'v1',seed:'sample',tool:'tool@'+digest,infrastructure,
  actors:[{subject:'alice',environments:['local'],permissions:['manage:run']}] };
const current = {images, git_sha:config.revision, release_id:config.releaseId,
  image_ids:Object.fromEntries(Object.keys(images).map(k=>[k,digest]))};
const put = (file,data) => writeFile(join(stateDir,file),JSON.stringify(data));

test('interrupted deploy, stale release, unpinned image and linked current block launch', async () => {
  await put('current.json',current);
  assert.equal((await readRelease(config)).images.runner,infrastructure.runner);
  await assert.rejects(readRelease({...config,env:'ec2'}),/HOST_UNSAFE/);
  await put('deployment.json',{phase:'applying',target:current});
  await assert.rejects(readRelease(config));
  await put('deployment.json',{phase:'complete',target:current});
  assert.equal((await readRelease(config)).images.runner,infrastructure.runner);
  await assert.rejects(readRelease({...config,revision:'b'.repeat(40)}));
  await assert.rejects(readRelease({...config,tool:'tool:latest'}));
  const other = join(stateDir,'other');
  await mkdir(other);
  await symlink(join(stateDir,'current.json'),join(other,'current.json'));
  await assert.rejects(readRelease({...config,stateDir:other}));
});

test('run preview needs no database, no registry or backup and trusts only installed subjects', async () => {
  const argv = ['seed','--env','local','--scope','run','--requestId','req','--scenario','UT-OFFER-01'];
  const before = await readdir(stateDir);
  assert.equal(await launch(config,argv,'alice'),0);
  assert.equal(await launch(config,argv,'bob'),2);
  assert.equal(await launch(config,[...argv,'--subject','alice'],'bob'),2);
  assert.deepEqual(await readdir(stateDir),before);
});

test('first Campus preview reads base without creating a pointer and rejects unsafe state', async () => {
  const {readCampusVersion} = await import('../../src/shared-tool.mjs');
  const dir = join(stateDir,'sample-catalog');
  const file = join(dir,'active.json');
  assert.equal(await readCampusVersion(file),'base');
  await mkdir(dir);
  assert.equal(await readCampusVersion(file),'base');
  assert.deepEqual(await readdir(dir),[]);
  const version = 'a'.repeat(64);
  await writeFile(file,JSON.stringify({version}));
  assert.equal(await readCampusVersion(file),version);
  await writeFile(file,JSON.stringify({version,pending:{}}));
  await assert.rejects(readCampusVersion(file),/INVALID_POINTER/);
  await writeFile(file,'{');
  await assert.rejects(readCampusVersion(file),SyntaxError);
  const link = join(dir,'link');
  await symlink(join(dir,'missing'),link);
  await assert.rejects(readCampusVersion(link),/INVALID_POINTER/);
  await assert.rejects(readCampusVersion(join(file,'child')),{code:'ENOTDIR'});
});

test('Campus snapshot must match disk and refuse links',async () => {
  const data = Buffer.from(JSON.stringify({catalog:{},rows:[{id:1}]}));
  await put('enrollments.json',[]);
  await assert.rejects(verifyCampusFile(stateDir,data));
  await put('enrollments.json',[{id:1}]);
  await verifyCampusFile(stateDir,data);
  await symlink(join(stateDir,'enrollments.json'),join(stateDir,'other','enrollments.json'));
  await assert.rejects(verifyCampusFile(join(stateDir,'other'),data));
});

test('the Campus lease can renew during a long backup and is never restored',async () => {
  const {snapshot} = await import('../../src/engine/backup.mjs');
  const {randomUUID} = await import('node:crypto');
  const root = join(stateDir,'backup');
  const volumes = Object.fromEntries(['profile_files','company_uploads','recruitment_cvs','mock']
    .map(key=>[key,join(stateDir,key)]));
  for (const dir of [root,...Object.values(volumes)]) await mkdir(dir);
  await mkdir(join(volumes.mock,'sample-catalog'));
  const renew = time=>put('mock/sample-catalog/lease.json',{expires:time});
  await renew(1);
  await put('mock/enrollments.json',[]);
  const receipt = await snapshot({env:'local',scopeId:'shared',generation:1,version:'v1',attemptId:randomUUID(),
    backup:{root,volumes,snapshotCampus:async()=>Buffer.from(JSON.stringify({catalog:{},rows:[]})),
      async postgres(mode,file) {
        if (mode === 'dump') await writeFile(file,'PGDMP');
        await renew(2);
      }}});
  assert.deepEqual(await readdir(join(receipt.root,'mock/sample-catalog')),[]);
});

test('stack checks allow online preview and require maintenance, internal ports and mocks for writes', async () => {
  const {inspectStack} = await import('../../src/shared-host.mjs');
  const cfg = {...config,maintenance:true,campusDir:'/catalog',proxyService:'caddy'};
  const release = {ids:current.image_ids};
  const env = {
    POSTGRES_HOST:'postgres',POSTGRES_DB:'fixture',POSTGRES_USER:'fixture',POSTGRES_PASSWORD:'fixture',
    INTERNAL_SERVICE_KEY:'fixture',LMS_SERVICE_KEY:'fixture',SERVICE_KEY:'fixture',
    SAMPLE_DATA_ENABLED:'true',LMS_SAMPLE_KEY:'fixture',LMS_SAMPLE_ENABLED:'true',
    LMS_STATE_FILE:'/campus/enrollments.json',LMS_PORTAL_ORIGIN:'https://example.test',
    LMS_PORTAL_HASH:'fixture',LMS_PORTAL_STAFF_HASH:'other',LMS_SAMPLE_DEV_TICKETS:'false',LMS_DEV_TICKETS_ENABLED:'false',
    MAIL_HOST:'mailhog',MAIL_PORT:'1025',MAIL_DEMO_HOST:'mailhog',MAIL_DEMO_PORT:'1025',
    MEET_PROVIDER:'mock',AI_PROVIDER:'mock',LMS_PM_URL:'http://mock:9000',RIKKEI_MEET_URL:'http://mock:9000',
    INTERVIEW_JOBS_ENABLED:'false',RECRUITMENT_OUTBOX_ENABLED:'false',JOB_AUTO_CLOSE_ENABLED:'false',
    SEARCH_WARM_ENABLED:'false',LEARNING_REFRESH_ENABLED:'false',
  };
  const stack = [...java,'mock','postgres','mailhog','caddy'].map(key=>({
    Config:{User:'10001:10001',Labels:{'com.docker.compose.project':'fixture','com.docker.compose.service':key},
      Env:Object.entries(env).map(parts=>parts.join('='))},State:{Running:true},HostConfig:{},
    NetworkSettings:{Networks:{'fixture_rikkei-network':{}},Ports:key==='caddy'?{'443/tcp':[{}]}:{}},Image:digest,
    Mounts:[{Type:'bind',RW:true,Destination:'/campus',Source:'/catalog'},{Destination:'/app/data/profile-files',Name:'fixture_profile_files'},
      {Destination:'/app/data/uploads',Name:'fixture_company_uploads'},
      {Destination:'/app/data/cv-snapshots',Name:'fixture_recruitment_cvs'}],
  }));
  const run = dryRun=>inspectStack(cfg,{dryRun},release,stack);
  assert.ok(run(true));
  assert.throws(()=>run(false));
  stack.at(-1).Config.Labels['com.docker.compose.service'] = 'nginx';
  assert.throws(()=>run(true));
  cfg.proxyService = 'nginx';
  assert.ok(run(true));
  assert.throws(()=>run(false));
  stack.pop();
  const mail = stack.find(c=>c.Config.Labels['com.docker.compose.service']==='mailhog');
  const ui = {HostIp:'127.0.0.1',HostPort:'8025'};
  const ports = {'1025/tcp':null,'8025/tcp':[ui]};
  mail.NetworkSettings.Ports = ports;
  assert.throws(()=>run(true));
  cfg.env = 'ec2';
  assert.ok(run(true));
  assert.ok(run(false));
  for (const invalid of [
    {'8025/tcp':[{...ui,HostIp:'0.0.0.0'}]},
    {'8025/tcp':[ui,{...ui,HostIp:'::'}]},
    {'8025/tcp':[{...ui,HostPort:'8026'}]},
    {...ports,'1025/tcp':[{...ui,HostPort:'1025'}]},
    {'1025/tcp':[ui]},
  ]) {
    mail.NetworkSettings.Ports = invalid;
    assert.throws(()=>run(true),/UNSAFE_DEPLOYMENT/);
    assert.throws(()=>run(false),/UNSAFE_DEPLOYMENT/);
  }
  mail.NetworkSettings.Ports = {};
  stack[0].NetworkSettings.Ports = ports;
  assert.throws(()=>run(true),/UNSAFE_DEPLOYMENT/);
  stack[0].NetworkSettings.Ports = {};
  cfg.env = 'local';
  const campus = stack.find(c=>c.Config.Labels['com.docker.compose.service']==='mock');
  campus.Config.User = '1000:1000';
  assert.throws(()=>run(false));
  campus.Config.User = '10001:10001';
  campus.Mounts[0].Source = '/stale';
  assert.throws(()=>run(true));
  campus.Mounts[0].Source = '/catalog';
  assert.ok(run(false));
  // Exercise the real compose command and its stdin boundary without a
  // daemon. The transport can neither see credentials on argv nor write
  // into the installation during a preview.
  const fixture = join(stateDir,'transport');
  await mkdir(fixture);
  await put('transport/containers.json',stack);
  const bin = join(fixture,'docker');
  await writeFile(bin,`#!/bin/sh
set -eu
dir=$(dirname "$0")
case "$1" in
  image) node -e 'console.log(JSON.stringify([...Array(13).fill({Id:"${digest}"}),{Config:{Labels:{"org.opencontainers.image.revision":"${config.revision}"}}}]))' ;;
  network) echo '[{"Labels":{"com.docker.compose.project":"fixture"},"Containers":${JSON.stringify(Object.fromEntries(stack.map((_,i)=>[i,{}])))}}]' ;;
  inspect) cat "$dir/containers.json" ;;
  compose)
    case "$*" in *"run --rm --pull never --no-deps -T --name sample-"*" tool") ;; *) exit 1 ;; esac
    case "$*" in *fixture*) exit 1 ;; esac
    node -e 'const input=JSON.parse(require("fs").readFileSync(0));
      if(input.argv.includes("--apply")||input.actor.subject!=="alice"||input.dbPassword!=="fixture")process.exit(1);
      console.log(JSON.stringify({phase:"preview",exitCode:0}))' ;;
  ps) exit 0 ;;
  *) exit 1 ;;
esac
`,{mode:0o700});
  const original = process.env.PATH;
  process.env.PATH = fixture+':'+original;
  try {
    const campusDir = join(stateDir,'campus');
    const backupDir = join(stateDir,'shared-backups');
    await mkdir(campusDir);
    await mkdir(backupDir);
    for (const container of stack) container.Mounts[0].Source = campusDir;
    await put('transport/containers.json',stack);
    const target = {...config,backupDir,campusDir,
      actors:[{subject:'alice',environments:['local'],permissions:['write:shared']}]};
    const before = await readdir(stateDir);
    assert.equal(await launch(target,['seed','--env','local'],'alice'),0);
    assert.deepEqual(await readdir(stateDir),before);
    assert.deepEqual(await readdir(backupDir),[]);
    assert.deepEqual(await readdir(campusDir),[]);
    for (const container of stack) container.Mounts[0].Source = '/catalog';
  } finally { process.env.PATH = original; }
  stack[1].NetworkSettings.Ports={'8081/tcp':[{}]};
  assert.throws(()=>run(false));
  stack[1].NetworkSettings.Ports={};
  stack[1].Config.Env.push('MAIL_HOST=external');
  assert.throws(()=>run(false));
});
