#!/usr/bin/env python3
"""Runs a repository's offline checks with one command: regenerates every generated file and compares it with the one in
the repository, then runs every test suite, a few at a time.

    python3 tools/check.py                         this repository
    python3 tools/check.py ../Patchbay-devices     another one that has a checks.json
    python3 tools/check.py [repo] limiter gate     only the checks whose name holds one of these words
    python3 tools/check.py --list                  what there is
    python3 tools/check.py -j 3                    at most 3 at a time (default: a third of the cores)

Ends with CHECKS_OK, or CHECKS_FAILED and the names; a failed check's whole output is in the folder it prints. It works on
a temporary copy of the files git knows or could add, so the repository isn't touched. Checks marked "in_place" need build
output that git ignores: they run in the repository itself, and are skipped (and say so) until that output is there.

checks.json: "generate" lists commands that write files; "test" lists suites. Each has a "name" (or "for", one check per
folder, {} being its name), a "dir", a "run" command, "with" for Python packages (uv fetches them), and for a suite "ok",
the text that must be in its output. An exit code other than 0 always fails.
"""
import json, os, shlex, shutil, subprocess, sys, tempfile, time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path


def expand(entries):
    for e in entries:
        for item in e.get("for", [""]):
            yield {k: v.replace("{}", item) if isinstance(v, str) else v for k, v in e.items() if k != "for"}


def command(check):
    words = shlex.split(check["run"])
    if words[0] == "python":
        words = ["uv", "run", "-q", "--no-project", *(w for p in check.get("with", []) for w in ("--with", p)), *words]
    return words


def main():
    args, jobs, listing = sys.argv[1:], max(2, (os.cpu_count() or 4) // 3), False
    if "--list" in args:
        listing = True; args.remove("--list")
    if "-j" in args:
        i = args.index("-j"); jobs = int(args[i + 1]); del args[i:i + 2]
    repo = Path(__file__).resolve().parents[1]
    if args and (Path(args[0]) / "checks.json").is_file():
        repo = Path(args.pop(0)).resolve()
    spec = json.loads((repo / "checks.json").read_text())
    chosen = lambda c: not args or any(a.lower() in c["name"].lower() for a in args)
    generate, tests = ([c for c in expand(spec.get(k, [])) if chosen(c)] for k in ("generate", "test"))
    if listing:
        for kind, checks in (("generate", generate), ("test", tests)):
            for c in checks: print(f"{kind:9s} {c['name']}")
        return 0
    if not generate and not tests:
        print("CHECKS_FAILED: no check has that name (see --list)"); return 1

    root = Path(tempfile.mkdtemp(prefix="checks-")); copy, logs = root / repo.name, root / "logs"; logs.mkdir()
    files = subprocess.run(["git", "ls-files", "-co", "--exclude-standard", "-z"], cwd=repo, capture_output=True, check=True).stdout
    names = [n for n in files.decode().split("\0") if n and "/releases/" not in f"/{n}" and (repo / n).is_file()]
    for n in names:
        (copy / n).parent.mkdir(parents=True, exist_ok=True); shutil.copy2(repo / n, copy / n)
    git = subprocess.run(["git", "rev-parse", "--absolute-git-dir"], cwd=repo, capture_output=True, text=True, check=True).stdout.strip()
    env = os.environ | {"PYTHONDONTWRITEBYTECODE": "1", "OMP_NUM_THREADS": "1", "VECLIB_MAXIMUM_THREADS": "1", "OPENBLAS_NUM_THREADS": "1"}
    in_copy = env | {"GIT_DIR": git, "GIT_WORK_TREE": str(copy), "GIT_OPTIONAL_LOCKS": "0"}
    failed, skipped = [], []

    def run(check):
        here = check.get("in_place"); start = time.time(); name = check["name"]
        if here and not (repo / here).exists():
            skipped.append(name); print(f"skipped {name}: no {here} (build it first)", flush=True); return
        log = logs / (name.replace(" ", "-").replace("/", "-") + ".txt")
        try:
            with open(log, "w") as out:
                code = subprocess.run(command(check), cwd=(repo if here else copy) / check["dir"], env=env if here else in_copy,
                                      stdout=out, stderr=subprocess.STDOUT, timeout=check.get("minutes", 15) * 60).returncode
        except subprocess.TimeoutExpired:
            code = "timeout"
        except OSError as e:
            code = e; log.write_text(str(e))
        text = log.read_text(errors="replace")
        good = code == 0 and check.get("ok", "") in text
        print(f"{'ok     ' if good else 'FAILED '} {name} ({time.time() - start:.0f} s)", flush=True)
        if not good:
            failed.append(name); print("    " + "\n    ".join(text.strip().splitlines()[-12:]) + f"\n    exit {code}, all of it: {log}", flush=True)

    # Generators first, one by one where their order in the list matters (a later one may read what an earlier one wrote).
    before = {n: (copy / n).read_bytes() for n in names}
    for c in generate: run(c)
    stale = [n for n in names if (copy / n).read_bytes() != before[n]]
    for n in stale: print(f"FAILED  {n} isn't what its generator writes: run the generator, or put a hand edit in it")
    if stale: failed.append("generated files")
    with ThreadPoolExecutor(jobs) as pool:
        list(pool.map(run, tests))
    if skipped: print(f"not run: {', '.join(skipped)}")
    if failed:
        print(f"CHECKS_FAILED: {', '.join(failed)}"); return 1
    shutil.rmtree(root, ignore_errors=True)
    print(f"CHECKS_OK {len(generate)} generators, {len(tests) - len(skipped)} suites"); return 0


if __name__ == "__main__":
    sys.exit(main())
