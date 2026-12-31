import { randomBytes } from 'node:crypto';
import bcrypt from 'bcryptjs';

/** @import { IncomingMessage } from 'node:http' */
/** @typedef {{owner:string, runId:string, generation:number, origin:string, state:string}} Scope */
/** @typedef {{owner:string, runId:string, generation:number, expires:number, reference?:string}} Session */

/** @param {IncomingMessage} request @param {Scope} run */
export function validRequest({ headers, method }, { origin, state }) {
  return state === 'READY' && headers.host === new URL(origin).host
    && (!headers.origin ? ['GET','HEAD'].includes(method ?? '') : headers.origin === origin)
    && (!headers['sec-fetch-site'] || ['same-origin','none'].includes(headers['sec-fetch-site']));
}

/** @param {IncomingMessage} request @param {Scope} run @param {Session | undefined} session */
export function allow(request, run, session) {
  return validRequest(request, run) && !!session && session.owner === run.owner
    && session.runId === run.runId && session.generation === run.generation && session.expires > Date.now();
}

/** @param {Scope} scope @param {string} hash */
export function sessions({ owner, runId, generation, origin }, hash) {
  if (!/^\$2[aby]\$1[0-4]\$[./0-9A-Za-z]{53}$/.test(hash)) throw new Error('INVALID_HASH');
  const secure = origin.startsWith('https:');
  const name = secure ? '__Host-sample=' : 'sample-local=';
  /** @type {Map<string,Session>} */
  const active = new Map();
  let attempts = 0;
  let until = 0;
  return {
    /** @param {string|null} subject @param {string|null} password */
    async login(subject, password) {
      const now = Date.now();
      if (now >= until) {
        until = now + 60000;
        attempts = 0;
      }
      if (++attempts > 5) throw new Error('LIMIT');
      if (typeof password !== 'string' || !password || bcrypt.truncates(password)
          || !await bcrypt.compare(password, hash) || owner !== subject) return null;
      attempts = 0;
      for (const [id, value] of active) if (value.expires <= now) active.delete(id);
      if (active.size >= 16) active.delete(active.keys().next().value ?? "");
      const id = randomBytes(32).toString('hex');
      active.set(id, { owner, generation, runId, expires: now + 1800000 });
      return name + id + '; Path=/; HttpOnly;' + (secure ? ' Secure;' : '') + ' SameSite=Strict; Max-Age=1800';
    },
    read(cookie = '') {
      const fields = cookie.split(';').map(s => s.trim()).filter(s => s.startsWith(name));
      return fields.length === 1 ? active.get(fields[0].slice(name.length)) : undefined;
    },
  };
}
