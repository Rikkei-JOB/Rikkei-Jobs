import { randomUUID } from 'node:crypto';
import { lstat, mkdir, mkdtemp, readdir, readFile, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { isDeepStrictEqual } from 'node:util';
import { routeManager } from '../../edge/routes.mjs';
import { snapshot, validateBackup } from '../engine/backup.mjs';
import { dockerCommand, projectCommands, projectSpec, provision, java } from './project.mjs';
import { releaseReservation } from './capacity.mjs';

/** @import { Run, Resource } from './registry.mjs' */
/** @import { RouteHost } from '../../edge/routes.mjs' */
/** @import { Backup } from '../engine/backup.mjs' */
/** @typedef {Awaited<ReturnType<typeof commands>>} Commands */
/** @typedef {{Id:string, Name:string, service:string, State:{Running:boolean, ExitCode:number},
 * Internal:boolean, Containers: Record<string,{Name:string}>}} DockerResource */
const assets = ['mock','profile_files','company_uploads','recruitment_cvs'];
/** @type {Record<string,Record<string,string>>} */
const mounts = {
  postgres:{database:'/var/lib/postgresql/data'}, mock:{mock:'/campus'},
  runner:Object.fromEntries(assets.map(name => [name,'/data/'+name])),
  'profile-service':{profile_files:'/app/data/profile-files'},
  'company-service':{company_uploads:'/app/data/uploads'},
  'recruitment-service':{recruitment_cvs:'/app/data/cv-snapshots'},
};
const workers = new Set([...java,'web','mailhog']);
/** @param {unknown} valid */
const requireOwned = valid => { if (!valid) throw new Error('UNOWNED_PROJECT'); };
/** @param {string} output */
const lines = output => output ? output.split(/\r?\n/) : [];
/** @param {Run} run */
const metadata = ({lifecycle,state,...run}) => run;

/** @param {Run} run @param {RouteHost} host */
async function commands(run,host) {
  const project = projectSpec(run,host);
  requireOwned(isDeepStrictEqual(run.resources,project.resources));
  for (const dir of [host.stateDir,join(host.stateDir,'runs'),project.directory]) {
    requireOwned((await lstat(dir)).isDirectory());
  }
  return {project,...await projectCommands(project,host)};
}

// Match the exact inventory, including reverse attachments. Never use
// 'down --volumes' or project-label wildcards to delete a project.
/** @param {Pick<Commands,'project'|'docker'>} cmd */
async function inventory({project:p,docker},partial=false,edge=false) {
  const filter = 'label=com.docker.compose.project=' + p.name;
  /** @type {Record<string,DockerResource[]>} */
  const found = {};
  for (const type of ['container','network','volume']) {
    const expected = p.resources.filter(r => r.kind === type).map(r => r.name);
    const ids = lines(await docker([type,'ls',...(type === 'container' ? ['-a'] : []),
      '--filter',filter,'--format',type === 'container' ? '{{.Names}}' : '{{.Name}}']));
    requireOwned((partial || ids.length === expected.length) && ids.every(name => expected.includes(name)));
    const named = lines(await docker([type,'ls',...(type === 'container' ? ['-a'] : []),
      '--filter','name='+p.name,'--format',type === 'container' ? '{{.Names}}' : '{{.Name}}']));
    requireOwned(named.every(name => !expected.includes(name) || ids.includes(name)));
    const actual = ids.length ? JSON.parse(await docker([type,'inspect',...ids])) : [];
    for (const info of actual) {
      const labels = type === 'container' ? info.Config.Labels : info.Labels;
      requireOwned(labels?.['com.docker.compose.project'] === p.name &&
        Object.entries(p.labels).every(([key,value]) => labels[key] === value));
      if (type === 'container') {
        info.service = labels['com.docker.compose.service'];
        requireOwned(info.Name === '/' + p.name + '-' + info.service + '-1');
        const networks = Object.keys(info.NetworkSettings.Networks);
        requireOwned(networks.length === 1 && networks[0] === p.network);
        const expectedMounts = new Map(Object.entries(mounts[info.service] ?? {})
          .map(([name,path]) => [p.name+'_'+name,path]));
        for (const mount of info.Mounts) {
          if (mount.Type === 'volume') {
            requireOwned(expectedMounts.get(mount.Name) === mount.Destination && expectedMounts.delete(mount.Name));
          } else requireOwned(mount.Type === 'bind' && !mount.RW);
        }
        requireOwned(!expectedMounts.size);
      }
    }
    found[type]=actual;
  }
  const names = new Set(found.container.map(c => c.Name.slice(1)));
  for (const n of found.network) {
    requireOwned(n.Internal && Object.values(n.Containers ?? {}).every(c =>
      names.has(c.Name) || (edge && c.Name === p.name+'-edge')));
  }
  if (found.volume.length) {
    const attached = lines(await docker(['ps','-a','--format','{{.Names}}',
      ...found.volume.flatMap(v => ['--filter','volume='+v.Name])]));
    requireOwned(attached.every(name => names.has(name)));
  }
  return found;
}

/** @param {Commands} cmd @param {Run} run @param {string} action @param {Run} [target] */
async function inspect(cmd, run, action, target=undefined) {
  const receipt = JSON.parse(await readFile(join(cmd.project.directory,'catalog.json'),'utf8'));
  requireOwned(receipt.runId === run.runId && receipt.generation === run.generation);
  return JSON.parse(await cmd.runner('src/runs/verify.mjs',
    {run:{...metadata(run),baseline:receipt.baseline},catalog:receipt.catalog,action,target}));
}

/** @param {Pick<Commands,'docker'>} cmd @param {DockerResource[]} containers */
async function stop(cmd,containers) {
  const running = containers.filter(c => c.State.Running).map(c => c.Id);
  if (running.length) await cmd.docker(['stop','--timeout','65',...running]);
  if (!containers.length) return;
  const states = JSON.parse(await cmd.docker(['inspect',...containers.map(c => c.Id)]));
  // MailHog v1.0.1 terminates with exit 2 on SIGTERM.
  if (states.some((/** @type {{Id:string,State:{Running:boolean,OOMKilled:boolean,ExitCode:number}}} */ c) =>
    c.State.Running || c.State.OOMKilled || (![0,143].includes(c.State.ExitCode)
      && !(c.State.ExitCode === 2 && containers.some(old => old.Id === c.Id && old.service === 'mailhog'))))) {
    throw new Error('DRAIN_TIMEOUT');
  }
}

/** @param {Run} run @param {RouteHost} host */
export async function drain(run,host) {
  const cmd = await commands(run,host);
  const found = await inventory(cmd);
  await stop(cmd,found.container.filter(c => workers.has(c.service)));
}

/** @param {Run} run @param {RouteHost} host */
async function backup(run,host) {
  const cmd = await commands(run,host);
  const {container} = await inventory(cmd);
  requireOwned(container.every(c => workers.has(c.service) ? !c.State.Running : c.State.Running));
  const root = join(host.stateDir,'run-backups');
  await mkdir(root,{mode:0o700,recursive:true});
  requireOwned((await lstat(root)).isDirectory());
  const temp = await mkdtemp(join(host.stateDir,'.export-'));
  const attemptId = randomUUID();
  const pg = container.find(c => c.service === 'postgres')?.Id;
  const runner = container.find(c => c.service === 'runner')?.Id;
  if (!pg || !runner) throw new Error('MISSING_SERVICE');
  const dump = '/tmp/'+attemptId+'.dump';
  try {
    /** @type {Record<string,string>} */
    const volumes = {};
    for (const name of assets) {
      volumes[name]=join(temp,name);
      await cmd.docker(['cp',runner+':/data/'+name,volumes[name]]);
    }
    /** @type {import('../engine/backup.mjs').Sources['postgres']} */
    const postgres = async (mode,path) => {
      if (mode === 'dump') {
        await cmd.docker(['exec',pg,'pg_dump','-U',cmd.project.dbUser,'-Fc','-f',dump,'jobs']);
        await cmd.docker(['cp',pg+':'+dump,path]);
      } else {
        await cmd.docker(['exec',pg,'pg_restore','-f','/dev/null',dump]);
      }
    };
    const snapshotCampus = async () => Buffer.from(JSON.stringify(await inspect(cmd,run,'export')));
    return await snapshot({env:run.env,scopeId:run.runId,generation:run.generation,version:run.version,
      attemptId,backup:{root,metadata:metadata(run),volumes,postgres,snapshotCampus}});
  } finally {
    await rm(temp,{recursive:true,force:true});
    await cmd.docker(['exec',pg,'rm','-f',dump]);
  }
}

/** @param {Run} run @param {Resource[]} receipts @param {Backup} proof @param {RouteHost} host */
export async function retire(run,receipts,proof,host) {
  requireOwned(isDeepStrictEqual(run.resources,receipts));
  await validateBackup(proof,metadata(run));
  const project = projectSpec(run,host);
  requireOwned(isDeepStrictEqual(receipts,project.resources));
  // A crash after erasing credentials must not prevent a no-op retry.
  const cmd = {project,docker:(/** @type {string[]} */ args) => (host.docker ?? dockerCommand)({},args)};
  const found = await inventory(cmd,true);
  requireOwned(found.container.every(c => !workers.has(c.service) || !c.State.Running));
  await stop(cmd,found.container);
  if (found.container.length) await cmd.docker(['rm',...found.container.map(c => c.Id)]);
  for (const network of found.network) await cmd.docker(['network','rm',network.Id]);
  for (const volume of found.volume) await cmd.docker(['volume','rm',volume.Name]);
  const remaining = await inventory(cmd,true);
  requireOwned(Object.values(remaining).every(list => !list.length));
  try { releaseReservation(cmd.project); } catch (err) { if (!(err instanceof Error && 'code' in err && err.code === 'ENOENT')) throw err; }
  for (const dir of [host.stateDir,join(host.stateDir,'runs'),project.directory]) {
    requireOwned((await lstat(dir)).isDirectory());
  }
  await rm(join(cmd.project.directory,'private.json'),{force:true});
}

/** @param {string} path */
async function optionalStat(path) {
  try { return await lstat(path); } catch (error) {
    if (error instanceof Error && 'code' in error && error.code === 'ENOENT') return undefined;
    throw error;
  }
}

/** @param {RouteHost} host */
export function projectDriver(host) {
  return {
    ...routeManager(host),
    /** @param {Run} run @param {RouteHost['recordResources']} recordResources */
    provision:(run,recordResources) => provision(run,{...host,recordResources}),
    /** @param {Run} run */
    async resume(run) {
      const project = projectSpec(run,host);
      requireOwned(isDeepStrictEqual(project.resources,run.resources));
      requireOwned((await lstat(host.stateDir)).isDirectory());
      const parent = await optionalStat(join(host.stateDir,'runs'));
      requireOwned(!parent || parent.isDirectory());
      const directory = await optionalStat(project.directory);
      requireOwned(!directory || directory.isDirectory());
      const credentials = await optionalStat(join(project.directory,'private.json'));
      requireOwned(!credentials || credentials.isFile());
      if (!credentials) {
        // An interruption before credentials can leave an empty directory
        // or only the preparation journal. Never reuse unrelated files.
        if (directory) {
          const files = await readdir(project.directory,{withFileTypes:true});
          for (const file of files) {
            requireOwned(file.name === 'journal.jsonl' && file.isFile());
            const path = join(project.directory,file.name);
            requireOwned((await lstat(path)).nlink === 1);
            for (const line of lines((await readFile(path,'utf8')).trim())) {
              const event = JSON.parse(line);
              requireOwned(event.runId === run.runId && event.generation === run.generation && event.phase === 'prepare');
            }
          }
        }
        // Recheck labels and reserved names before allowing a fresh launch.
        const docker = (/** @type {string[]} */ args) => (host.docker ?? dockerCommand)({},args);
        const actual = await inventory({project,docker},true);
        requireOwned(Object.values(actual).every(list => !list.length));
        for (const [type,suffix] of [['container','-edge'],['network','-ingress']]) {
          requireOwned(!await docker([type,'ls',...(type === 'container' ? ['-a'] : []),
            '--filter','name=^/?'+project.name+suffix+'$','-q']));
        }
        // Recheck admission against fresh measurements. Another crash
        // between release and admission leaves the same empty intent.
        try { releaseReservation(project); } catch (error) {
          if (!(error instanceof Error && 'code' in error && error.code === 'ENOENT')) throw error;
        }
        await provision(run,{...host,recordResources:async () => {}},Boolean(directory));
        return;
      }
      const cmd = await commands(run,host);
      await inventory(cmd);
      const path = join(cmd.project.directory,'catalog.json');
      try {
        await readFile(path);
      } catch (err) {
        if (!(err instanceof Error && 'code' in err && err.code === 'ENOENT')) throw err;
        // Only a complete, isolated inventory may resume a failed seed.
        // The second registry returns the original receipt after a lost reply.
        const receipt = JSON.parse(await cmd.runner('src/runs/seed-project.mjs',run));
        requireOwned(receipt.runId === run.runId && receipt.generation === run.generation);
        await writeFile(path,JSON.stringify(receipt),{flag:'wx',mode:0o600,flush:true});
      }
    },
    /** @param {Run} run @param {string} action @param {Run} [target] */
    async check(run,action,target) {
      const cmd = await commands(run,host);
      await inventory(cmd,false,true);
      return inspect(cmd,run,action,target);
    },
    /** @param {Run} run */
    drain:run => drain(run,host),
    /** @param {Run} run */
    backup:run => backup(run,host),
    /** @param {Run} run @param {Resource[]} receipts @param {Backup} proof */
    retire:(run,receipts,proof) => retire(run,receipts,proof,host),
  };
}
