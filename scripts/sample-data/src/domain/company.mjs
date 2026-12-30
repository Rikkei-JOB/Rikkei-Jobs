import bcrypt from 'bcryptjs';
import { fileAdapter } from '../assets.mjs';
import { fingerprint, observeRows } from '../engine/plan.mjs';
import { sampleId } from './people.mjs';

/** @import { Item, Entry, Context, Operation, Manifest } from '../types.mjs' */
/** @import { InspectionContext, Adapters } from '../engine/verify.mjs' */
/** @import { SqlClient } from '../store/registry.mjs' */

const empty = async () => [];
const staff = 'shared/staff/0001';
const pending = 'testing/company/0002';
const pendingEmail = 'testing-pending-0002@sample.rikkeijobs.test';
/** @param {string} key @param {string} kind */
const sibling = (key, kind) => key.replace(/\/[^/]+\//, '/' + kind + '/');
/** @param {string} key */
const tax = key => '00000' + ['demo', 'testing', 'bulk'].indexOf(key.split('/')[0]) + key.split('/')[2];

/** @param {Manifest} manifest */
function resources(manifest) {
  /** @type {Item[]} */
  const extra = [];
  for (const item of manifest.items) {
    const { key, group, data, dependsOn } = item;
    /** @param {string} kind @param {string[]} parents @param {unknown} [id] */
    const add = (kind, parents, id = sampleId(sibling(key, kind))) =>
      extra.push({ key: sibling(key, kind), group, kind, dependsOn: parents, data: { id, anchor: manifest.anchor } });
    if (item.kind === 'company') {
      data.anchor = manifest.anchor;
      dependsOn.push(staff);
      add('branch', [key]);
      add('companyLogo', [key]);
      if (key === pending) add('hrRequest', [key]);
    } else if (item.kind === 'hr') {
      add('membership', [key, dependsOn[0]], data.id);
    } else if (item.kind === 'job') {
      dependsOn.push(sibling(dependsOn[0], 'branch'), staff, sibling(dependsOn[1], 'membership'));
      data.anchor = manifest.anchor;
      add('jobProvince', [key], data.id);
      add('jobSkills', [key], data.id);
      if (['APPROVED', 'CLOSED'].includes(String(data.status))) add('jobViews', [key], data.id);
    }
  }
  return extra;
}

// Child collections use their job as the registry ID. Hash every row, including additional team views.
/** @type {Record<string, [string, string]>} */
const tables = {
  company: ['company.companies', 'id'], branch: ['company.company_branch', 'id'],
  membership: ['company.company_hr', 'user_id'], hrRequest: ['public.google_hr_requests', 'id'],
  job: ['company.jobs', 'id'], jobSkills: ['company.job_skills', 'job_id'],
  jobProvince: ['company.job_provinces', 'job_id'], jobViews: ['company.job_views', 'job_id'],
};

/** @param {SqlClient} client @param {Item} item @param {string} id */
async function read(client, item, id) {
  const [table, column] = tables[item.kind];
  if (column === 'job_id') return (await client.query(`SELECT job_id AS id,
    jsonb_agg(t ORDER BY to_jsonb(t)::text) AS children FROM ${table} t WHERE job_id=$1 GROUP BY job_id`, [id])).rows;
  if (item.kind === 'company') return (await client.query(
    'SELECT * FROM company.companies WHERE id=$1 OR tax_code=$2', [id, tax(item.key)])).rows;
  if (item.kind === 'hrRequest') return (await client.query(
    'SELECT * FROM public.google_hr_requests WHERE id=$1 OR lower(email)=$2', [id, pendingEmail])).rows;
  if (item.kind === 'branch') return (await client.query(
    "SELECT * FROM company.company_branch WHERE id=$1 OR (company_id=$2 AND name_lower='trụ sở chính')",
    [id, sampleId(item.dependsOn[0])])).rows;
  return (await client.query(`SELECT *,${column} AS id FROM ${table} WHERE ${column}=$1`, [id])).rows;
}

/** @param {Context} ctx @param {Item} item */
async function inspect(ctx, item) {
  const { client, entries } = /** @type {InspectionContext} */ (ctx);
  const entry = entries.get(item.key);
  const rows = await read(client, item, entry?.realId ?? String(item.data.id));
  const conflicts = item.kind === 'hrRequest' ? (await client.query(
    "SELECT 'public.users.email' AS relation FROM public.users WHERE lower(btrim(email))=$1",
    [pendingEmail])).rows : [];
  return observeRows(item, entry, rows, conflicts, { sameKey: () => true });
}

/** Only the guarded update path may replace fields. Never adopt an insert collision.
 * @param {InspectionContext} ctx @param {Item} item @param {string} id @param {string[]} parents
 * @param {boolean} updating */
async function write(ctx, item, id, parents, updating) {
  const { client } = ctx;
  const { kind, key, data } = item;
  const [owner, author, branch, reviewer] = parents;
  // Column names come only from the fixed lists below. Keep ownership, creation times and credentials intact.
  /** @param {string} fields @param {string} [keyColumn] */
  const replace = (fields, keyColumn = 'id') => updating
    ? ' ON CONFLICT (' + keyColumn + ') DO UPDATE SET ' + fields : '';
  if (kind === 'company') {
    const suffix = key.split('/')[2];
    const brand = { demo: 'Mây Lam', testing: 'Sao Hạ', bulk: 'Gió Biển', shared: '' }[item.group];
    const logo = '/companies/logos/' + sampleId(sibling(key, 'companyLogo')) + '.png';
    await client.query(`INSERT INTO company.companies(id,name,tax_code,industry,size,address,city,logo_url,description,created_by,created_at,updated_at)
      VALUES ($1,$2,$3,'Công nghệ thông tin','51-200',$4,'Hà Nội',$5,'Phát triển sản phẩm số và đào tạo lập trình.',$6,
        $7::timestamptz - interval '12 months',$7::timestamptz - interval '12 months')
      ${replace(`name=excluded.name,industry=excluded.industry,size=excluded.size,address=excluded.address,
        city=excluded.city,logo_url=excluded.logo_url,description=excluded.description,updated_at=excluded.updated_at`)}`,
    [id, 'Công ty Công nghệ ' + brand + ' ' + suffix, tax(key), 'Khu công nghệ ' + brand + ' ' + suffix, logo, owner, data.anchor + 'T08:00:00+07:00']);
  } else if (kind === 'branch') {
    await client.query(`INSERT INTO company.company_branch(id,company_id,name,name_lower,city,address,province_code,created_at,updated_at)
      SELECT $1,id,'Trụ sở chính','trụ sở chính',city,address,'HA_NOI',created_at,updated_at FROM company.companies WHERE id=$2
      ${replace(`name=excluded.name,name_lower=excluded.name_lower,city=excluded.city,address=excluded.address,
        province_code=excluded.province_code,updated_at=excluded.updated_at`)}`,
    [id, owner]);
  } else if (kind === 'membership') {
    await client.query(`INSERT INTO company.company_hr(user_id,company_id)
      SELECT id,company_id FROM public.users WHERE id=$1 AND company_id=$2 AND role='HR'
      ${replace('company_id=excluded.company_id', 'user_id')}`, [owner, author]);
  } else if (kind === 'hrRequest') {
    // Companies only support ACTIVE/LOCKED. Approval is a separate employer registration in Identity V6/V7.
    if (updating) {
      const result = await client.query(`UPDATE public.google_hr_requests r SET company_name=c.name
        FROM company.companies c WHERE r.id=$1 AND c.id=$2 AND r.company_id=c.id AND r.status='PENDING'`, [id, owner]);
      if (result.rowCount !== 1) throw new Error('MODIFIED');
      return;
    }
    const { password } = /** @type {{password?: string}} */ (ctx.internal);
    if (!password || bcrypt.truncates(password)) throw new Error('INVALID_SAMPLE_SECRET');
    await client.query(`INSERT INTO public.google_hr_requests(id,email,full_name,company_name,company_id,status,password_hash)
      SELECT $1,$2,'Phạm Hồng Ánh',name,id,'PENDING',$3 FROM company.companies WHERE id=$4`,
    [id, pendingEmail, await bcrypt.hash(password, 10), owner]);
  } else if (kind === 'job') {
    const level = data.level === 'student' ? 'INTERN' : String(data.level).toUpperCase();
    const published = ['APPROVED', 'CLOSED'].includes(String(data.status));
    const title = data.title ?? data.position + ' – ' + data.project;
    const requirements = /** @type {string[]} */ (data.skills).join(', ');
    const result = await client.query(`INSERT INTO company.jobs(id,company_id,created_by,branch_id,reviewed_by,reviewed_at,
      title,position,level,type,quantity,city,address,work_mode,salary_min,salary_max,description,requirements,
      benefits,deadline,status,created_at,updated_at,duration_weeks)
      SELECT $1,$2,$3,b.id,$5,CASE WHEN $5::uuid IS NOT NULL THEN $6::timestamptz - interval '11 months' END,
      $7,$8,$9,$10,5,b.city,b.address,'HYBRID',$11,$12,$13,$14,'Đào tạo chuyên môn và hỗ trợ thiết bị.',
      $15,$16,$6::timestamptz - interval '11 months 1 day',$6,$17 FROM company.company_branch b JOIN company.company_hr h ON h.company_id=b.company_id
      WHERE b.id=$4 AND b.company_id=$2 AND h.user_id=$3
      ${replace(`reviewed_by=excluded.reviewed_by,reviewed_at=excluded.reviewed_at,title=excluded.title,
        position=excluded.position,level=excluded.level,type=excluded.type,quantity=excluded.quantity,
        city=excluded.city,address=excluded.address,work_mode=excluded.work_mode,salary_min=excluded.salary_min,
        salary_max=excluded.salary_max,description=excluded.description,requirements=excluded.requirements,
        benefits=excluded.benefits,deadline=excluded.deadline,status=excluded.status,updated_at=excluded.updated_at,
        duration_weeks=excluded.duration_weeks,version=jobs.version+1`)}
      RETURNING title,status,requirements`,
    [id, owner, author, branch, published ? reviewer : null, data.anchor + 'T08:00:00+07:00',
      title, data.position, level, level === 'INTERN' ? 'INTERNSHIP' : 'FULLTIME',
      data.salaryMin, data.salaryMax, data.jd, requirements,
      new Date(Date.parse(String(data.anchor)) + 90 * 86400000).toISOString().slice(0, 10), data.status,
      level === 'INTERN' ? 12 : null]);
    const [saved] = result.rows;
    if (!saved || saved.status !== data.status || saved.title !== title || saved.requirements !== requirements) {
      throw new Error('JOB_MISMATCH');
    }
  } else if (kind === 'jobProvince') {
    await client.query(`INSERT INTO company.job_provinces(job_id,province_code)
      SELECT j.id,b.province_code FROM company.jobs j JOIN company.company_branch b ON b.id=j.branch_id WHERE j.id=$1`, [owner]);
  } else if (kind === 'jobSkills') {
    const result = await client.query(`INSERT INTO company.job_skills(job_id,skill_id,required,min_score)
      SELECT $1,s.id,c.n<3,55 FROM company.jobs j CROSS JOIN LATERAL
        unnest(string_to_array(j.requirements,', ')) WITH ORDINALITY c(code,n)
      JOIN profile.skills s ON s.code=c.code AND s.active WHERE j.id=$1`, [owner]);
    if (result.rowCount !== 3) throw new Error('MISSING_SKILL');
  } else if (kind === 'jobViews') {
    const ids = Array.from({ length: 12 }, (_, i) => sampleId(key + '/' + i));
    await client.query(`INSERT INTO company.job_views(id,job_id,viewed_at)
      SELECT t.id,$1,($2::date + time '09:00' - (t.n-1) * interval '1 month') AT TIME ZONE 'Asia/Ho_Chi_Minh'
      FROM unnest($3::uuid[]) WITH ORDINALITY t(id,n)`, [owner, data.anchor, ids]);
  }
}

/** @param {Context} ctx @param {Operation} op */
async function apply(ctx, { item, entry, action }) {
  const scoped = /** @type {InspectionContext} */ (ctx);
  const { client, ids } = scoped;
  const [table, column] = tables[item.kind];
  const parents = item.dependsOn.map(key => {
    const id = ids.get(key);
    if (!id || id !== sampleId(key.replace('/membership/', '/hr/'))) throw new Error('MISSING_OWNER');
    return id;
  });
  const id = column === 'id' ? sampleId(item.key) : parents[0];
  const rows = await read(client, item, id);
  if (action === 'create' ? rows.length : !entry || entry.realId !== id ||
      rows.length !== 1 || fingerprint(rows[0]) !== entry.fingerprint) throw new Error('MODIFIED');
  if (action === 'delete' && entry) {
    await client.query(`DELETE FROM ${table} WHERE ${column}=$1`, [id]);
    return entry;
  }
  if (action === 'update' && column === 'job_id') {
    // The full collection fingerprint above protects every child, including additional team rows.
    await client.query(`DELETE FROM ${table} WHERE job_id=$1`, [id]);
  }
  await write(scoped, item, id, parents, action === 'update');
  const [row] = await read(client, item, id);
  if (!row) throw new Error('MISSING_COMPANY_DATA');
  return { realId: id, fingerprint: fingerprint(row) };
}

/** @param {Context} ctx @param {Entry} entry */
async function verify(ctx, entry) {
  const { byId, fingerprint: actual } = await inspect(ctx, entry);
  const [owner, author, branch] = entry.dependsOn.map(key => ctx.ids.get(key));
  if (!byId || !owner || actual !== entry.fingerprint ||
      (entry.kind === 'company' && byId.created_by !== owner) ||
      (entry.kind === 'membership' && (byId.user_id !== owner || byId.company_id !== author)) ||
      (entry.kind === 'job' && (byId.created_by !== author || byId.branch_id !== branch)) ||
      (['branch', 'hrRequest', 'job'].includes(entry.kind) && byId.company_id !== owner)) {
    return [{ code: 'COMPANY_MISMATCH' }];
  }
  return [];
}

/** @param {Adapters} registry */
export function registerCompany(registry) {
  for (const [kind, [table, id]] of Object.entries(tables)) {
    const [schema, name] = table.split('.');
    registry.set(kind, { inspect, apply, verify, resources: kind === 'company' ? resources : undefined, rule: {
      table: { schema, name, id }, crossDomain: empty, files: empty, campus: empty, runs: empty,
      sources: kind === 'jobSkills' ? [{ schema: 'profile', name: 'skills' }]
        : kind === 'hrRequest' ? [{ schema: 'public', name: 'users' }] : [],
    } });
  }
  registry.set('companyLogo', { ...fileAdapter, rule: {
    ...fileAdapter.rule, sources: [{ schema: 'company', name: 'companies' }],
    async files(client, entry) {
      const { rows } = await client.query(`SELECT 'company.companies.logo_url' AS relation FROM company.companies
        WHERE logo_url=$1 AND id<>$2`, ['/companies/logos/' + entry.realId + '.png', sampleId(entry.dependsOn[0])]);
      return rows;
    },
  } });
}
