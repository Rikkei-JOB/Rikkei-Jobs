import { randomUUID } from 'node:crypto';
import { execFile } from 'node:child_process';
import { setTimeout as sleep } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';
import { relative } from 'node:path';
import { java, dockerCommand } from './runs/project.mjs';
import { checkedPath } from './host.mjs';

/** @import { Config, Release } from './host.mjs' */
/** @import { Request, Actor } from './types.mjs' */
const root = fileURLToPath(new URL('../', import.meta.url));
const mock = 'http://mock:9000';
/** @param {unknown} ok */
const safe = ok => { if (!ok) throw new Error('UNSAFE_DEPLOYMENT'); };
const internal = [...java,'mock','postgres','mailhog'];
const optional = ['db-manager','redis','rabbitmq','web'];
const assets = {
  profile_files:['profile-service','/app/data/profile-files'],
  company_uploads:['company-service','/app/data/uploads'],
  recruitment_cvs:['recruitment-service','/app/data/cv-snapshots'],
};

/** @param {Config} config @param {Request} req @param {Release} release @param {any[]} containers */
export function inspectStack(config, req, release, containers) {
  const proxy = config.proxyService ?? (config.env === 'ec2' ? 'nginx' : 'caddy');
  safe(proxy === 'nginx' || proxy === 'caddy');
  const services = new Map();
  for (const c of containers) {
    const labels = c.Config.Labels;
    const key = labels['com.docker.compose.service'];
    safe(labels['com.docker.compose.project'] === config.project && !services.has(key)
      && [...internal,...optional,proxy].includes(key) && c.State.Running && !c.State.Paused
      && c.HostConfig.NetworkMode !== 'host');
    if (release.ids[key]) safe(c.Image === release.ids[key]);
    if (!req.dryRun || key !== proxy) {
      for (const [port, bindings] of Object.entries(c.NetworkSettings.Ports ?? {})) {
        if (!bindings?.length) continue;
        // EC2 operators access the existing inbox over SSH. SMTP stays internal.
        safe(config.env === 'ec2' && key === 'mailhog' && port === '8025/tcp'
          && bindings.length === 1 && bindings[0].HostIp === '127.0.0.1' && bindings[0].HostPort === '8025');
      }
    }
    if (!req.dryRun) safe(key !== proxy && Object.keys(c.NetworkSettings.Networks).length === 1
      && c.NetworkSettings.Networks[config.project+'_rikkei-network']);
    services.set(key,c);
  }
  for (const key of internal) safe(services.has(key));
  /** @param {string} key @param {string} target */
  const mount = (key,target) => services.get(key).Mounts.find((/** @type {any} */ m)=>m.Destination === target);
  for (const [name,[key,target]] of Object.entries(assets)) {
    safe(mount(key,target)?.Name === config.project+'_'+name);
  }
  const bind = mount('mock','/campus');
  safe(bind?.Type === 'bind' && bind.RW && bind.Source === config.campusDir
    && services.get('mock').Config.User === '10001:10001');
  /** @param {string} key */
  function env(key) {
    return Object.fromEntries(services.get(key).Config.Env.map((/** @type {string} */ line)=>{
      const i = line.indexOf('=');
      return [line.slice(0,i),line.slice(i+1)];
    }));
  }
  const db = env('postgres');
  const campus = env('mock');
  const recruitment = env('recruitment-service');
  const identity = env('identity-service');
  const company = env('company-service');
  const key = identity.INTERNAL_SERVICE_KEY;
  safe(db.POSTGRES_USER && db.POSTGRES_PASSWORD && db.POSTGRES_DB && key && campus.SERVICE_KEY
    && campus.LMS_SAMPLE_KEY && campus.LMS_SAMPLE_ENABLED === 'true'
    && campus.LMS_STATE_FILE === '/campus/enrollments.json' && campus.LMS_PORTAL_ORIGIN
    && campus.LMS_PORTAL_HASH && campus.LMS_PORTAL_STAFF_HASH && campus.LMS_SAMPLE_DEV_TICKETS === 'false'
    && identity.LMS_DEV_TICKETS_ENABLED === 'false' && identity.LMS_SAMPLE_ENABLED === 'true'
    && campus.SERVICE_KEY === identity.LMS_SERVICE_KEY && campus.INTERNAL_SERVICE_KEY === key
    && recruitment.MEET_PROVIDER === 'mock' && recruitment.RIKKEI_MEET_URL === mock && recruitment.LMS_PM_URL === mock
    && env('ai-service').AI_PROVIDER === 'mock');
  for (const name of java.slice(1)) {
    const app = env(name);
    safe(app.POSTGRES_HOST === 'postgres' && app.POSTGRES_DB === db.POSTGRES_DB
      && app.INTERNAL_SERVICE_KEY === key && app.SAMPLE_DATA_ENABLED === 'true'
      && app.MAIL_HOST === 'mailhog' && app.MAIL_PORT === '1025'
      && app.MAIL_DEMO_HOST === 'mailhog' && app.MAIL_DEMO_PORT === '1025'
      && (!app.LMS_BASE_URL || app.LMS_BASE_URL === mock));
  }
  // A write window requires drained ingress (the operator stops the configured proxy)
  // and no asynchronous writers. Previews and verification remain online.
  if (!req.dryRun) safe(config.maintenance === true && recruitment.INTERVIEW_JOBS_ENABLED === 'false'
    && recruitment.RECRUITMENT_OUTBOX_ENABLED === 'false' && company.JOB_AUTO_CLOSE_ENABLED === 'false'
    && company.SEARCH_WARM_ENABLED === 'false' && env('learning-service').LEARNING_REFRESH_ENABLED === 'false');
  return {user:db.POSTGRES_USER,database:db.POSTGRES_DB,dbPassword:db.POSTGRES_PASSWORD,
    key,lmsKey:campus.SERVICE_KEY,catalogKey:campus.LMS_SAMPLE_KEY};
}

