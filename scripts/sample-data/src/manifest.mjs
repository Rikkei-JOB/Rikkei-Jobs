import { createHash } from 'node:crypto';
import { populatePeople } from './domain/people.mjs';
import { groups, profileLevels, quotas } from './quotas.mjs';

/** @import { Item, Manifest, Request } from './types.mjs' */

/** @param {Item} a @param {Item} b */
function byKey(a, b) {
  return a.key < b.key ? -1 : a.key > b.key ? 1 : 0;
}

/**
 * @param {Item[]} items
 * @returns {Item[]}
 */
export function toposort(items) {
  if (items.some(item => !item.key)) throw new Error('MISSING_KEY');
  const byId = new Map(items.map(item => [item.key, item]));
  if (byId.size !== items.length) throw new Error('DUPLICATE_KEY');

  const visiting = new Set();
  const done = new Set();
  /** @type {Item[]} */
  const ordered = [];

  /** @param {string} key */
  function visit(key) {
    if (done.has(key)) return;
    const item = byId.get(key);
    if (!item) throw new Error('MISSING_DEPENDENCY');
    if (visiting.has(key)) throw new Error('DEPENDENCY_CYCLE');
    visiting.add(key);
    item.dependsOn.forEach(visit);
    visiting.delete(key);
    done.add(key);
    ordered.push(item);
  }

  for (const item of items.toSorted(byKey)) visit(item.key);
  return ordered;
}

/**
 * The anchor already denotes a date in Asia/Ho_Chi_Minh. Use UTC fields only
 * for arithmetic. Day zero of the next month is the last day of this one.
 * @param {string} anchor
 */
function historyDates(anchor) {
  const date = new Date(anchor);
  if (!(date.getUTCFullYear() > 0) || date.toISOString().slice(0, 10) !== anchor) {
    throw new Error('INVALID_ANCHOR');
  }
  const day = date.getUTCDate();
  return Array.from({ length: 12 }, (_, i) => {
    const end = new Date(date);
    const monthsBack = 11 - i;
    end.setUTCMonth(date.getUTCMonth() - monthsBack + 1, 0);
    end.setUTCDate(Math.min(day, end.getUTCDate()));
    return end.toISOString().slice(0, 10);
  });
}

/** @param {Item[]} items @param {string} seed */
function seededOrder(items, seed) {
  return items
    .map(item => ({ item, rank: createHash('sha256').update(seed).update('\0').update(item.key).digest() }))
    .sort((a, b) => Buffer.compare(a.rank, b.rank) || byKey(a.item, b.item))
    .map(({ item }) => item);
}

/**
 * The caller persists the returned anchor and passes it back on replay.
 * @param {Request} req
 * @param {{version: string, seed: string, anchor?: string}} options
 * @returns {Manifest}
 */
export function buildManifest(req, { version, seed, anchor }) {
  const { size } = req;
  if (req.scope === 'shared' && (req.action === 'reset' || (req.action === 'seed' && anchor == null))) {
    anchor = req.anchor ?? anchor;
  }
  if (!anchor || !/^\d{4}-\d{2}-\d{2}$/.test(anchor)) throw new Error('INVALID_ANCHOR');
  const dates = historyDates(anchor);
  const quota = quotas[size];
  const staff = 'shared/staff/0001';
  /** @type {Item[]} */
  const items = [{ key: staff, group: 'shared', kind: 'staff', dependsOn: [], data: {} }];

  groups.forEach((group, g) => {
    /**
     * @param {string} kind
     * @param {number} count
     * @param {(i: number) => string[]} dependencies
     */
    function add(kind, count, dependencies = () => []) {
      return Array.from({ length: count }, (_, i) => {
        const key = [group, kind, String(i + 1).padStart(4, '0')].join('/');
        /** @type {Item} */
        const item = { key, kind, group, dependsOn: dependencies(i), data: {} };
        items.push(item);
        return item;
      });
    }

    const people = add('candidate', quota.candidate[g]);
    const profiles = add('profile', people.length, i => [people[i].key]);
    const cvs = add('cv', people.length, i => [profiles[i].key]);
    seededOrder(profiles, seed).forEach((profile, i) => {
      profile.data = { isPublic: i % 4 !== 0, incomplete: i % 5 === 0, readOnlyRefs: ['skills'] };
    });

    const companies = add('company', quota.company[g]);
    const hr = add('hr', quota.hr[g], i => [companies[i % companies.length].key]);
    const jobs = add('job', quota.job[g], i => {
      const author = hr[i % hr.length];
      return [author.dependsOn[0], author.key];
    });
    jobs.forEach((job, i) => {
      job.data.readOnlyRefs = ['positions', 'skills'];
      job.data.status = ['DRAFT', 'PENDING', 'CLOSED'][jobs.length - i - 1] ?? 'APPROVED';
    });
    const published = jobs.filter(job => job.data.status === 'APPROVED' || job.data.status === 'CLOSED');

    // Leave some candidates without applications. In each subsequent pass
    // an applicant advances to a different job while retaining their own CV.
    const active = Math.min(people.length - 1, Math.floor(quota.application[g] * 0.8));
    const applications = add('application', quota.application[g], i => {
      const person = i % active;
      const job = (person + Math.floor(i / active)) % published.length;
      return [people[person].key, cvs[person].key, published[job].key];
    });
    seededOrder(applications, seed).forEach((application, i) => {
      application.data.date = dates[i % dates.length];
    });
    add('interview', quota.interview[g], i => [applications[i].key]);

    const mentors = add('mentor', quota.mentor[g]);
    add('course', quota.course[g], i => [mentors[i % mentors.length].key, staff]);
  });

  // Assign global quotas before selecting a group so a partial seed agrees with all.
  const levels = Object.entries(profileLevels[size]).flatMap(([level, count]) => Array(count).fill(level));
  seededOrder(items.filter(item => item.kind === 'profile'), seed).forEach((profile, i) => {
    profile.data.level = levels[i];
  });
  populatePeople(items);
  const selected = items.filter(item => req.group === 'all' || item.group === req.group || item.group === 'shared');
  return { version, seed, anchor, size, items: selected.sort(byKey) };
}
