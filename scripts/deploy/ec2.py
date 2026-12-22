#!/usr/bin/env python3
"""Restricted SSH entry point for the existing Rikkei Jobs EC2 Compose project."""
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


def command(value):
    match = re.fullmatch(r"deploy ([0-9a-f]{40}) ([1-9][0-9]{0,19})", value)
    if not match:
        raise ValueError("Only deploy <commit> <run-id> is allowed")
    return match.groups()


def github(path):
    with urlopen(f"https://api.github.com/repos/{REPO}/{path}", timeout=20) as response:
        return json.load(response)


def authorize(sha, run_id):
    run = github(f"actions/runs/{run_id}")
    if (run["event"] != "push" or run["head_branch"] != "test" or run["head_sha"] != sha
            or run["head_repository"]["full_name"] != REPO or run["path"] != ".github/workflows/ci.yml"
            or run["status"] != "in_progress"):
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


def plan(original, src, sha):
    """Only touch application image lines. Keep credentials, volumes and infrastructure intact."""
    updated = original
    changed = []
    for service in SERVICES:
        pattern = rf"(?m)^( +image: )(rikkei-{service}:[a-zA-Z0-9._-]+)(?= *$)"
        matches = re.findall(pattern, original)
        if len(matches) != 1:
            raise RuntimeError(f"Unexpected image configuration for {service}")
        previous = matches[0][1]
        tag = f"rikkei-{service}:git-{sha}"
        if previous == tag:
            continue
        build(src, service, tag)
        ids = output(*DOCKER, "image", "inspect", "--format", "{{.Id}}", previous, tag).splitlines()
        if len(ids) != 2:
            raise RuntimeError(f"Cannot compare images for {service}")
        if ids[0] != ids[1]:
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


def release(sha, run_id, src):
    original = OVERRIDE.read_text()
    updated, changed = plan(original, src, sha)
    if not changed:
        check_head(sha)
        smoke()
        return
    directory = ROOT / "backups" / f"cd-{run_id}-{time.time_ns()}"
    directory.mkdir(mode=0o700, parents=True)
    backup(directory)
    authorize(sha, run_id)
    check_head(sha)
    if original != OVERRIDE.read_text():
        raise RuntimeError("Runtime configuration changed during build")
    replace_override(updated)
    try:
        rollout(changed)
        smoke()
    except BaseException:
        print("Release failed. Restoring previous images. Database is not overwritten.", file=sys.stderr)
        replace_override(original)
        rollout(changed)
        smoke()
        raise


def main():
    import fcntl

    sha, run_id = command(os.environ.get("SSH_ORIGINAL_COMMAND", ""))
    os.umask(0o077)
    with (ROOT / "deploy.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        authorize(sha, run_id)
        check_head(sha)
        if shutil.disk_usage(ROOT).free < 10 * 1024**3:
            raise RuntimeError("Less than 10 GiB free on EC2")
        run(*COMPOSE, "config", "--quiet")
        with tempfile.TemporaryDirectory(dir=ROOT, prefix="ci-") as folder:
            src = Path(folder)
            run("git", "clone", "--depth=1", "--single-branch", "--branch", "test", ORIGIN, folder, umask=0o022)
            if output("git", "rev-parse", "HEAD", cwd=src) != sha:
                raise RuntimeError("Checkout no longer matches tested commit")
            release(sha, run_id, src)
        print(f"Verified release {sha}", flush=True)


if __name__ == "__main__":
    main()
