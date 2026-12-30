import { createHash } from 'node:crypto';

/** @import { Item, Manifest, Receipt } from './types.mjs' */

/** @param {Pick<Item,'key'|'kind'>} item */
export function campusIdentity({ key, kind }) {
  const [group, role, number, ...extra] = key.split('/');
  if (extra.length || role !== kind || !/^\d{4}$/.test(number)
      || !(kind === 'staff' ? key === 'shared/staff/0001'
        : ['candidate', 'mentor'].includes(kind) && ['demo', 'testing', 'bulk'].includes(group))) {
    throw new Error('INVALID_CAMPUS_IDENTITY');
  }
  const suffix = key.replaceAll('/', '-');
  return { lmsUserId: 'lms-sample-' + suffix, email: suffix + '@sample.rikkeijobs.test', role: kind.toUpperCase() };
}

/** @param {string} _key @param {unknown} value */
function canonical(_key, value) {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return value;
  const fields = /** @type {Record<string,unknown>} */ (value);
  return Object.fromEntries(Object.keys(fields).sort().map(k => [k, fields[k]]));
}

/** A version identifies a complete sample overlay, excluding baseline data.
 * @param {Manifest} manifest @param {object} catalog @param {object[]} rows */
export function campusBundle({ version, anchor, seed, size }, catalog, rows = []) {
  const content = JSON.stringify({ version, anchor, seed, size, catalog, rows }, canonical);
  return { version: createHash('sha256').update(content).digest('hex'), catalog, rows };
}

/** One client per trusted Campus target. Pin the published version from host
 * configuration before inspection. Serialize renewal with pointer changes.
 * @param {{url:string, key:string, expectedVersion?:string}} options */
export function createCampus({ url, key, expectedVersion = 'base' }) {
  const origin = new URL(url);
  if (origin.origin !== url || !['http:', 'https:'].includes(origin.protocol) || !key || key.length < 16) {
    throw new Error('INVALID_CAMPUS_CONFIG');
  }
  /** @type {string | undefined} */
  let lease;
  let lost = false;
  let queue = Promise.resolve();

  /** @param {string} action @param {object} data */
  function send(action, data = {}) {
    const task = queue.then(async () => {
      if (lost && action !== 'release') throw new Error('CAMPUS_LEASE_LOST');
      const response = await fetch(url + '/internal/samples/catalog/' + action, {
        method: 'POST', redirect: 'error', signal: AbortSignal.timeout(8000),
        headers: { 'Content-Type': 'application/json', 'X-Sample-Key': key },
        body: JSON.stringify({ ...data, expectedVersion, lease }),
      });
      if (!response.ok) throw new Error('CAMPUS_HTTP_' + response.status);
      if ((action === 'activate' || action === 'restore') && 'version' in data) {
        expectedVersion = String(data.version);
      }
      return response;
    });
    queue = task.then(() => {}, () => {});
    return task;
  }

  return {
    /** @param {ReturnType<typeof campusBundle>} bundle @returns {Promise<Receipt>} */
    async stageCatalog(bundle) {
      return (await send('stage', { bundle })).json();
    },
    /** @param {string} version */
    async activateCatalog(version) { await send('activate', { version }); },
    /** @param {string} version */
    async restoreCatalog(version) { await send('restore', { version }); },
    async snapshotCampus() {
      return Buffer.from(await (await send('snapshot')).arrayBuffer());
    },
    /** @param {object} [_scope] */
    async freezeCampus(_scope) {
      if (lease) throw new Error('CAMPUS_BUSY');
      lease = (await (await send('freeze')).json()).lease;
      const timer = setInterval(() => {
        send('freeze').catch(() => { lost = true; });
      }, 10000);
      timer.unref();
      return async () => {
        clearInterval(timer);
        try {
          await send('release');
          if (lost) throw new Error('CAMPUS_LEASE_LOST');
        } finally {
          lease = undefined;
        }
      };
    },
  };
}

/** Build the sample-only overlay from verified Jobs rows. No independent grade generator.
 * @param {import('./store/registry.mjs').SqlClient} client @param {Manifest} manifest */
export async function learningCatalog(client, manifest) {
  const ids = manifest.items.filter(i => i.kind === 'course').map(i => i.data.id);
  const { rows: courses } = await client.query(`SELECT m.lms_course_id AS "courseId",m.course_name AS name,
    ARRAY[s.code] AS skills,'Cơ bản' AS level FROM learning.skill_course_mappings m
    JOIN profile.skills s ON s.id=m.skill_id WHERE m.id=ANY($1::uuid[]) ORDER BY m.lms_course_id`, [ids]);
  if (courses.length !== ids.length) throw new Error('COURSE_MISMATCH');
  const users = manifest.items.filter(i => i.kind === 'candidate');
  const { rows } = await client.query(`SELECT e.user_id,e.lms_course_id AS "courseId",e.progress,e.status,
    (e.score/10)::float AS score,e.enrolled_at AS "enrolledAt" FROM learning.enrollments e
    JOIN learning.skill_course_mappings m USING(skill_id,lms_course_id)
    WHERE m.id=ANY($1::uuid[]) AND e.user_id=ANY($2::uuid[]) ORDER BY e.id`, [ids, users.map(i => i.data.id)]);
  const byId = new Map(users.map(i => [i.data.id, campusIdentity(i).lmsUserId]));
  return { courses, rows: rows.map(({ user_id, ...row }) =>
    ({ ...row, enrolledAt: row.enrolledAt.toISOString(), lmsUserId: byId.get(user_id) })) };
}

/** Mirror verified IOC placements only. Do not expose evaluation credentials.
 * @param {import('./store/registry.mjs').SqlClient} client @param {Manifest} manifest */
export async function internshipCatalog(client, manifest) {
  const demo = ['demo/application/0002','demo/mentor/0001','demo/candidate/0002'];
  const [app, mentor, candidate] = demo.map(key => manifest.items.find(i => i.key === key));
  if (!app || !mentor || !candidate) return { batches: [], internships: {} };
  const { rows } = await client.query(`SELECT i.batch_id AS "batchId",i.batch_name AS "batchName",
    i.group_name AS "groupName",i.topic_name AS "topicName",i.topic_code AS "topicCode",
    i.start_date::text AS "startDate",i.end_date::text AS "endDate",i.mentor_email AS "mentorEmail",
    i.final_score::float AS "finalScore",jsonb_agg(jsonb_build_object('taskId',t.external_task_id,
      'title',t.title,'acceptedScore',t.accepted_score,'acceptedAt',t.accepted_at) ORDER BY t.external_task_id) AS tasks
    FROM profile.internships i JOIN profile.internship_tasks t ON t.internship_id=i.id
    JOIN recruitment.internship_placements p USING(user_id,batch_id)
    JOIN assessment.internship_batch_links b ON b.pm_batch_id=i.batch_id
    WHERE p.application_id=$1 AND p.status='PLACED' AND i.user_id=$2 AND i.mentor_email=$3 GROUP BY i.id`,
  [app.data.id, candidate.data.id, campusIdentity(mentor).email]);
  if (rows.length !== 1) throw new Error('INTERNSHIP_MISMATCH');
  const { batchId, batchName } = rows[0];
  return { batches: [{ batchId, batchName }], internships: { [campusIdentity(candidate).lmsUserId]: rows } };
}
