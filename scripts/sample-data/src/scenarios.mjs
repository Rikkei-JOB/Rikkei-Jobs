import { toposort } from './manifest.mjs';

/** @import { Manifest } from './types.mjs' */
const staff = 'shared/staff/0001';
const hr = 'demo/hr/0001';
const mentor = 'demo/mentor/0001';
const cv = 'demo/cv/0001';
const job = 'demo/job/0001';
const course = 'demo/course/0001';
const placement = ['demo/interview/0002', mentor, 'demo/course/0002'];
const board = [job, cv];
const learning = [cv, course];
const ai = ['demo/cv/0002', 'demo/job/0002'];

// Roots refer to the business manifest. The executor adds private assets,
// histories and SQL children only after selection. Catalog lookups remain
// in data.readOnlyRefs, never as writable items or cloned admin accounts.
/** @type {Record<string, string[]>} */
export const flows = {
  'NT-01': [cv, mentor, hr], 'NT-02': [cv, mentor, hr, 'testing/job/0001'], 'NT-05': [cv],
  'NT-08': [cv, mentor, hr], 'NT-11': [cv, mentor, hr], 'NT-12': [hr], 'NT-16': board,
  'HS-01': [cv], 'HS-02': [...learning, 'demo/course/0002'], 'HS-03': [cv], 'HS-04': [cv], 'HS-05': board,
  'DN-01': ['testing/hr/0002'], 'DN-02': board, 'DN-03': board,
  'DN-04': board, 'DN-05': [hr], 'DN-06': ai, 'DN-07': board,
  'UT-01': [job], 'UT-02': [], 'UT-03': board, 'UT-04': [], 'UT-05': [],
  'UT-06': ['demo/interview/0003', 'demo/interview/0004'], 'UT-07': [],
  'UT-OFFER-01': ['demo/interview/0001'], 'UT-OFFER-02': ['demo/interview/0002'],
  'UT-NOTIFICATIONS': ['demo/interview/0001'], 'DN-MEET': [hr, 'demo/interview/0003'],
  'DG-02': learning, 'DG-03': learning, 'DG-04': learning,
  'DT-01': learning, 'DT-02': learning, 'DT-03': learning, 'DT-04': learning,
  'TT-01': placement, 'TT-02': placement, 'TT-03': placement, 'TT-04': placement,
  'AI-01': ai, 'AI-02': ai, 'AI-03': ai, 'AI-04': ai, 'AI-05': ai,
};

/** @param {string} id @param {Manifest} manifest @returns {Manifest} */
export function scenario(id, manifest) {
  if (!Object.hasOwn(flows, id)) throw new Error('UNKNOWN_SCENARIO');
  const keys = new Set([staff, ...flows[id]]);
  const ordered = toposort(manifest.items);
  const demo = manifest.items.filter(i => i.group === 'demo');
  const profiles = demo.filter(i => i.kind === 'profile');
  if (id === 'NT-16') {
    for (const i of manifest.items) if (i.kind === 'profile') keys.add(i.key);
  }
  if (['DN-02','DN-07'].includes(id)) {
    for (const job of demo.filter(i => i.kind === 'job' && i.data.status !== 'APPROVED')) keys.add(job.key);
  }
  if (['HS-02','HS-05','DN-03','NT-16','UT-03'].includes(id)) {
    for (const item of [profiles.find(i => i.data.isPublic), profiles.find(i => !i.data.isPublic),
      profiles.find(i => i.data.incomplete)]) {
      if (!item) throw new Error('MISSING_SCENARIO');
      keys.add(item.key);
    }
  }
  if (['UT-01','UT-03','DN-03'].includes(id)) {
    const applied = new Set(demo.filter(i => i.kind === 'application').map(i => i.dependsOn[0]));
    const profile = profiles.find(i => i.data.isPublic && !applied.has(i.dependsOn[0]));
    if (!profile) throw new Error('MISSING_SCENARIO');
    keys.add(profile.key.replace('/profile/', '/cv/'));
  }
  if (['UT-01','UT-02','UT-04','UT-05'].includes(id)) {
    for (const item of demo.filter(i => i.kind === 'application' || i.kind === 'interview')) keys.add(item.key);
  }
  if (id === 'UT-07') {
    for (const i of manifest.items.filter(i => i.kind === 'interview' && i.group === 'testing')) keys.add(i.key);
  }
  for (const item of ordered.toReversed()) {
    if (keys.has(item.key)) item.dependsOn.forEach(dep => keys.add(dep));
  }
  const items = ordered.filter(item => keys.has(item.key));
  if (keys.size !== items.length) throw new Error('MISSING_SCENARIO');
  // Preserve canonical manifest order for resource expansion.
  return structuredClone({ ...manifest, items: manifest.items.filter(i => keys.has(i.key)) });
}
