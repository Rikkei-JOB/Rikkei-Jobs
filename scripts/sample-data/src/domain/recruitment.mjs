import { fileAdapter } from '../assets.mjs';
import { fingerprint, observeRows } from '../engine/plan.mjs';
import { sampleId } from './people.mjs';
import { buildTimeline } from './calendar.mjs';

/** @import { Item, Entry, Context, Operation, Manifest } from '../types.mjs' */
/** @import { InspectionContext, Adapters } from '../engine/verify.mjs' */
/** @import { SqlClient } from '../store/registry.mjs' */

const empty = async () => [];
/** @type {Record<string,string>} */
const tables = {
  application: 'applications', applicationHistory: 'application_status_history',
  interviewRound: 'interview_rounds', interviewSlot: 'interview_slots', interview: 'interview_schedules',
  offer: 'offers', employment: 'employment_records', contactRequest: 'contact_requests',
  jobInvitation: 'job_invitations', candidateNotification: 'candidate_notifications',
};

/** @param {Manifest} manifest */
function resources({ items, anchor }) {
  const extra = buildTimeline(items, anchor).slice(items.length);
  for (const job of items.filter(i => i.kind === 'job' && i.key.endsWith('/0001'))) {
    const { group } = job;
    const [company, hr] = job.dependsOn;
    const applications = items.filter(i => i.kind === 'application' && i.group === group);
    const candidates = items.filter(i => i.kind === 'profile' && i.group === group && i.data.isPublic)
      .map(i => i.dependsOn[0]);
    for (const kind of ['jobInvitation', 'contactRequest']) {
      const candidate = candidates.find(c => !applications.some(a => a.dependsOn.includes(c)
        && a.dependsOn.includes(kind === 'jobInvitation' ? job.key : company)));
      if (!candidate) continue;
      const key = job.key.replace('/job/', '/' + kind + '/');
      const row = {
        user_id: sampleId(candidate), job_id: sampleId(job.key), company_id: sampleId(company),
        created_at: new Date(Date.parse(anchor + 'T09:00:00+07:00') - 86400000).toISOString(),
        ...kind === 'jobInvitation'
          ? { invited_by: sampleId(hr), status: 'SENT', match_score: 83, message: 'Mời bạn ứng tuyển vào nhóm phát triển sản phẩm.' }
          : { created_by: sampleId(hr), status: 'PENDING', reason: 'Trao đổi về kinh nghiệm và thời gian có thể nhận việc.' },
      };
      extra.push({ key, group, kind, dependsOn: [company, job.key, candidate, hr], data: { id: sampleId(key), row } });
    }
  }
  return extra;
}

/** @param {SqlClient} client @param {Item} item */
async function read(client, item) {
  const { kind, dependsOn, key } = item;
  const [a, b, c] = dependsOn.map(sampleId);
  const args = [sampleId(key)];
  let match = '';
  if (kind === 'application') {
    match = " OR (user_id=$2 AND job_id=$3 AND status NOT IN ('REJECTED','WITHDRAWN'))";
    args.push(a, c);
  } else if (kind === 'interviewRound' || kind === 'employment' || kind === 'offer') {
    match = ' OR application_id=$2' + (kind === 'interviewRound' ? ' AND round_no=1' : kind === 'offer' ? ' AND version=1' : '');
    args.push(a);
  } else if (kind === 'interview') {
    match = " OR slot_id=$2 OR (round_id=$3 AND status='SCHEDULED')";
    args.push(c, b);
  } else if (kind === 'jobInvitation' || kind === 'contactRequest') {
    match = kind === 'jobInvitation' ? ' OR job_id=$2 AND user_id=$3' : " OR company_id=$2 AND user_id=$3 AND status='PENDING'";
    args.push(kind === 'jobInvitation' ? b : a, c);
  } else if (kind === 'candidateNotification') {
    match = ' OR user_id=$2 AND event_key=$3';
    args.push(b, 'sample:' + a);
  }
  return (await client.query('SELECT * FROM recruitment.' + tables[kind] + ' WHERE id=$1' + match, args)).rows;
}

/** @param {Context} ctx @param {Item} item */
async function inspect(ctx, item) {
  const { client, entries } = /** @type {InspectionContext} */ (ctx);
  const rows = await read(client, item);
  const seen = observeRows(item, entries.get(item.key), rows, [], { sameKey: () => true });
  if (item.kind === 'interview' && seen.byId?.status === 'SCHEDULED') {
    const { rows: [slot] } = await client.query('SELECT start_at FROM recruitment.interview_slots WHERE id=$1', [seen.byId.slot_id]);
    return { ...seen, scheduledAt: slot.start_at.toISOString() };
  }
  return seen;
}

