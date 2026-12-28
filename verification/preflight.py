"""Check reproducible build inputs and a bounded subset of the source policy."""
from pathlib import Path
import hashlib
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
EXCLUDED = {".git", ".gradle", ".kotlin", "build", "node_modules"}
PORTABLE = re.compile(r"^\s*import\s+(?:java\.|javax\.|org\.lwjgl\.|org\.slf4j\.)", re.MULTILINE)


def verify_source(path, data):
    text = data.decode("utf-8")
    lines = text.splitlines()
    problems = []
    if not text.endswith("\n") or "\r" in text or "\t" in text or any(line.rstrip() != line for line in lines):
        problems.append("UTF-8 / LF / whitespace")
    if len(lines) >= 200 or any(len(line) > 150 for line in lines):
        problems.append("line limit")
    if ("commonMain" in path.parts or "commonTest" in path.parts) and PORTABLE.search(text):
        problems.append("platform-specific common import")
    return problems


def main():
    if verify_source(Path("commonMain/kotlin/Bad.kt"), b"import java.nio.ByteBuffer\n") != ["platform-specific common import"]:
        raise RuntimeError("The negative common-import control failed")
    if "line limit" not in verify_source(Path("Long.kt"), b"\n" * 200):
        raise RuntimeError("The 200-line boundary control failed")
    for line in (ROOT / "gradle/conventions.sha256").read_text().splitlines():
        expected, relative = line.split("  ", 1)
        if hashlib.sha256((ROOT / relative).read_bytes()).hexdigest() != expected:
            raise RuntimeError(f"Unreviewed convention change: {relative}")
    subprocess.check_call([sys.executable, str(ROOT / "verification/project-layout/verify_source_layout.py")])
    # Restrict the check to tracked sources; ignored build outputs can contain generated Kotlin.
    paths = subprocess.check_output(["git", "-C", str(ROOT), "ls-files", "-z", "--", "*.kt"]).decode().split("\0")
    scanned = 0
    for name in filter(None, paths):
        path = Path(name)
        if EXCLUDED.intersection(path.parts):
            continue
        errors = verify_source(path, (ROOT / path).read_bytes())
        if errors:
            raise RuntimeError(f"{name}: {', '.join(errors)}")
        scanned += 1
    print(f"Verified convention inputs and two negative controls; tracked Kotlin sources: {scanned}.")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, RuntimeError) as error:
        print(error, file=sys.stderr)
        sys.exit(1)
