#!/usr/bin/env python3
"""EC2 pull deployment for the protected test branch. No inbound deploy endpoint."""
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from urllib.request import urlopen

ROOT = Path.home() / "rikkei"
RUNTIME = ROOT / "releases/nt08-20261220"
OVERRIDE = RUNTIME / "compose.override.yaml"
REPO = "Rikkei-JOB/Rikkei-Jobs"
ORIGIN = f"https://github.com/{REPO}.git"
SITE = "https://rikkei-jobs.duckdns.org"
DOCKER = ("sudo", "-n", "docker")
COMPOSE = (*DOCKER, "compose")
REQUIRED = {"Build & Test Backend", "Build & Lint Frontend", "Test Shared Mock Contracts", "Test deployment"}
SERVICES = ("mock", "identity-service", "profile-service", "company-service", "recruitment-service",
            "learning-service", "internship-service", "assessment-service", "ai-service", "api-gateway", "web")


STATUS = Path("/var/www/rikkei-acme/releases/current")
STATE = ROOT / "campus" / "enrollments.json"


def github(path):
    with urlopen(f"https://api.github.com/repos/{REPO}/{path}", timeout=20) as response:
        return json.load(response)


def authorize(sha, run_id, attempt):
    run = github(f"actions/runs/{run_id}")
    if (run["event"] != "push" or run["head_branch"] != "test" or run["head_sha"] != sha
            or run["head_repository"]["full_name"] != REPO or run["path"] != ".github/workflows/ci.yml"
            or run["status"] != "in_progress" or run["run_attempt"] != attempt):
        raise PermissionError("This run cannot deploy")
    jobs = github(f"actions/runs/{run_id}/jobs?filter=latest&per_page=100")["jobs"]
    passed = {j["name"] for j in jobs if j["conclusion"] == "success"}
    deploying = any(j["name"] == "Deploy production" and j["status"] == "in_progress" for j in jobs)
    if not REQUIRED.issubset(passed) or not deploying:
        raise PermissionError("Required checks or deployment job missing")


def run(*args, cwd=RUNTIME, **kwargs):
    return subprocess.run(args, cwd=cwd, check=True, **kwargs)


def output(*args, **kwargs):
    return run(*args, stdout=subprocess.PIPE, text=True, **kwargs).stdout.strip()


def check_head(sha):
    if output("git", "ls-remote", "--exit-code", ORIGIN, "refs/heads/test").split()[0] != sha:
        raise RuntimeError("A newer commit is on test. Stopping this release.")


def build(src, service, tag):
    if service == "web":
        args = ["--build-arg", "NEXT_PUBLIC_API_URL=/api/v1", "--build-arg", "NEXT_PUBLIC_LMS_MOCK=portal", "web"]
    elif service == "mock":
        args = ["mock"]
    else:
        module = service if service == "api-gateway" else f"services/{service}"
        args = ["-f", "infra/deploy/Dockerfile.ec2", "--build-arg", f"MODULE={module}", "server"]
    print(f"Building {service}", flush=True)
    run(*DOCKER, "build", "-t", tag, *args, cwd=src)


def tag_for(src, service):
    # An unrelated merge must not restart LMS or invalidate its login sessions.
    paths = ["mock"] if service == "mock" else ["web"] if service == "web" else [
        "server", "infra/deploy/Dockerfile.ec2"]
    tree = output("git", "ls-tree", "HEAD", "--", *paths, cwd=src)
    if len(tree.splitlines()) != len(paths):
        raise RuntimeError("Missing image source")
    digest = hashlib.sha256(tree.encode()).hexdigest()[:32]
    return f"rikkei-{service}:src-{digest}"


def plan(original, src):
    """Only touch application image lines. Keep credentials, volumes and infrastructure intact."""
    updated = original
    changed = []
    for service in SERVICES:
        pattern = rf"(?m)^( +image: )(rikkei-{service}:[a-zA-Z0-9._-]+)(?= *$)"
        matches = re.findall(pattern, original)
        if len(matches) != 1:
            raise RuntimeError(f"Unexpected image configuration for {service}")
        previous = matches[0][1]
        tag = tag_for(src, service)
        if previous == tag:
            continue
        build(src, service, tag)
        updated = re.sub(pattern, lambda m: m[1] + tag, updated)
        changed.append(service)
    return updated, changed


