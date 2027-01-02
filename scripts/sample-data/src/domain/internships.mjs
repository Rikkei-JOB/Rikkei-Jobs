import { sampleId } from './people.mjs';
import { protect, registerRows } from './learning-store.mjs';

/** @import { Adapters } from '../engine/verify.mjs' */
/** @import { Manifest, Item } from '../types.mjs' */

/** TT-04 requires an active Campus roster. Only call after publication as a mentor demo action.
 * Keep the opaque credential in memory for immediate redemption. Never persist it in the registry.
 * @param {{urls:Record<string,string>, lmsKey:string}} internal
 * @param {{mentorEmail:string,lmsUserId:string,batchId:string}} assignment */
export async function issueEvaluation(internal, assignment) {
  if (assignment.mentorEmail !== 'demo-mentor-0001@sample.rikkeijobs.test' ||
      assignment.lmsUserId !== 'lms-sample-demo-candidate-0002' || assignment.batchId !== batch) {
    throw new Error('INVALID_SAMPLE_ASSIGNMENT');
  }
  const response = await fetch(internal.urls['api-gateway'] + '/api/v1/integrations/pm/evaluation-links', {
    method: 'POST', redirect: 'error', signal: AbortSignal.timeout(15000),
    headers: { 'Content-Type': 'application/json', 'X-Service-Key': internal.lmsKey },
    body: JSON.stringify(assignment),
  });
  if (!response.ok) throw new Error('EVALUATION_ISSUE_' + response.status);
  const token = /\/evaluate\/([\w-]{43})$/.exec((await response.json()).url)?.[1];
  if (!token) throw new Error('INVALID_EVALUATION_RESPONSE');
  return token;
}

const batch = 'IOC-SAMPLE-DEMO-REACT';
const mentor = 'demo/mentor/0001';
const staff = 'shared/staff/0001';

/** @param {Manifest} manifest @returns {Item[]} */
function resources({ items, anchor }) {
  const byKey = new Map(items.map(i => [i.key, i]));
  const application = byKey.get('demo/application/0002');
  const teacher = byKey.get(mentor);
  if (!application || !teacher) return [];
  const [candidate, , jobKey] = application.dependsOn;
  const job = byKey.get(jobKey);
  if (!job || application.data.status !== 'HIRED' || job.data.status !== 'APPROVED' ||
      candidate !== 'demo/candidate/0002' || jobKey !== 'demo/job/0002') throw new Error('INVALID_PLACEMENT');
  const data = { user: sampleId(candidate), job: sampleId(jobKey), application: sampleId(application.key),
    mentorEmail: teacher.data.email, staff: sampleId(staff), start: anchor,
    end: new Date(Date.parse(anchor) + 83 * 86400000).toISOString().slice(0, 10),
    placed: anchor + 'T08:30:00+07:00', synced: anchor + 'T12:00:00+07:00', topic: job.data.project };
  /** @type {Item[]} */
  const result = [];
  /** @param {string} kind @param {string[]} dependsOn @param {string} [owner] */
  function add(kind, dependsOn, owner) {
    const key = 'demo/' + kind + '/0002';
    result.push({ kind, key, group: 'demo', dependsOn, data: { ...data, id: owner ?? sampleId(key) } });
    return key;
  }
  const link = add('internshipBatch', [mentor]);
  const placement = add('placement', [candidate, jobKey, application.key, staff, link]);
  const internship = add('internship', [candidate, 'demo/profile/0002', mentor, link, placement]);
  add('internshipTasks', [internship], sampleId(internship));
  return result;
}

/** @param {Adapters} registry */
export function registerInternships(registry) {
  const application = registry.get('application');
  if (!application?.resources) throw new Error('MISSING_ADAPTER');
  const timeline = application.resources;
  application.resources = manifest => {
    const job = manifest.items.find(i => i.key === 'demo/job/0002');
    if (job && manifest.items.some(i => i.key === mentor)) {
      Object.assign(job.data, { level: 'intern', jd: String(job.data.jd).replace(/\([^)]+\)/, '(intern)'),
        salaryMin: 4000000, salaryMax: 7000000 });
    }
    return [...timeline(manifest), ...resources(manifest)];
  };
  registerRows(registry, 'internshipBatch', 'assessment.internship_batch_links', 'evaluation_batch_id',
    'pm_batch_id,template_id', `$2,t.id FROM assessment.evaluation_templates t WHERE t.active
      AND t.context='INTERNSHIP' AND t.target_position_code='FRONTEND_REACT_FRESHER'`,
    () => [batch], false, () => ['OR pm_batch_id=$2', [batch]]);
  registerRows(registry, 'placement', 'recruitment.internship_placements', 'id',
    'job_id,user_id,application_id,batch_id,status,placed_by,placed_at',
    `j.id,a.user_id,a.id,$5,'PLACED',$6,$7 FROM recruitment.applications a JOIN company.jobs j
      ON a.job_id=j.id AND j.company_id=a.company_id WHERE a.id=$2 AND j.id=$3 AND a.user_id=$4
      AND a.status='HIRED' AND j.status='APPROVED' AND j.type='INTERNSHIP'`,
    ({ data: d }) => [d.application,d.job,d.user,batch,d.staff,d.placed], false,
    i => ["OR (user_id=$2 AND status='PLACED')", [sampleId(i.dependsOn[0])]]);
  registerRows(registry, 'internship', 'profile.internships', 'id',
    'user_id,batch_id,batch_name,group_name,topic_name,topic_code,mentor_email,start_date,end_date,synced_at',
    "$2,$3,'IOC React','Nhóm giao diện',$4,'FRONTEND_REACT',$5,$6,$7,$8",
    ({ data: d }) => [d.user,batch,d.topic,d.mentorEmail,d.start,d.end,d.synced], false,
    i => ['OR (user_id=$2 AND batch_id=$3)', [sampleId(i.dependsOn[0]), batch]]);
  registerRows(registry, 'internshipTasks', 'profile.internship_tasks', 'internship_id',
    'id,external_task_id,title,accepted_score,accepted_at',
    `v.* FROM (VALUES ($2::uuid,'UI-01','Dựng khung giao diện',8,$4::timestamptz),
      ($3::uuid,'UI-02','Tìm kiếm sinh viên',NULL,NULL)) v`,
    i => [sampleId(i.key + '/1'),sampleId(i.key + '/2'),i.data.start + 'T11:00:00+07:00'], true);
  protect(registry, 'candidate', [['recruitment.internship_placements','user_id','placement'],
    ['profile.internships','user_id','internship']]);
  protect(registry, 'staff', [['recruitment.internship_placements','placed_by','placement'],
    ['recruitment.internship_placements','cancelled_by']]);
  const email = '(SELECT lower(email) FROM public.users WHERE id=$1)';
  protect(registry, 'mentor', [
    ['profile.internships','lower(mentor_email)','internship','id',email],
    ['assessment.evaluation_links','lower(mentor_email)','','id',email],
  ]);
  protect(registry, 'internship', [['profile.portfolio_projects','internship_id']]);
  const code = '(SELECT pm_batch_id FROM assessment.internship_batch_links WHERE evaluation_batch_id=$1)';
  protect(registry, 'internshipBatch', [
    ['profile.internships','batch_id','internship','id',code],
    ['recruitment.internship_placements','batch_id','placement','id',code],
    ['assessment.evaluations','batch_id'],
    ['assessment.evaluations','internship_batch_key']]);
}