/** @param {Context} ctx @param {Operation} op */
async function apply(ctx, { item, action, entry }) {
  const { client, ids } = /** @type {InspectionContext} */ (ctx);
  const { key, kind, dependsOn } = item;
  const id = sampleId(key);
  if (dependsOn.some(p => ids.get(p) !== sampleId(p))) throw new Error('MISSING_OWNER');
  const rows = await read(client, item);
  if (action === 'create' ? rows.length : !entry || entry.realId !== id ||
      rows.length !== 1 || fingerprint(rows[0]) !== entry.fingerprint) throw new Error('MODIFIED');
  const table = 'recruitment.' + tables[kind];
  if (action === 'delete' && entry) {
    await client.query('DELETE FROM ' + table + ' WHERE id=$1', [id]);
    return entry;
  }
  const row = /** @type {Record<string,unknown>} */ (item.data.row);
  const fields = { ...row };
  if (kind === 'application' || kind === 'jobInvitation') {
    const { rows: [job] } = await client.query(`SELECT j.title AS job_title,c.name AS company_name,j.level AS job_level,
      j.deadline::text AS job_deadline FROM company.jobs j JOIN company.companies c ON c.id=j.company_id
      WHERE j.id=$1 AND c.id=$2 AND j.status IN ('APPROVED','CLOSED') AND j.reviewed_at<$3`,
    [row.job_id, row.company_id, row.created_at]);
    if (!job) throw new Error('UNPUBLISHED_JOB');
    fields.job_title = job.job_title;
    fields.company_name = job.company_name;
    if (kind === 'jobInvitation') Object.assign(fields, job);
  } else if (kind === 'offer') {
    const { rows: [branch] } = await client.query(`SELECT b.name || ' — ' || b.address || ', ' || b.city AS location
      FROM recruitment.applications a JOIN company.jobs j ON j.id=a.job_id
      JOIN company.company_branch b ON b.id=j.branch_id AND b.company_id=a.company_id WHERE a.id=$1`, [row.application_id]);
    fields.work_location = branch.location;
  }
  // Only generated field names enter the statement. Bind every value, including the primary key.
  const columns = Object.keys(fields);
  if (columns.some(c => !/^[a-z][a-z_0-9]*$/.test(c) || c === 'id')) throw new Error('INVALID_COLUMN');
  const params = columns.map((_, i) => '$' + (i + 2));
  const statement = action === 'update'
    ? 'UPDATE ' + table + ' SET ' + columns.map((c, i) => c + '=' + params[i]).join(',') + ' WHERE id=$1'
    : 'INSERT INTO ' + table + '(id,' + columns.join(',') + ') VALUES ($1,' + params.join(',') + ')';
  const { rows: [saved] } = await client.query(statement + ' RETURNING *', [id, ...Object.values(fields)]);
  if (!saved || saved.id !== id) throw new Error('MISSING_RECRUITMENT_ROW');
  return { realId: id, fingerprint: fingerprint(saved) };
}

/** @param {Context} ctx @param {Entry} entry */
async function verify(ctx, entry) {
  const seen = await inspect(ctx, entry);
  return seen.byId && seen.fingerprint === entry.fingerprint && entry.realId === sampleId(entry.key)
    ? [] : [{ code: 'RECRUITMENT_MISMATCH' }];
}

/** @param {Adapters} registry */
export function registerRecruitment(registry) {
  for (const [kind, name] of Object.entries(tables)) {
    registry.set(kind, { inspect, apply, verify, resources: kind === 'application' ? resources : undefined, rule: {
      table: { schema: 'recruitment', name, id: 'id' }, sources: [],
      crossDomain: empty, campus: empty, files: empty, runs: empty,
    } });
  }
  registerLinks(registry);
  registry.set('snapshot', { ...fileAdapter, rule: {
    ...fileAdapter.rule, sources: [{ schema: 'recruitment', name: 'applications' }],
    async files(client, entry) {
      return (await client.query(`SELECT 'recruitment.applications.cv_snapshot_url' AS relation
        FROM recruitment.applications WHERE cv_snapshot_url=$1 AND id<>$2`,
      ['/api/v1/recruitment/applications/' + entry.realId + '/cv', entry.realId])).rows;
    },
  } });
}

// Non-FK references are protected just like database foreign keys. Only an owned child
// with the corresponding direct dependency can satisfy an edge.
/** @param {Adapters} registry */
function registerLinks(registry) {
  const actors = [['application_status_history','actor_id','applicationHistory'], ['interview_round_revisions','actor_id']];
  const links = {
    interviewRound: [['assessment.evaluations','interview_round_id','evaluation']],
    interviewSlot: [['meet_room_provisions','slot_id']],
    candidate: [
      ...actors, ['applications','user_id','application'], ['employment_records','user_id','employment'],
      ['candidate_notifications','user_id','candidateNotification'], ['interview_schedules','candidate_id','interview'],
      ['invitation_blocks','user_id'], ['invitation_prefs','user_id'],
    ],
    hr: [
      ...actors, ['interview_slots','created_by','interviewSlot'], ['interview_slots','cancelled_by','interviewSlot'],
      ['interview_schedules','cancelled_by','interview'], ['offers','revoked_by','offer'],
      ['google_oauth_attempts','actor_id'], ['google_oauth_audit','actor_id'],
    ],
    staff: [...actors, ['contact_requests','reviewed_by']],
    job: [['employment_records','job_id','employment']],
    company: [['employment_records','company_id','employment']],
  };
  for (const [kind, probes] of Object.entries(links)) {
    const adapter = registry.get(kind);
    if (!adapter) throw new Error('MISSING_ADAPTER');
    const { rule } = adapter;
    const sources = probes.map(([table]) => {
      const [schema, name] = table.includes('.') ? table.split('.') : ['recruitment', table];
      return { schema, name };
    });
    const sql = probes.map(([, column, child], i) => {
      const relation = sources[i].schema + '.' + sources[i].name;
      return `SELECT '${relation}' AS relation, ${child ? "'" + child + "'" : 'NULL'} AS kind,
        ${child ? 'id::text' : 'NULL'} AS "realId" FROM ${relation} WHERE ${column}=$1`;
    }).join(' UNION ALL ');
    adapter.rule = { ...rule, sources: [...rule.sources, ...sources],
      async crossDomain(client, entry) {
        return [...await rule.crossDomain(client, entry), ...(await client.query(sql, [entry.realId])).rows];
      },
    };
  }
}