def backup(directory):
    shutil.copy2(OVERRIDE, directory / OVERRIDE.name)
    archive = directory / "before.dump"
    with archive.open("xb") as stream:
        run(*DOCKER, "exec", "rikkei-postgres", "sh", "-c",
            'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc', stdout=stream)
    with archive.open("rb") as stream:
        run(*DOCKER, "exec", "-i", "rikkei-postgres", "pg_restore", "-l",
            stdin=stream, stdout=subprocess.DEVNULL)


def replace_override(content):
    with tempfile.NamedTemporaryFile(mode="w", dir=RUNTIME, delete=False) as tmp:
        tmp.write(content)
    os.replace(tmp.name, OVERRIDE)


def rollout(services):
    run(*COMPOSE, "config", "--quiet")
    for service in services:
        print(f"Starting {service}", flush=True)
        run(*COMPOSE, "up", "-d", "--no-deps", "--no-build", "--wait", "--wait-timeout", "270", service)
    # Reconnect to new service IPs if the gateway image itself was unchanged.
    if "api-gateway" not in services and any(s.endswith("-service") for s in services):
        run(*COMPOSE, "restart", "--no-deps", "api-gateway")
        run(*COMPOSE, "up", "-d", "--no-deps", "--no-build", "--no-recreate",
            "--wait", "--wait-timeout", "180", "api-gateway")


def smoke():
    for path in ("/login?tab=hr", "/api/v1/public/jobs", "/lms-demo/session",
                 "/api/v1/auth/google/config", "/api/v1/auth/hr-requests", "/api/v1/companies/hr-onboarding"):
        protected = path.endswith(("/hr-requests", "/hr-onboarding"))
        for attempt in range(6):
            status = output("curl", "-sS", "--max-time", "15", "-o", "/dev/null", "-w", "%{http_code}", SITE + path)
            if status in (("401", "403") if protected else ("200",)):
                break
            if attempt == 5:
                raise RuntimeError(f"Unexpected HTTP {status} for {path}")
            time.sleep(4)
        print(f"{path}: {status}", flush=True)


def configure_lms(config):
    if "LMS_STATE_FILE:" in config:
        if not STATE.is_file():
            raise RuntimeError("Missing persistent enrollment snapshot")
        return config
    mount = f"    volumes:\n      - {STATE.parent}:/campus\n"
    config, count = re.subn(r"(?m)^(  mock:\n)((?:    build: [^\n]+\n)?    image: [^\n]+\n    environment:\n)",
                            lambda m: m[1] + mount + m[2] + "      LMS_STATE_FILE: /campus/enrollments.json\n", config)
    if count != 1:
        raise RuntimeError("Unexpected mock configuration")
    return config


# Only used to migrate the previous in-memory service. Read the complete records,
# including enrollment timestamps, over loopback. Never log the result or the key.
EXPORT = """
(async () => {
  const headers = { 'X-Service-Key': process.env.SERVICE_KEY };
  async function get(path) {
    const r = await fetch('http://127.0.0.1:9000' + path, { headers });
    if (!r.ok) throw Error('Cannot read enrollments');
    return r.json();
  }
  const list = await get('/lms-demo/grading/' + process.env.LMS_GRADING_KEY + '/enrollments');
  const rows = [];
  for (const id of new Set(list.map(e => e.lmsUserId))) {
    rows.push(...await get('/lms/enrollments/' + encodeURIComponent(id)));
  }
  if (rows.length !== list.length) throw Error('Concurrent registration');
  process.stdout.write(JSON.stringify(rows));
})().catch(() => process.exit(1));
"""


def snapshot(directory, initial):
    STATE.parent.mkdir(mode=0o700, exist_ok=True)
    if initial:
        data = output(*DOCKER, "exec", "rikkei-mock-1", "node", "-e", EXPORT)
        rows = json.loads(data)
        if not isinstance(rows, list) or (STATE.exists() and json.loads(STATE.read_text()) and not rows):
            raise RuntimeError("Unsafe enrollment snapshot")
        tmp = STATE.with_suffix(".new")
        tmp.write_text(data)
        os.replace(tmp, STATE)
    shutil.copy2(STATE, directory / STATE.name)


