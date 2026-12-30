import { sampleId } from './people.mjs';
import { protect, registerRows } from './learning-store.mjs';

/** @import { Adapters } from '../engine/verify.mjs' */
/** @import { Manifest, Item } from '../types.mjs' */

/** Historical mock responses. Only include career facts, never identity or contact fields.
 * @param {Manifest} manifest @returns {Item[]} */
function history({ items, anchor }) {
  const job = items.find(i => i.key === 'demo/job/0002');
  const cv = items.find(i => i.key === 'demo/cv/0002');
  const profile = items.find(i => i.key === 'demo/profile/0002');
  if (!job || !cv || !profile || job.data.status !== 'APPROVED') return [];
  const [candidate] = profile.dependsOn;
  const user = sampleId(candidate);
  const skills = /** @type {string[]} */ (profile.data.skills).filter(s =>
    /** @type {string[]} */ (job.data.skills).includes(s));
  if (!skills.length) throw new Error('NO_MATCHING_SKILLS');
  const position = job.data.position;
  const evidence = 'Dự án ' + profile.data.project + ' sử dụng ' + skills.join(', ') + '.';
  const questions = [
    'Bạn quản lý trạng thái với ' + skills[0] + ' như thế nào?',
    'Bạn kiểm tra dữ liệu biểu mẫu ở đâu?',
    'Bạn tối ưu thời gian tải danh sách ra sao?',
    'Bạn phản hồi thế nào khi nhận góp ý về giao diện?',
    'Bạn đã phối hợp với nhóm API trong dự án ' + profile.data.project + ' thế nào?',
  ].map((question, i) => ({ id: sampleId(cv.key + '/question/' + i), n: i + 1, question,
    type: i < 3 ? 'TECH' : 'BEHAVIOR' }));
  const recommendation = 'Kỹ năng phù hợp với vị trí ' + position + ' gồm ' + skills.join(', ') + '.';
  const draft = 'Tôi muốn phát triển ở vị trí ' + position + '. ' + evidence;
  const chat = 'Tôi cần ôn gì cho vị trí ' + position + '?';
  const answer = 'Hãy luyện ' + skills[0] + ' và trình bày cách bạn kiểm thử giao diện trong dự án ' + profile.data.project + '.';
  const logs = [
    { feature: 'RECOMMEND', prompt: 'Đối chiếu ' + job.data.jd + ' ' + evidence, response: recommendation },
    { feature: 'CV', prompt: 'Viết giới thiệu từ ' + evidence, response: draft },
    { feature: 'PRACTICE', prompt: 'Đặt năm câu hỏi cho ' + position,
      response: JSON.stringify(questions.map(({ question, type }) => ({ question, type }))) },
    { feature: 'CHAT', prompt: chat, response: answer },
  ];
  const data = { user, job: job.data.id, cv: cv.data.id, recommendation, draft, chat, answer,
    snapshot: JSON.stringify({ targetPosition: position, emphasizedSkills: skills, evidence }),
    at: new Date(Date.parse(anchor + 'T16:00:00+07:00') - 86400000).toISOString(),
    logs: JSON.stringify(logs), count: logs.length, questions: JSON.stringify(questions) };
  /** @type {Item[]} */
  const result = [];
  /** @param {string} kind @param {string[]} deps @param {string} [id] */
  function add(kind, deps, id) {
    const key = 'demo/' + kind + '/0002';
    result.push({ kind, key, group: 'demo', dependsOn: [candidate, ...deps], data: { ...data, id: id ?? sampleId(key) } });
    return key;
  }
  const rec = add('recommendation', [job.key, profile.key, job.key.replace('/job/', '/jobSkills/')], user);
  const summary = add('draft', [job.key, cv.key]);
  const practice = add('practice', [job.key]);
  const quiz = add('questions', [practice], sampleId(practice));
  const conversation = add('conversation', []);
  const messages = add('messages', [conversation], sampleId(conversation));
  const audit = add('aiLogs', [rec, summary, quiz, messages], user);
  add('aiUsage', [audit], user);
  return result;
}

