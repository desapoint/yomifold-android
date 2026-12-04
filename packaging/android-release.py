"""Plan reproducible Yomifold Android releases from the main branch."""
import argparse
import datetime
import re
import subprocess
from pathlib import Path

VERSION_FILE = "packaging/android-release-version.txt"
SEMVER = r"(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)"
RELEASE = re.compile(rf"v{SEMVER}(?:-(?:dev|alpha|beta|rc)\.[0-9]+)?")


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def format_release(setting, history, promote):
    if not re.fullmatch(rf"{SEMVER}(?:-beta)?", setting):
        raise ValueError("Use a release base version such as 0.1.0-beta or 0.1.0.")
    commit_time = history[0]
    day = commit_time.date()
    stable = not setting.endswith("-beta") and promote
    base = setting.removesuffix("-beta")
    if stable:
        version = base
    else:
        if setting == base:
            major, minor, patch = map(int, base.split("."))
            base = f"{major}.{minor}.{patch + 1}"
        sequence = sum(item.date() == day for item in history)
        if sequence > 99:
            raise ValueError("The Android beta tag format supports 99 main-branch commits per UTC day.")
        version = f"{base}-beta.{day:%Y%m%d}{sequence:02d}"
    version_code = 3 + len(history) * 2 + int(stable)
    return {
        "version": version,
        "version_code": version_code,
        "tag": f"v{version}",
        "prerelease": str(not stable).lower(),
        "title": f"{commit_time:%Y-%m-%d %H:%M:%S UTC} · Yomifold Android v{version}",
    }


def previous_release(commit, published, stable, tag):
    candidates = {
        match[0] for item in published
        if (match := RELEASE.fullmatch(item.strip())) and match[0] != tag and (not stable or "-" not in match[0])
    }
    by_commit = {}
    for line in git("for-each-ref", "--format=%(objectname) %(*objectname) %(refname:short)", "refs/tags").splitlines():
        sha, target, name = line.split(" ")
        if name in candidates:
            by_commit[target or sha] = name
    return next((by_commit[sha] for sha in git("rev-list", "--first-parent", commit).splitlines() if sha in by_commit), "")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--commit", required=True)
    parser.add_argument("--published", type=Path, required=True)
    parser.add_argument("--stable-tag")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    setting = git("show", f"{args.commit}:{VERSION_FILE}")
    history = [
        datetime.datetime.fromtimestamp(int(value), datetime.timezone.utc)
        for value in git("log", "--first-parent", "--format=%ct", args.commit).splitlines()
    ]
    promote = args.stable_tag is not None or VERSION_FILE in git(
        "diff", "--name-only", f"{args.commit}^1", args.commit, "--", VERSION_FILE,
    ).splitlines()
    result = format_release(setting, history, promote)
    if args.stable_tag is not None and (result["tag"] != args.stable_tag or result["prerelease"] == "true"):
        raise ValueError("The stable tag must match the version selected in android-release-version.txt.")
    result["previous"] = previous_release(args.commit, args.published.read_text().splitlines(),
                                          result["prerelease"] == "false", result["tag"])
    with args.output.open("a", encoding="utf-8") as output:
        for key, value in result.items():
            print(f"{key}={value}", file=output)


if __name__ == "__main__":
    main()
