const express = require('express');
const fs = require('node:fs');
const path = require('node:path');
const { BlockList, isIP } = require('node:net');
const { createHash, randomUUID, timingSafeEqual } = require('node:crypto');
const { isDeepStrictEqual } = require('node:util');

const networks = new BlockList();
for (const [address, bits] of [['127.0.0.0', 8], ['10.0.0.0', 8], ['172.16.0.0', 12], ['192.168.0.0', 16]]) {
  networks.addSubnet(address, bits);
}
networks.addAddress('::1', 'ipv6');
networks.addSubnet('fc00::', 7, 'ipv6');

function privateAddress(ip) {
  return !!isIP(ip) && networks.check(ip, isIP(ip) === 6 ? 'ipv6' : 'ipv4');
}

const digest = value => createHash('sha256').update(value).digest();
const fingerprint = bundle => digest(JSON.stringify(bundle)).toString('hex');
const pair = row => JSON.stringify([row.lmsUserId, row.courseId]);
const record = value => value && typeof value === 'object' && !Array.isArray(value);
const validString = value => typeof value === 'string' && value.length > 0 && value.trim() === value;
const groups = { users: 'lmsUserId', courses: 'courseId', batches: 'batchId', jobs: 'jobId', cvs: 'id' };
const maps = ['lmsResults', 'examResults', 'internships'];
const baseBundle = { version: 'base', catalog: {}, rows: [] };

function check(condition, status = 409) {
  if (!condition) throw Object.assign(new Error('Campus conflict'), { status });
}

function merge(base, catalog) {
  check(record(catalog) && Object.keys(catalog).every(k => Object.hasOwn(groups, k) || maps.includes(k)), 400);
  const result = { ...base };
  for (const [name, id] of Object.entries(groups)) {
    const additions = catalog[name] ?? [];
    check(Array.isArray(additions), 400);
    result[name] = [...(base[name] || []), ...additions];
    const keys = [id];
    if (name === 'users') keys.push('email', 'id');
    for (const key of keys) {
      const known = new Set();
      for (const item of result[name]) {
        check(record(item), 400);
        if (key === 'id' && name === 'users' && item.id === undefined) continue;
        check(validString(item[key]), 400);
        const value = item[key].toLowerCase();
        check(!known.has(value));
        known.add(value);
      }
    }
  }

  const added = new Map();
  for (const user of catalog.users || []) {
    check(/^lms-[a-z0-9_-]{1,90}$/.test(user.lmsUserId) && validString(user.fullName)
      && /^[^@\s]+@sample\.rikkeijobs\.test$/i.test(user.email)
      && ['CANDIDATE', 'MENTOR', 'STAFF'].includes(user.role), 400);
    added.set(user.lmsUserId, user);
  }
  for (const key of maps) {
    const values = catalog[key] ?? {};
    check(record(values), 400);
    for (const [id, items] of Object.entries(values)) {
      check(added.has(id) && !Object.hasOwn(base[key] || {}, id) && Array.isArray(items));
    }
    result[key] = { ...base[key], ...values };
  }
  for (const cv of catalog.cvs || []) check(validString(cv.ownerId), 400);
  for (const course of catalog.courses || []) check(!course.skills || Array.isArray(course.skills), 400);
  return result;
}

function validate(base, bundle) {
  check(record(bundle) && Array.isArray(bundle.rows), 400);
  const db = merge(base, bundle.catalog);
  const candidates = new Set((bundle.catalog.users || []).filter(u => u.role === 'CANDIDATE').map(u => u.lmsUserId));
  const courses = new Set(db.courses.map(c => c.courseId));
  const pairs = new Set();
  for (const row of bundle.rows) {
    check(record(row) && candidates.has(row.lmsUserId) && courses.has(row.courseId)
      && validString(row.enrolledAt) && Number.isFinite(Date.parse(row.enrolledAt))
      && Number.isFinite(row.progress) && row.progress >= 0 && row.progress <= 100
      && ['ENROLLED', 'IN_PROGRESS', 'COMPLETED'].includes(row.status)
      && ((row.score === null && row.status !== 'COMPLETED')
        || (Number.isFinite(row.score) && row.score >= 0 && row.score <= 10)), 400);
    check(!pairs.has(pair(row)));
    pairs.add(pair(row));
  }
  return db;
}

// Compare against the last published sample, never against a stale copy of
// the live rows taken at stage time. A changed teacher grade is not ours.
function reconcile(active, next, rows, members) {
  const managed = new Map(active.rows.map(row => [pair(row), row]));
  const desired = new Map(next.rows.map(row => [pair(row), row]));
  const changed = (name, key) => {
    const ids = new Set((active.catalog[name] || []).map(item => item[key]));
    for (const item of next.catalog[name] || []) {
      if (!ids.delete(item[key])) ids.add(item[key]);
    }
    return ids;
  };
  const users = changed('users', 'lmsUserId');
  const courses = changed('courses', 'courseId');
  const batches = changed('batches', 'batchId');
  for (const member of members) check(!users.has(member.lmsUserId) && !batches.has(member.batchId));
  const merged = [];
  const seen = new Set();
  for (const live of rows) {
    const id = pair(live);
    check(!seen.has(id));
    seen.add(id);
    const prior = managed.get(id);
    const replacement = desired.get(id);
    if (!prior) {
      check(!replacement && !users.has(live.lmsUserId) && !courses.has(live.courseId));
      merged.push(live);
    } else {
      if (!isDeepStrictEqual(live, prior)) {
        check(isDeepStrictEqual(prior, replacement));
        merged.push(live);
      } else if (replacement) merged.push(replacement);
      managed.delete(id);
      desired.delete(id);
    }
  }
  check(!managed.size);
  return merged.concat([...desired.values()]);
}

