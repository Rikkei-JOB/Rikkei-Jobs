import { sampleId } from './people.mjs';
import { at, DAY, offerRequest, outcome, vietnamDate } from './offers.mjs';

/** @import { Item } from '../types.mjs' */

/** @param {string} date */
const midnight = date => Date.parse(date + 'T00:00:00+07:00');

/** @param {Item[]} items @param {string} anchor @returns {Item[]} */
export function buildTimeline(items, anchor) {
  const today = midnight(anchor);
  const byKey = new Map(items.map(i => [i.key, i]));
  const schedules = new Map(items.filter(i => i.kind === 'interview').map(i => [i.dependsOn[0], i]));
  const used = new Set();
  const result = [...items];
  const offers = ['DECLINED', 'EXPIRED', 'REVOKED', 'SENT', 'ACCEPTED'];
  for (const app of items.filter(i => i.kind === 'application')) {
    const { key, group } = app;
    const [candidate, cv, jobKey] = app.dependsOn;
    const job = byKey.get(jobKey);
    if (!job || !['APPROVED','CLOSED'].includes(String(job.data.status))) throw new Error('UNPUBLISHED_JOB');
    const [company, hr] = job.dependsOn;
    app.dependsOn.push(company);
    const [userId, jobId, companyId, hrId] = [candidate, jobKey, company, hr].map(sampleId);
    const id = sampleId(key);
    const n = Number(key.split('/').at(-1));
    const interview = schedules.get(key);
    const demo = group === 'demo';
    const ready = demo && n === 1;
    const onboard = demo && n === 2;
    const future = demo && n === 3;
    const cancelled = demo && n === 4;
    const failed = interview && !cancelled && n > 5 && (n % 3 === 0 || job.data.status === 'CLOSED');
    const status = !interview || ready || future || cancelled || failed ? null
      : onboard ? 'ACCEPTED' : offers[(n - 1) % offers.length];
    const recent = ready || onboard || future || cancelled || status === 'SENT';
    // History leaves room for booking, a decision and the start date. Jobs were reviewed at 08:00.
    const day = recent ? today - 12 * DAY : Math.min(midnight(String(app.data.date)), today - (interview ? 18 : 1) * DAY);
    const submitted = !interview && n % 4 === 1 && app.data.date === anchor ? at(today) : at(day, 10);
    const start = onboard ? today : recent ? today + 7 * DAY : day + 15 * DAY;
    const request = offerRequest(start, job.data);
    if (ready || onboard) Object.assign(app.data, { scenario: ready ? 'UT-OFFER-01' : 'UT-OFFER-02', offerRequest: request });

    /** @param {string} kind @param {string[]} dependsOn @param {object} row @param {string} [suffix] */
    function add(kind, dependsOn, row, suffix = '') {
      const child = key.replace('/application/', '/' + kind + '/') + suffix;
      result.push({ key: child, group, kind, dependsOn, data: { id: kind === 'snapshot' ? id : sampleId(child), row } });
      return child;
    }
    const changes = [{ target: 'SUBMITTED', actor: candidate, time: submitted }];
    /** @param {string} target @param {string} actor @param {string} time */
    const change = (target, actor, time) => changes.push({ target, actor, time });
    const stage = ['SUBMITTED','SCREENING','REJECTED','WITHDRAWN'][(n - 1) % 4];
    if (interview || stage === 'SCREENING' || stage === 'REJECTED') change('SCREENING', hr, at(day, 13));
    if (!interview) {
      if (stage === 'REJECTED') change(stage, hr, at(day, 16));
      if (stage === 'WITHDRAWN') change(stage, candidate, at(day, 15));
    } else {
      change('INTERVIEW', hr, at(day + DAY, 10));
      let booking = future || cancelled ? today + 4 * DAY : day + 3 * DAY;
      let hour = 9;
      while (used.has(hr + at(booking, hour)) || used.has(candidate + at(booking, hour))) {
        if (++hour === 17) { hour = 9; booking += DAY; }
      }
      const scheduled = at(booking, hour);
      used.add(hr + scheduled);
      used.add(candidate + scheduled);
      const email = byKey.get(hr)?.data.email;
      const round = add('interviewRound', [key, hr], {
        application_id: id, round_no: 1, name: 'Phỏng vấn chuyên môn', interviewer_email: email,
        scheduled_at: cancelled ? null : scheduled, result: cancelled || future ? 'PENDING' : failed ? 'FAIL' : 'PASS',
        score: cancelled || future ? null : failed ? 42 : 85, created_at: at(day + DAY, 11),
      });
      const base = { round_id: sampleId(round), created_by: hrId };
      const cancellation = cancelled ? { cancelled_by: hrId, cancelled_at: at(day + 2 * DAY, 15),
        cancel_reason: 'Điều chỉnh thời gian phỏng vấn' } : {};
      const replacement = cancelled ? add('interviewSlot', [round, hr], {
        ...base, proposal_id: sampleId(key + '/next'), status: 'OPEN', start_at: at(booking + DAY, hour),
        end_at: at(booking + DAY, hour + 1), created_at: cancellation.cancelled_at,
      }, '/next') : null;
      const slot = add('interviewSlot', [round, hr, ...replacement ? [replacement] : []], {
        ...base, ...cancellation, proposal_id: sampleId(key + '/proposal'), start_at: scheduled,
        end_at: at(booking, hour + 1), status: cancelled ? 'CANCELLED' : 'PICKED',
        created_at: at(day + DAY, 12), replaced_by: replacement && sampleId(replacement),
      });
      interview.dependsOn.push(round, slot, candidate, hr);
      interview.data.row = {
        ...cancellation, round_id: sampleId(round), slot_id: sampleId(slot),
        meet_url: 'https://meet.example.test/' + interview.data.id,
        status: cancelled ? 'CANCELLED' : future ? 'SCHEDULED' : 'DONE', candidate_id: userId,
        candidate_email: byKey.get(candidate)?.data.email, interviewer_email: email, created_at: at(day + DAY, 15),
      };
      if (failed) change('REJECTED', hr, at(booking + DAY, 10));
      if (status) {
        const sent = at(booking + DAY, 10);
        const answered = at(booking + 2 * DAY, 11);
        if (answered >= request.responseDeadline) throw new Error('INVALID_DEADLINE');
        change('OFFER', hr, sent);
        const history = key.replace('/application/', '/applicationHistory/') + '/' + changes.length;
        const offer = add('offer', [key, history, hr, interview.key], {
          application_id: id, version: 1, sent_history_id: sampleId(history), position: request.position,
          salary: request.salary, start_date: request.startDate, response_deadline: request.responseDeadline,
          created_at: sent, status, responded_at: ['ACCEPTED','DECLINED'].includes(status) ? answered : null,
          decline_reason: status === 'DECLINED' ? 'Đã nhận công việc khác' : null,
          revoked_by: status === 'REVOKED' ? hrId : null, revoked_at: status === 'REVOKED' ? answered : null,
          revoke_reason: status === 'REVOKED' ? 'Điều chỉnh đãi ngộ' : null,
        });
        if (status !== 'SENT') change(String(outcome.get(status)), status === 'REVOKED' || status === 'EXPIRED' ? hr : candidate,
          status === 'EXPIRED' ? request.responseDeadline : answered);
        if (status === 'ACCEPTED') add('employment', [key, offer, candidate, jobKey, company], {
          application_id: id, company_id: companyId, job_id: jobId, user_id: userId, position: request.position,
          start_date: request.startDate, confirmed_at: onboard ? null : at(start, 9),
        });
      }
    }

    const last = changes[changes.length - 1];
    app.data.date = vietnamDate(Date.parse(submitted));
    app.data.status = last.target;
    app.data.row = {
      job_id: jobId, company_id: companyId, user_id: userId, cv_id: sampleId(cv),
      cv_snapshot_url: '/api/v1/recruitment/applications/' + id + '/cv',
      status: last.target, created_at: submitted, updated_at: last.time,
    };
    changes.forEach(({ target, actor, time }, i) => add('applicationHistory', [key, actor], {
      application_id: id, from_status: changes[i - 1]?.target ?? null, to_status: target,
      actor_id: sampleId(actor), created_at: time,
    }, '/' + (i + 1)));
    add('candidateNotification', [key, candidate], {
      user_id: userId, application_id: id, event_key: 'sample:' + id, type: 'APPLICATION_STATUS',
      title: 'Cập nhật trạng thái ứng tuyển', body: 'Xem tiến độ ứng tuyển vị trí ' + job.data.position + '.',
      href: '/candidate/applications/' + id, created_at: last.time,
    });
    add('snapshot', [key, cv.replace('/cv/', '/profilePdf/'), cv], {});
  }
  return result;
}
