/** @param {string} now @param {string} startDate */
export function canConfirm(now, startDate) {
  return Date.parse(now) >= Date.parse(startDate + 'T00:00:00+07:00');
}

export const outcome = new Map([
  ['SENT', 'OFFER'], ['ACCEPTED', 'HIRED'], ['DECLINED', 'REJECTED'],
  ['EXPIRED', 'REJECTED'], ['REVOKED', 'INTERVIEW'],
]);

/** @param {number} day @param {number} [hour] */
export const at = (day, hour = 0) => new Date(day + hour * 3600000).toISOString();

/** @param {number} day */
export const vietnamDate = day => at(day, 7).slice(0, 10);

export const DAY = 86400000;

/** @param {number} start @param {Record<string,unknown>} job */
export function offerRequest(start, job) {
  return {
    branchId: job.branchId, salary: job.salaryMax, position: job.position,
    startDate: vietnamDate(start), responseDeadline: at(start - 2 * DAY, 17),
  };
}