function mountCatalog(app, store, base, members, changed, config = process.env) {
  const router = express.Router();
  app.use('/internal/samples/catalog', router);
  const key = config.LMS_SAMPLE_KEY;
  const enabled = config.LMS_SAMPLE_ENABLED === 'true';
  const hidden = (_req, res) => res.sendStatus(404);
  if (!enabled) {
    if (store.version !== 'base') throw new Error('Restore the base catalog before disabling samples');
    router.use(hidden);
    return { catalog: {}, merge: data => data };
  }
  if (!store.directory || !validString(key) || key.length < 16
      || [config.SERVICE_KEY, config.INTERNAL_SERVICE_KEY, config.LMS_GRADING_KEY].includes(key)) {
    throw new Error('Configure a private Campus store and separate sample key');
  }
  fs.mkdirSync(store.directory, { mode: 0o700, recursive: true });
  function filename(version) {
    check(typeof version === 'string' && /^[a-z0-9][a-z0-9_-]{0,95}$/.test(version), 400);
    return path.join(store.directory, 'version-' + version + '.json');
  }
  function read(version) {
    if (version === 'base') return baseBundle;
    const file = filename(version);
    check(fs.existsSync(file), 404);
    const stored = JSON.parse(fs.readFileSync(file, 'utf8'));
    check(stored.bundle?.version === version && stored.fingerprint === fingerprint(stored.bundle));
    return stored.bundle;
  }
  let active = read(store.version);
  validate(base(), active);
  reconcile(active, active, store.rows, members);

  router.use((req, res, next) => {
    res.set('Cache-Control', 'no-store');
    if (!privateAddress(req.socket.remoteAddress) || req.get('origin') || req.get('forwarded')
        || req.get('x-forwarded-for') || req.get('x-forwarded-host')
        || !timingSafeEqual(digest(req.get('X-Sample-Key') || ''), digest(key))) return hidden(req, res);
    next();
  });
  router.post('/stage', express.json({ limit: '16mb' }));
  router.use(express.json({ limit: '2kb' }));
  router.use((req, _res, next) => {
    check(req.body?.expectedVersion === store.version);
    if (req.body.lease !== undefined) check(store.owns(req.body.lease), 423);
    next();
  });

  router.post('/snapshot', (_req, res) => {
    res.json({ version: store.version, catalog: merge(base(), active.catalog), rows: store.rows });
  });
  router.post('/freeze', (req, res) => {
    const { lease, ttlMs = 30000 } = req.body;
    check(Number.isSafeInteger(ttlMs) && ttlMs > 0 && ttlMs <= 60000, 400);
    check(lease === undefined ? !store.frozen() : store.owns(lease), 423);
    const token = lease || randomUUID();
    store.setLease({ lease: token, expires: Date.now() + ttlMs });
    res.json({ lease: token });
  });
  router.post('/release', (req, res) => {
    check(store.owns(req.body.lease), 423);
    store.setLease(null);
    res.sendStatus(204);
  });
  router.post('/stage', (req, res) => {
    check(!store.frozen() || store.owns(req.body.lease), 423);
    const bundle = req.body.bundle;
    const file = filename(bundle?.version);
    check(bundle.version !== 'base');
    validate(base(), bundle);
    reconcile(active, bundle, store.rows, members);
    let stored = bundle;
    if (fs.existsSync(file)) {
      stored = read(bundle.version);
      check(isDeepStrictEqual(stored, bundle));
    } else {
      const contents = JSON.stringify({ bundle, fingerprint: fingerprint(bundle) });
      fs.writeFileSync(file + '.tmp', contents, { mode: 0o600, flush: true });
      fs.renameSync(file + '.tmp', file);
    }
    res.json({ realId: bundle.version, fingerprint: fingerprint(stored) });
  });
  router.post(['/activate', '/restore'], (req, res) => {
    check(store.owns(req.body.lease), 423);
    const next = read(req.body.version);
    const db = validate(base(), next);
    const rows = reconcile(active, next, store.rows, members);
    if (active.version !== next.version) {
      store.publish(req.body.lease, next.version, rows);
      changed(db, active.catalog);
      active = next;
    }
    res.sendStatus(204);
  });
  router.use(hidden);
  router.use((error, _req, res, _next) => {
    res.sendStatus([400, 404, 409, 413, 423].includes(error.status) ? error.status : 500);
  });
  return { get catalog() { return active.catalog; }, merge: data => validate(data, active) };
}

module.exports = { mountCatalog, privateAddress };