def restore_legacy():
    # The pre-CD container has no persistent mount. Repopulate it only on
    # rollback of the one-time migration, using its own loopback APIs.
    script = """
    (async () => {
      const post = async (path, method, row) => {
        const r = await fetch('http://127.0.0.1:9000' + path, {
          method, body: JSON.stringify(row),
          headers: { 'Content-Type': 'application/json', 'X-Service-Key': process.env.SERVICE_KEY }
        });
        if (!r.ok && !(method === 'POST' && r.status === 409)) throw Error('Restore failed');
      };
      for (const row of JSON.parse(require('fs').readFileSync(0, 'utf8'))) {
        await post('/lms/enrollments', 'POST', row);
        await post('/mock/enrollments', 'PATCH', row);
      }
    })().catch(() => process.exit(1));
    """
    run(*DOCKER, "exec", "-i", "rikkei-mock-1", "node", "-e", script, input=STATE.read_bytes())


def verify_assets(src):
    for name in ("login", "portal.css", "portal.js"):
        expected = (src / "mock/portal" / ("login.html" if name == "login" else name)).read_bytes()
        actual = run("curl", "-fsS", "--max-time", "15", "--retry", "3", SITE + "/lms-demo/" + name,
                     stdout=subprocess.PIPE).stdout
        if actual != expected:
            raise RuntimeError(f"Campus LMS asset mismatch: {name}")


def release(sha, run_id, attempt, src):
    original = OVERRIDE.read_text()
    updated, changed = plan(original, src)
    initial = "LMS_STATE_FILE:" not in original
    updated = configure_lms(updated)
    if initial and "mock" not in changed:
        changed.append("mock")
    if not changed:
        check_head(sha)
        smoke()
        verify_assets(src)
        return
    directory = ROOT / "backups" / f"cd-{run_id}-{time.time_ns()}"
    directory.mkdir(mode=0o700, parents=True)
    backup(directory)
    authorize(sha, run_id, attempt)
    check_head(sha)
    if original != OVERRIDE.read_text():
        raise RuntimeError("Runtime configuration changed during build")
    if "mock" in changed:
        snapshot(directory, initial)
    replace_override(updated)
    try:
        rollout(changed)
        smoke()
        verify_assets(src)
    except BaseException:
        print("Release failed. Restoring previous images. Database is not overwritten.", file=sys.stderr)
        replace_override(original)
        rollout(changed)
        if initial:
            restore_legacy()
        smoke()
        raise


def publish(state, key):
    stage = STATUS.with_suffix(".new")
    stage.write_text(f"{state} {key}\n")
    stage.chmod(0o644)
    os.replace(stage, STATUS)


def pending():
    runs = github("actions/workflows/ci.yml/runs?branch=test&event=push&status=in_progress&per_page=10")
    for run_info in runs["workflow_runs"]:
        sha = run_info["head_sha"]
        run_id = str(run_info["id"])
        attempt = run_info["run_attempt"]
        if not re.fullmatch("[0-9a-f]{40}", sha) or not run_id.isdigit() or not isinstance(attempt, int):
            continue
        key = f"{sha} {run_id} {attempt}"
        if STATUS.exists() and STATUS.read_text().strip().partition(" ")[2] == key:
            continue
        if output("git", "ls-remote", "--exit-code", ORIGIN, "refs/heads/test").split()[0] != sha:
            continue
        try:
            authorize(sha, run_id, attempt)
        except PermissionError:
            continue  # The CI jobs are still running.
        return sha, run_id, attempt


def main():
    import fcntl

    os.umask(0o077)
    with (ROOT / "deploy.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        candidate = pending()
        if not candidate:
            return
        sha, run_id, attempt = candidate
        key = f"{sha} {run_id} {attempt}"
        print(f"Deploying {key}", flush=True)
        try:
            if shutil.disk_usage(ROOT).free < 10 * 1024**3:
                raise RuntimeError("Less than 10 GiB free on EC2")
            run(*COMPOSE, "config", "--quiet")
            with tempfile.TemporaryDirectory(dir=ROOT, prefix="ci-") as folder:
                src = Path(folder)
                run("git", "clone", "--depth=1", "--single-branch", "--branch", "test", ORIGIN, folder, umask=0o022)
                if output("git", "rev-parse", "HEAD", cwd=src) != sha:
                    raise RuntimeError("Checkout no longer matches tested commit")
                release(sha, run_id, attempt, src)
        except BaseException:
            publish("failed", key)
            raise
        publish("success", key)
        print(f"Verified release {sha}", flush=True)


if __name__ == "__main__":
    main()