/** @param {string} project */
async function inspectNetwork(project) {
  const [network] = JSON.parse(await dockerCommand({},['network','inspect',project+'_rikkei-network']));
  safe(network.Labels['com.docker.compose.project'] === project);
  const ids = Object.keys(network.Containers);
  safe(ids.length >= internal.length);
  return JSON.parse(await dockerCommand({},['inspect',...ids]));
}

/** @param {Config} config @param {Actor} actor @param {string[]} argv @param {Request} req @param {Release} release */
export async function shared(config, actor, argv, req, release) {
  const {env,version,revision,seed,project,backupDir,campusDir,tool,password,requiredBytes,allowWrites} = config;
  for (const dir of [backupDir,campusDir]) await checkedPath(dir,true);
  safe(relative(backupDir,campusDir).startsWith('../') && relative(campusDir,backupDir).startsWith('../'));
  if (!req.dryRun) safe(typeof password === 'string' && password.length >= 16 && Buffer.byteLength(password) <= 72);
  if (env === 'ec2') {
    await promisify(execFile)('bash',['ops/check-campus.sh',config.stateDir,campusDir,project,
      config.proxyService ?? 'nginx'],{cwd:root,env:{PATH:process.env.PATH,HOME:process.env.HOME}});
  }
  const credentials = inspectStack(config,req,release,await inspectNetwork(project));
  const input = {argv,actor:{subject:actor.subject,permissions:actor.permissions,environments:actor.environments},
    env,version,revision,seed,password,requiredBytes,allowWrites,...credentials};
  const name = 'sample-'+randomUUID();
  const args = ['compose','--env-file','/dev/null','-f','compose.tool.yaml','-p',name,
    'run','--rm','--pull','never','--no-deps','-T','--name',name,'tool'];
  const vars = {PATH:process.env.PATH,HOME:process.env.HOME,SAMPLE_PROJECT:project,
    SAMPLE_CAMPUS:campusDir,SAMPLE_BACKUP:backupDir,SAMPLE_TOOL:tool};
  // Secrets stay on the private stdin pipe. No timeout killing the Docker
  // client during a long full build, and no raw Docker errors in the report.
  const result = await new Promise(resolve=>{
    const child = execFile('docker',args,{cwd:root,env:vars,maxBuffer:16777216},(error,out)=>{
      resolve({code:error?.code ?? 0,out});
    });
    child.stdin?.on('error',()=>{});
    child.stdin?.end(JSON.stringify(input));
  });
  // A lost Docker client does not imply the container exited. Keep the
  // deployment lock while its state is unknown, even if SSH disconnected.
  for (;;) {
    try {
      if (!await dockerCommand({},['ps','-aq','--filter','name=^/'+name+'$'])) break;
    } catch { /* daemon unavailable */ }
    await sleep(1000);
  }
  if (![0,2,3,4,5].includes(result.code) || !result.out.trim()) throw new Error('TOOL_FAILED');
  const report = JSON.parse(result.out);
  safe(report.exitCode === result.code);
  console.log(JSON.stringify(report));
  return result.code;
}
