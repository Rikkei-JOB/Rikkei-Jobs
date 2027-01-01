import bcrypt from 'bcryptjs';
import { campusIdentity } from '../campus.mjs';
import { fingerprint, observeRows } from '../engine/plan.mjs';
import { sampleId } from './people.mjs';

/** @import { Item, Operation, Entry, Manifest, Context } from '../types.mjs' */
/** @import { SqlClient } from '../store/registry.mjs' */
/** @import { InspectionContext, Adapters } from '../engine/verify.mjs' */

const roles = ['candidate', 'mentor', 'staff'];
const empty = async () => [];

/** @param {Item} item */
function account(item) {
  if (item.kind !== 'hr') return campusIdentity(item);
  if (!/^(demo|testing|bulk)\/hr\/\d{4}$/.test(item.key)) throw new Error('INVALID_HR');
  return { email: item.key.replaceAll('/', '-') + '@sample.rikkeijobs.test', role: 'HR', lmsUserId: null };
}

/** @param {Item} item */
function identity(item) {
  const expected = account(item);
  const { email, role, fullName, lmsCode, id, status } = item.data;
  if (id !== sampleId(item.key) || email !== expected.email || role !== expected.role ||
      (lmsCode ?? null) !== expected.lmsUserId || typeof fullName !== 'string' || !fullName.trim() ||
      !['ACTIVE', 'LOCKED'].includes(String(status))) throw new Error('INVALID_IDENTITY');
  return { ...expected, fullName, id, status };
}

/** @param {SqlClient} client @param {Manifest} manifest */
export async function identityCatalog(client, manifest) {
  const people = manifest.items.filter(item => roles.includes(item.kind)).map(identity);
  const { rows } = await client.query(
    'SELECT id,email,lms_user_id,role,full_name,status FROM public.users WHERE id=ANY($1::uuid[])',
    [people.map(user => user.id)]);
  const users = new Map(rows.map(row => [row.id, row]));
  return people.map(({ status, ...person }) => {
    const row = users.get(person.id);
    if (!row || row.email !== person.email || row.lms_user_id !== person.lmsUserId ||
        row.role !== person.role || row.full_name !== person.fullName || row.status !== status) {
      throw new Error('IDENTITY_MISMATCH');
    }
    return person;
  });
}

/** @param {Context} ctx @param {Item} item */
async function inspect(ctx, item) {
  const { client, entries } = /** @type {InspectionContext} */ (ctx);
  const entry = entries.get(item.key);
  const { id, email, lmsCode } = item.data;
  const { rows } = await client.query(`
    SELECT * FROM public.users WHERE id=$1 OR lower(btrim(email))=lower(btrim($2))
      OR lower(lms_user_id)=lower($3)`, [entry?.realId ?? id, email, lmsCode]);
  const conflicts = item.kind === 'hr' ? (await client.query(
    "SELECT 'public.google_hr_requests.email' AS relation FROM public.google_hr_requests WHERE lower(btrim(email))=$1",
    [account(item).email])).rows : [];
  return observeRows(item, entry, rows, conflicts, {
    sameKey: row => lmsCode != null && String(row.lms_user_id).toLowerCase() === String(lmsCode).toLowerCase(),
  });
}

/** @param {Context} ctx @param {Operation} op */
async function apply(ctx, { action, item, entry }) {
  const client = /** @type {SqlClient} */ (ctx.client);
  const internal = /** @type {{password?: string}} */ (ctx.internal);
  if (action !== 'create') {
    if (!entry) throw new Error('MISSING_OWNER');
    const { rows: [row] } = await client.query('SELECT * FROM public.users WHERE id=$1 FOR UPDATE', [entry.realId]);
    if (!row || row.id !== sampleId(item.key) || row.role !== item.kind.toUpperCase() ||
        fingerprint(row) !== entry.fingerprint) throw new Error('MODIFIED');
    if (action === 'delete') {
      await client.query('DELETE FROM public.users WHERE id=$1', [entry.realId]);
      return entry;
    }
  }
  const { id, email, fullName, role, lmsUserId, status } = identity(item);
  const company = role === 'HR' ? ctx.ids.get(item.dependsOn[0]) : null;
  if (role === 'HR' && (!company || company !== item.data.companyId)) throw new Error('MISSING_COMPANY');
  const values = [id, email, fullName, role, lmsUserId, status, company];
  // Do not rotate credentials when a version changes. Match Spring's BCryptPasswordEncoder defaults.
  let result;
  if (action === 'create') {
    const { password } = internal;
    if (!password || bcrypt.truncates(password)) throw new Error('INVALID_SAMPLE_SECRET');
    result = await client.query(`
      INSERT INTO public.users(id,email,full_name,role,lms_user_id,status,locked_at,company_id,password_hash)
      VALUES ($1,$2,$3,$4,$5,$6,CASE WHEN $6::varchar='LOCKED' THEN now() END,$7,$8) RETURNING *`,
    [...values, await bcrypt.hash(password, 10)]);
  } else {
    result = await client.query(`
      UPDATE public.users SET full_name=$3,status=$6,
        locked_at=CASE WHEN $6::varchar='LOCKED' THEN coalesce(locked_at,now()) END
      WHERE id=$1 AND email=$2 AND role=$4 AND lms_user_id IS NOT DISTINCT FROM $5 AND company_id IS NOT DISTINCT FROM $7 RETURNING *`, values);
  }
  const [user] = result.rows;
  if (!user) throw new Error('IDENTITY_MISMATCH');
  return { realId: user.id, fingerprint: fingerprint(user) };
}

/** @param {Context} ctx @param {Entry} entry */
async function verify(ctx, entry) {
  const client = /** @type {SqlClient} */ (ctx.client);
  const expected = account(entry);
  const { rows: [row] } = await client.query('SELECT * FROM public.users WHERE id=$1', [entry.realId]);
  return row && row.id === sampleId(entry.key) && row.email === expected.email &&
    (entry.kind !== 'hr' || row.company_id === ctx.ids.get(entry.dependsOn[0])) &&
    row.role === expected.role && row.lms_user_id === expected.lmsUserId &&
    (row.status === 'LOCKED') === Boolean(row.locked_at) && fingerprint(row) === entry.fingerprint
    ? [] : [{ code: 'IDENTITY_MISMATCH' }];
}

/** @param {SqlClient} client @param {Entry} entry */
async function crossDomain(client, entry) {
  const { rows } = await client.query(`
    SELECT 'public.google_hr_requests' AS relation, NULL AS kind, id::text AS "realId"
    FROM public.google_hr_requests WHERE reviewed_by=$1 OR linked_user_id=$1
    UNION ALL
    SELECT 'profile.candidate_profiles', 'profile', user_id::text
    FROM profile.candidate_profiles WHERE user_id=$1`, [entry.realId]);
  return rows;
}

/** @param {Adapters} registry */
export function registerIdentity(registry) {
  const rule = {
    table: { schema: 'public', name: 'users', id: 'id' },
    sources: [{ schema: 'public', name: 'google_hr_requests' }, { schema: 'profile', name: 'candidate_profiles' }],
    crossDomain, campus: empty, files: empty, runs: empty,
  };
  for (const kind of [...roles, 'hr']) registry.set(kind, { rule, inspect, apply, verify });
}