/** @param {Adapters} registry */
export function registerAi(registry) {
  const job = registry.get('job');
  if (!job) throw new Error('MISSING_ADAPTER');
  job.resources = history;
  // MatchCalculator gives required skills 70%, preferred skills 30%. The seeded JD
  // has both. MatchServiceImpl orders catalog UUIDs and hashes normalized scores.
  registerRows(registry, 'recommendation', 'ai.job_recommendations', 'user_id',
    'job_id,score,explanation,ai_generated,fingerprint,created_at',
    `$2,round(70*round(avg(ratio) FILTER (WHERE required),10)
      +30*round(avg(ratio) FILTER (WHERE NOT required),10)),$3,true,
      left(encode(sha256(convert_to(string_agg(skill_id::text||'|'||required::text||'|'||min_score
        ||'|'||coalesce(trim_scale(verified_score)::text,'-')||';','' ORDER BY skill_id),'UTF8')),'hex'),32),$4
      FROM (SELECT j.skill_id,j.required,j.min_score,s.verified_score,
        least(1,round(coalesce(s.verified_score,0)/j.min_score,10)) AS ratio
        FROM company.job_skills j LEFT JOIN profile.skill_scores s ON s.user_id=$1 AND s.skill_id=j.skill_id
        WHERE j.job_id=$2) inputs HAVING count(*)=3`,
    ({ data: d }) => [d.job, d.recommendation, d.at], true);
  registerRows(registry, 'draft', 'ai.ai_drafts', 'id',
    'user_id,cv_id,section,target_job_id,input_snapshot,output,warnings,status,created_at',
    "$2,$3,'SUMMARY',$4,$5,$6,'[]','DRAFT',$7",
    ({ data: d }) => [d.user,d.cv,d.job,d.snapshot,d.draft,d.at]);
  registerRows(registry, 'practice', 'ai.interview_practices', 'id',
    'user_id,job_id,job_title,status,created_at', "$2,j.id,j.title,'IN_PROGRESS',$4 FROM company.jobs j WHERE j.id=$3",
    ({ data: d }) => [d.user,d.job,d.at]);
  registerRows(registry, 'questions', 'ai.practice_questions', 'practice_id',
    'id,q_order,question,type', 'id,n,question,type FROM jsonb_to_recordset($2::jsonb) q(id uuid,n int,question text,type text)',
    ({ data: d }) => [d.questions], true);
  registerRows(registry, 'conversation', 'ai.chat_conversations', 'id',
    'user_id,title,mode,created_at', "$2,$3,'CAREER',$4", ({ data: d }) => [d.user,d.chat,d.at]);
  registerRows(registry, 'messages', 'ai.chat_messages', 'conversation_id',
    'role,content,created_at', `role,content,$4 FROM (VALUES (1,'USER',$2),(2,'ASSISTANT',$3))
      m(n,role,content) ORDER BY n`, ({ data: d }) => [d.chat,d.answer,d.at], true);
  registerRows(registry, 'aiLogs', 'ai.ai_logs', 'user_id',
    'feature,provider,model,prompt_masked,response,status,created_at',
    `feature,'MOCK','mock',prompt,response,'OK',$3 FROM jsonb_to_recordset($2::jsonb)
      l(feature text,prompt text,response text)`, ({ data: d }) => [d.logs,d.at], true);
  registerRows(registry, 'aiUsage', 'ai.ai_usage', 'user_id', 'usage_date,count',
    "($2::timestamptz AT TIME ZONE 'Asia/Ho_Chi_Minh')::date,$3", ({ data: d }) => [d.at,d.count], true);
  protect(registry, 'profile', [
    ['ai.ai_drafts','project_id','','id','ANY(SELECT id FROM profile.portfolio_projects WHERE user_id=$1)'],
  ]);
  protect(registry, 'cv', [['ai.ai_drafts','cv_id','draft']]);
  protect(registry, 'candidate', [
    ['ai.ai_drafts','user_id','draft'], ['ai.interview_practices','user_id','practice'],
    ['ai.chat_conversations','user_id','conversation'], ['ai.job_recommendations','user_id','recommendation','user_id'],
    ['ai.ai_usage','user_id','aiUsage','user_id'], ['ai.ai_logs','user_id','aiLogs','user_id'],
  ]);
}
