import { randomUUID } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { once } from 'node:events';
import bcrypt from 'bcryptjs';
import { withRunProjects } from './stack.mjs';
import { runRegistry } from '../../src/runs/registry.mjs';
import { routeManager } from '../../edge/routes.mjs';

await withRunProjects(2, async (projects, pool) => {
  const opened = [];
  try {
    for (const { run, host, project } of projects) {
      const actor = { subject: run.owner, environments: ['local'], permissions: ['read'] };
      const password = randomUUID();
      const hash = await bcrypt.hash(password, 10);
      const registry = runRegistry(pool, run.release);
      const routes = routeManager({ ...host, access: async () => ({
        actor, hash, run: await registry.get(actor, 'local', run.runId, 'open'),
      }) });
      const origin = await routes.publishRoute(run);
      opened.push(() => routes.unpublishRoute(run));
      const { SAMPLE_PASSWORD } = JSON.parse(await readFile(join(project.directory, 'private.json'), 'utf8'));
      const hr = run.snapshot.items.find(i => i.kind === 'hr').data;
      const candidate = run.snapshot.items.find(i => i.kind === 'candidate').data;
      process.send({ origin, owner: run.owner, password, business: SAMPLE_PASSWORD, hr, candidate });
    }
    if (process.connected) await once(process, 'disconnect');
  } finally {
    await Promise.all(opened.map(close => close()));
  }
});
