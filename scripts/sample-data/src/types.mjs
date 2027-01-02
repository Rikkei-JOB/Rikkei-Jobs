/**
 * @typedef {'local' | 'ec2' | 'demo' | 'staging'} Environment
 * @typedef {'demo' | 'testing' | 'bulk'} Group
 * @typedef {'compact' | 'full'} Size
 *
 * @typedef {object} Request
 * @property {Environment} env
 * @property {'status' | 'verify' | 'seed' | 'update' | 'reset' | 'clean'} action
 * @property {'shared' | 'run'} scope
 * @property {Group | 'all'} group
 * @property {Size} size
 * @property {boolean} dryRun
 * @property {string} [scenario]
 * @property {string} [runId] UUID issued by the run registry.
 * @property {string} [requestId]
 * @property {string} [anchor] YYYY-MM-DD in Asia/Ho_Chi_Minh.
 *
 * @typedef {object} Actor Authenticated by the launcher, never parsed from argv.
 * @property {string} subject
 * @property {Environment[]} environments
 * @property {Array<'read' | 'write:shared' | 'manage:run'>} permissions
 *
 * @typedef {object} Manifest
 * @property {string} version
 * @property {string} seed
 * @property {string} anchor
 * @property {Size} size
 * @property {Item[]} items
 *
 * @typedef {object} Item
 * @property {string} key
 * @property {string} kind
 * @property {Group | 'shared'} group
 * @property {string[]} dependsOn
 * @property {Record<string, unknown>} data
 *
 * @typedef {Item & {realId: string, fingerprint: string, version: string,
 *   scopeId: string, generation: number}} Entry
 * @typedef {{code: string, key?: string}} Finding
 * @typedef {{action: 'create' | 'update' | 'delete' | 'preserve', item: Item, entry?: Entry}} Operation
 * @typedef {{orderedOps: Operation[], conflicts: Finding[], digest: string}} Plan
 *
 * @typedef {object} Metrics
 * @property {number} created
 * @property {number} updated
 * @property {number} deleted
 * @property {number} preserved
 * @property {number} expected
 * @property {number} actual
 *
 * @typedef {object} Report
 * @property {Metrics & {byKind: Record<string, Metrics>}} counts
 * @property {Finding[]} conflicts
 * @property {string | null} version
 * @property {string} [runId]
 * @property {number} [generation]
 * @property {number} elapsedMs
 * @property {number} bytes
 * @property {string} phase
 * @property {0 | 2 | 3 | 4 | 5} exitCode Success, invalid request, conflict, unmet prerequisite, incomplete/failed verification.
 *
 * @typedef {object} Observed
 * @property {Record<string, unknown> | null} byId
 * @property {Record<string, unknown> | null} byNaturalKey
 * @property {string | null} fingerprint
 * @property {object[]} references
 *
 * @typedef {{realId: string, fingerprint: string, file?: string}} Receipt
 *
 * @typedef {object} Context Tables, file paths and internal clients are supplied by trusted configuration.
 * @property {object} client PostgreSQL transaction client supplied by the executor.
 * @property {object} files
 * @property {object} internal
 * @property {Map<string, string>} ids
 * @property {string} scopeId
 * @property {number} generation
 *
 * @typedef {object} Adapter
 * @property {(ctx: Context, item: Item) => Promise<Observed>} inspect
 * @property {(ctx: Context, op: Operation) => Promise<Receipt>} apply
 * @property {(ctx: Context, entry: Entry) => Promise<Finding[]>} verify
 */

export {};
