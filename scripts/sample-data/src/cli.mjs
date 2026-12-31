import { parseRequest, runIdPattern } from './request.mjs';

/** @import { Actor, Metrics, Request, Report } from './types.mjs' */

const metricNames = /** @type {const} */ (['created', 'updated', 'deleted', 'preserved', 'expected', 'actual']);
const label = /^[a-z0-9][a-z0-9._-]*$/i;
const logicalKey = /^[a-z0-9_-]+(?:\/[a-z0-9_-]+){2}$/i;

/** @param {unknown} value */
function safeLabel(value, pattern = label) {
  return typeof value === 'string' && pattern.test(value) ? value : undefined;
}

/** @param {unknown} value */
function quantity(value) {
  return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0 ? value : 0;
}

/** @param {Metrics | undefined} counts */
function metrics(counts) {
  return Object.fromEntries(metricNames.map(name => [name, quantity(counts?.[name])]));
}

/** @param {Report['conflicts']} findings */
function publicFindings(findings) {
  return findings.map(finding => ({
    code: safeLabel(finding?.code, /^[A-Z][A-Z0-9_]*$/) ?? 'UNKNOWN',
    key: safeLabel(finding?.key, logicalKey),
  }));
}

/** @param {Partial<import('./engine/verify.mjs').ExecutionReport>} report */
function publicReport(report) {
  const byKind = Object.entries(report.counts?.byKind ?? {})
    .filter(([kind]) => safeLabel(kind))
    .map(([kind, counts]) => [kind, metrics(counts)]);

  // Only machine codes and logical sample keys are public. Never print raw rows or errors.
  return {
    counts: { ...metrics(report.counts), byKind: Object.fromEntries(byKind) },
    conflicts: publicFindings(report.conflicts ?? []),
    warnings: report.warnings && publicFindings(report.warnings),
    digest: safeLabel(report.digest, /^[a-f0-9]{64}$/),
    version: safeLabel(report.version) ?? null,
    runId: safeLabel(report.runId, runIdPattern),
    generation: quantity(report.generation) || undefined,
    elapsedMs: Number.isFinite(report.elapsedMs) && (report.elapsedMs ?? 0) > 0 ? report.elapsedMs : 0,
    bytes: quantity(report.bytes),
    phase: safeLabel(report.phase) ?? 'unknown',
    exitCode: [0, 2, 3, 4, 5].find(code => code === report.exitCode) ?? 5,
  };
}

/**
 * @param {string[]} argv
 * @param {Actor} actor
 * @param {(request: Request) => Promise<Report>} execute
 * @param {import('./runs/lifecycle.mjs').RunHost} [runHost] Trusted host coordinator. No client is opened for the other scope.
 * @param {boolean} [installed] Only the installed, locked shared tool passes true.
 * @returns {Promise<number>}
 */
export async function main(argv, actor, execute, runHost, installed = false) {
  let request;
  try {
    request = parseRequest(argv, actor);
  } catch (error) {
    const code = safeLabel(error instanceof Error && error.message, /^[A-Z][A-Z0-9_]*$/) ?? 'INVALID_ARGUMENTS';
    console.log(JSON.stringify(publicReport({ exitCode: 2, phase: 'request', conflicts: [{ code }] })));
    return 2;
  }

  // Arbitrary callbacks and fixtures have no shared write access by default.
  const isolated = request.scope === 'run' && runHost;
  if (!request.dryRun && !isolated && !(installed && request.scope === 'shared')) {
    console.log(JSON.stringify(publicReport({ exitCode: 4, phase: 'adapters', conflicts: [{ code: 'INCOMPLETE_ADAPTERS' }] })));
    return 4;
  }

  let output;
  try {
    if (isolated) {
      const { executeRun } = await import('./runs/lifecycle.mjs');
      const report = await executeRun(isolated, actor, request);
      output = publicReport(report);
      if (report.exitCode === 0 && report.scenario) {
        Object.assign(output, {
          scenario: safeLabel(report.scenario),
          anchor: safeLabel(report.anchor, /^\d{4}-\d{2}-\d{2}$/),
          roles: report.roles,
          origin: safeLabel(report.origin, /^https?:\/\/jobs-[a-f0-9-]{36}-g[1-9]\d*\.[a-z0-9.-]+(?::\d{1,5})?$/),
          instructions: report.phase === 'READY'
            ? 'Mở địa chỉ bản sao, đăng nhập bằng tài khoản kiểm thử rồi chọn vai trò của kịch bản.'
            : undefined,
        });
      }
    } else {
      output = publicReport(await execute(request));
    }
  } catch {
    output = publicReport({ exitCode: 5, phase: 'execute', conflicts: [{ code: 'EXECUTION_FAILED' }] });
  }
  console.log(JSON.stringify(output));
  return output.exitCode;
}
