import { addEvidence, verifyEvidence } from './assessment.mjs';
import { avatar, fileAdapter } from '../assets.mjs';
import { fingerprint, observeRows } from '../engine/plan.mjs';
import { sampleId } from './people.mjs';

/** @import { Context, Entry, Item, Manifest, Operation } from '../types.mjs' */
/** @import { InspectionContext, Adapters } from '../engine/verify.mjs' */
/** @import { SqlClient } from '../store/registry.mjs' */

const empty = async () => [];
const sections = ['SUMMARY', 'SKILLS', 'EDUCATION', 'PROJECTS', 'CERTIFICATES', 'INTERNSHIP', 'LANGUAGES'];
const children = ['educations', 'languages', 'certificates', 'portfolio_projects', 'skill_evidences',
  'skill_scores', 'user_badges', 'skill_profile_states', 'uploaded_files'];
const references = ['score_adjustments', 'data_reports', 'external_records', 'sync_runs'];

/** @param {string} key @param {string} kind */
const replace = (key, kind) => key.replace(/\/[^/]+\//, '/' + kind + '/');

/** @param {Manifest} manifest */
function resources(manifest) {
  /** @type {Item[]} */
  const extra = [];
  for (const { key, group, kind, data } of manifest.items) {
    if (kind === 'profile') {
      const image = replace(key, 'profileImage');
      extra.push({ key: image, kind: 'profileImage', group, dependsOn: [key], data: { id: sampleId(image) } });
    } else if (kind === 'cv') {
      const pdf = replace(key, 'profilePdf');
      const layout = replace(key, 'cvSections');
      extra.push({ key: layout, kind: 'cvSections', group, dependsOn: [key], data: { id: data.id } });
      extra.push({ key: pdf, kind: 'profilePdf', group, dependsOn: [key, layout, replace(key, 'profileImage')],
        data: { id: sampleId(pdf) } });
    } else if (kind === 'mentor' || kind === 'staff') {
      extra.push({ key: replace(key, 'workProfile'), kind: 'workProfile', group, dependsOn: [key],
        data: { id: data.id, role: kind } });
    }
  }
  return extra;
}

/** Each child collection is included in the fingerprint, including additional team rows.
 * Identifiers in these queries come exclusively from the migration constants above. */
const profileQuery = `
  SELECT $1::uuid AS id,
    (SELECT to_jsonb(p) FROM profile.candidate_profiles p WHERE p.user_id=$1) AS profile,
    ${children.map(table => `(SELECT jsonb_agg(t ORDER BY to_jsonb(t)::text)
      FROM profile.${table} t WHERE t.user_id=$1) AS ${table}`).join(',\n    ')}`;

/** @param {SqlClient} client @param {Item} item @param {string} id */
async function read(client, item, id) {
  if (item.kind === 'profile') {
    const { rows: [row] } = await client.query(profileQuery, [id]);
    return row.profile || children.some(table => row[table]) ? [row] : [];
  }
  if (item.kind === 'workProfile') {
    return (await client.query('SELECT *, user_id AS id FROM profile.work_profiles WHERE user_id=$1', [id])).rows;
  }
  if (item.kind === 'cvSections') {
    return (await client.query(`SELECT cv_id AS id, jsonb_agg(s ORDER BY section) AS sections
      FROM profile.cv_sections s WHERE cv_id=$1 GROUP BY cv_id`, [id])).rows;
  }
  return (await client.query('SELECT * FROM profile.cvs WHERE id=$1 OR public_token=$2',
    [id, sampleId(item.key + '/public')])).rows;
}

/** @param {Context} ctx @param {Item} item */
async function inspect(ctx, item) {
  const { client, entries } = /** @type {InspectionContext} */ (ctx);
  const entry = entries.get(item.key);
  const id = entry?.realId ?? String(item.data.id);
  const rows = await read(client, item, id);
  return observeRows(item, entry, rows, [], { sameKey: () => true });
}

/** @param {SqlClient} client @param {Item} item @param {string} id @param {string} anchor */
async function profile(client, item, id, anchor) {
  const { fullName, level, position, project, skills, incomplete, isPublic, jd } = item.data;
  const score = new Map([['student', 58], ['intern', 64], ['fresher', 70], ['junior', 76],
    ['middle', 83], ['senior', 91]]).get(String(level));
  if (!score || !Array.isArray(skills) || !skills.length) throw new Error('INVALID_SKILLS');
  const file = sampleId(replace(item.key, 'profileImage'));
  const number = item.key.split('/')[2];
  const phone = '00000' + ['demo', 'testing', 'bulk'].indexOf(item.group) + number;
  const created = anchor + 'T09:00:00+07:00';
  const result = await client.query(`
    INSERT INTO profile.candidate_profiles(user_id,full_name,email,phone,address,avatar_url,headline,summary,
      program,class_code,course_name,visibility,updated_at,consent_at)
    SELECT id,full_name,email,$3,$4,$5,$6,$7,'Công nghệ thông tin',$8,$9,
      CASE WHEN $10 THEN 'PUBLIC' ELSE 'PRIVATE' END,clock_timestamp(),CASE WHEN $10 THEN $11::timestamptz END
    FROM public.users WHERE id=$1 AND full_name=$2 AND role='CANDIDATE'`,
  [id, fullName, phone, incomplete ? null : 'Khu học tập Minh Hải, Hà Nội', '/api/v1/files/' + file,
    position, incomplete ? null : jd, 'IT-' + number, position, isPublic, created]);
  if (result.rowCount !== 1) throw new Error('MISSING_OWNER');
  await client.query(`INSERT INTO profile.uploaded_files(id,user_id,content_type,size_bytes,created_at)
    VALUES ($1,$2,'image/png',$3,$4)`, [file, id, avatar(file).length, created]);
  await client.query(`INSERT INTO profile.educations(id,user_id,school,major,from_date,gpa)
    VALUES ($1,$2,'Học viện Công nghệ Minh Hải','Công nghệ thông tin',$3::date - interval '11 months',$4)`,
  [sampleId(item.key + '/education'), id, anchor, score / 10]);
  if (!incomplete) {
    await client.query(`INSERT INTO profile.languages(id,user_id,name,level)
      VALUES ($1,$2,'Tiếng Anh',$3)`, [sampleId(item.key + '/language'), id, score >= 75 ? 'B2' : 'B1']);
    await client.query(`INSERT INTO profile.certificates(id,user_id,name,issuer,issued_at)
      VALUES ($1,$2,$3,'Học viện Công nghệ Minh Hải',$4::date - 30)`,
    [sampleId(item.key + '/certificate'), id, 'Thực hành ' + position, anchor]);
    await client.query(`INSERT INTO profile.portfolio_projects(id,user_id,source,name,role,description,tech_stack,
      start_date,end_date,visible,sort_order)
      VALUES ($1,$2,'PERSONAL',$3,$4,$5,$6,$7::date - 180,$7::date - 45,true,0)`,
    [sampleId(item.key + '/project'), id, project, position, jd, skills.join(', '), anchor]);
  }
  await client.query(`INSERT INTO profile.skill_profile_states(user_id,consented,approved,skills_changed_at)
    VALUES ($1,$2,$2,clock_timestamp())`, [id, isPublic]);
  const evidence = await client.query(`
    WITH evidence AS (
      INSERT INTO profile.skill_evidences(id,user_id,skill_id,source,source_ref,title,score,weight,recorded_at,verified)
      SELECT x.id,$1,s.id,'EXAM',x.id::text,'Bài thi ' || s.name,$4::integer - x.n + 1,1,$5::timestamptz,true
      FROM unnest($2::text[],$3::uuid[]) WITH ORDINALITY x(code,id,n)
      JOIN profile.skills s ON s.code=x.code AND s.active
      RETURNING user_id,skill_id,score,recorded_at
    )
    INSERT INTO profile.skill_scores(user_id,skill_id,verified_score,level,updated_at)
    SELECT user_id,skill_id,score,CASE WHEN score>=85 THEN 'EXCELLENT' WHEN score>=70 THEN 'GOOD'
      ELSE 'FAIR' END,recorded_at FROM evidence`,
  [id, skills, skills.map(code => sampleId(item.key + '/exam/' + code)),
    item.data.qualified ? 94 : score, item.data.examAt ?? created]);
  if (evidence.rowCount !== skills.length) throw new Error('MISSING_SKILL');
}

/** @param {Context} ctx @param {Operation} op */
async function apply(ctx, { action, item, entry }) {
  const { client, ids, env, scopeId, generation } = /** @type {InspectionContext} */ (ctx);
  const id = entry?.realId ?? String(item.data.id);
  const owner = ids.get(item.dependsOn[0]);
  if (!owner || owner !== sampleId(item.dependsOn[0]) ||
      id !== (item.kind === 'cv' ? sampleId(item.key) : owner)) throw new Error('MISSING_OWNER');
  const original = await read(client, item, id);
  if (action === 'create' ? original.length : original.length !== 1 || fingerprint(original[0]) !== entry?.fingerprint) {
    throw new Error('MODIFIED');
  }
  if (action !== 'create') {
    if (item.kind === 'profile') {
      for (const table of [...children, 'candidate_profiles']) {
        await client.query(`DELETE FROM profile.${table} WHERE user_id=$1`, [id]);
      }
    } else if (item.kind === 'workProfile') {
      await client.query('DELETE FROM profile.work_profiles WHERE user_id=$1', [id]);
    } else if (item.kind === 'cvSections') {
      await client.query('DELETE FROM profile.cv_sections WHERE cv_id=$1', [id]);
    } else if (action === 'delete') {
      await client.query('DELETE FROM profile.cvs WHERE id=$1 AND user_id=$2', [id, owner]);
    }
    if (action === 'delete' && entry) return entry;
  }
  const { rows: [dataset] } = await client.query(`SELECT to_char(anchor,'YYYY-MM-DD') AS anchor
    FROM sample_data.datasets WHERE env=$1 AND scope_id=$2 AND generation=$3`, [env, scopeId, generation]);
  const created = dataset.anchor + 'T09:00:00+07:00';
  if (item.kind === 'profile') {
    await profile(client, item, id, dataset.anchor);
    if (item.data.evaluationId) await addEvidence(client, item, id);
  } else if (item.kind === 'workProfile') {
    const mentor = item.data.role === 'mentor';
    await client.query(`INSERT INTO profile.work_profiles(user_id,title,organization,years_experience,expertise,updated_at)
      VALUES ($1,$2,'Học viện Công nghệ Minh Hải',$3,$4,$5)`,
    [id, mentor ? 'Giảng viên' : 'Cán bộ đào tạo', mentor ? 6 : 4, mentor ? 'Lập trình' : 'Hướng nghiệp', created]);
  } else if (item.kind === 'cvSections') {
    await client.query(`INSERT INTO profile.cv_sections(cv_id,section,sort_order,included)
      SELECT $1, section, n-1, true FROM unnest($2::text[]) WITH ORDINALITY s(section,n)`, [id, sections]);
  } else {
    const values = [id, owner, 'CV ' + item.data.fullName, item.data.position, created];
    if (action === 'create') {
      await client.query(`INSERT INTO profile.cvs(id,user_id,name,target_position,template,public_token,created_at,updated_at)
        VALUES ($1,$2,$3,$4,'RIKKEI',$6,$5,$5)`, [...values, sampleId(item.key + '/public')]);
    } else {
      await client.query(`UPDATE profile.cvs SET name=$3,target_position=$4,updated_at=$5
        WHERE id=$1 AND user_id=$2`, values);
    }
  }
  const [row] = await read(client, item, id);
  return { realId: id, fingerprint: fingerprint(row) };
}

/** @param {Context} ctx @param {Entry} entry */
async function verify(ctx, entry) {
  const { byId, fingerprint: current } = await inspect(ctx, entry);
  const owner = ctx.ids.get(entry.dependsOn[0]);
  const actual = entry.kind === 'cv' ? byId?.user_id : byId?.id;
  if (!byId || !owner || actual !== owner || current !== entry.fingerprint) return [{ code: 'PROFILE_MISMATCH' }];
  if (entry.kind === 'profile' && entry.dependsOn.some(k => k.includes('/evaluationScores/'))) {
    return verifyEvidence(/** @type {InspectionContext} */ (ctx), owner);
  }
  return [];
}

/** @param {SqlClient} client @param {Entry} entry */
async function links(client, entry) {
  const { rows } = await client.query(`
    SELECT 'profile.cvs' AS relation,'cv' AS kind,id::text AS "realId" FROM profile.cvs WHERE user_id=$1
    UNION ALL SELECT 'profile.internships','internship',id::text FROM profile.internships WHERE user_id=$1
    UNION ALL SELECT 'profile.portfolio_media',NULL,NULL FROM profile.portfolio_media m
      JOIN profile.portfolio_projects p ON p.id=m.project_id WHERE p.user_id=$1
    UNION ALL SELECT 'profile.data_reports',NULL,NULL FROM profile.data_reports d
      JOIN profile.skill_evidences e ON e.id=d.evidence_id WHERE e.user_id=$1
    UNION ALL SELECT 'profile.candidate_profiles',NULL,NULL FROM profile.candidate_profiles p
      JOIN profile.uploaded_files f ON p.avatar_url='/api/v1/files/' || f.id::text
      WHERE f.user_id=$1 AND p.user_id<>$1
    UNION ALL SELECT 'profile.certificates',NULL,NULL FROM profile.certificates c
      JOIN profile.uploaded_files f ON c.file_url='/api/v1/files/' || f.id::text WHERE f.user_id=$1
    UNION ALL SELECT 'profile.portfolio_media',NULL,NULL FROM profile.portfolio_media m
      JOIN profile.uploaded_files f ON m.url='/api/v1/files/' || f.id::text WHERE f.user_id=$1
    ${references.map(table => `UNION ALL SELECT 'profile.${table}',NULL,NULL FROM profile.${table} WHERE user_id=$1`).join('\n')}`,
  [entry.realId]);
  return rows;
}

/** @param {SqlClient} client @param {Entry} entry */
async function applications(client, entry) {
  return (await client.query(`SELECT 'recruitment.applications' AS relation,'application' AS kind,id::text AS "realId"
    FROM recruitment.applications WHERE cv_id=$1`, [entry.realId])).rows;
}

/** @param {SqlClient} client @param {Manifest} manifest */
export async function cvCatalog(client, manifest) {
  const items = manifest.items.filter(item => item.kind === 'cv');
  const { rows } = await client.query(`SELECT id,user_id AS "ownerId",name,target_position AS "targetPosition",
    true AS sample FROM profile.cvs WHERE id=ANY($1::uuid[])`, [items.map(item => item.data.id)]);
  const byId = new Map(rows.map(row => [row.id, row]));
  return items.map(item => {
    const row = byId.get(item.data.id);
    if (row?.ownerId !== sampleId(item.dependsOn[0])) throw new Error('CV_MISMATCH');
    return row;
  });
}

/** @param {Adapters} registry */
export function registerProfile(registry) {
  const base = { crossDomain: empty, files: empty, campus: empty, runs: empty, sources: [] };
  const adapter = { inspect, apply, verify };
  registry.set('profile', { ...adapter, resources, rule: {
    ...base, table: { schema: 'profile', name: 'candidate_profiles', id: 'user_id' }, crossDomain: links,
    sources: [...children, ...references, 'internships', 'cvs', 'portfolio_media', 'skills', 'score_weights', 'badges'].map(name => ({ schema: 'profile', name })),
  } });
  registry.set('workProfile', { ...adapter, rule: {
    ...base, table: { schema: 'profile', name: 'work_profiles', id: 'user_id' },
  } });
  registry.set('cv', { ...adapter, rule: {
    ...base, table: { schema: 'profile', name: 'cvs', id: 'id' }, crossDomain: applications,
    sources: [{ schema: 'recruitment', name: 'applications' }],
  } });
  registry.set('cvSections', { ...adapter, rule: {
    ...base, table: { schema: 'profile', name: 'cv_sections', id: 'cv_id' },
  } });
  registry.set('profileImage', fileAdapter);
  registry.set('profilePdf', fileAdapter);
}
