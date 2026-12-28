"""Assert standalone local convention layout and actual source namespace, without building."""
from pathlib import Path
import json
import re
import subprocess


ROOT = Path(__file__).resolve().parents[2]
MODULES = {"pathway-session", "pathway-testkit", "pathway-websocket-jvm", "pathway-websocket-testkit-jvm"}
GROUP = "pathway.messaging"
VERSION = "0.1.0-layout-SNAPSHOT"


def need(condition, message):
    if not condition:
        raise ValueError(message)


def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def main():
    settings = read("settings.gradle.kts")
    need(re.findall(r'includeBuild\("([^"]+)"\)', settings) == ["build-logic"], "Only own convention build may be included")
    need(set(re.findall(r'":(pathway-[a-z-]+)"', settings)) == MODULES, "Unexpected module paths")
    need('rootProject.name = "pathway"' in settings and "mavenLocal" in settings, "Incorrect standalone root or local repository")
    properties = dict(line.split("=", 1) for line in read("gradle.properties").splitlines() if "=" in line and not line.startswith("#"))
    need((properties.get("group"), properties.get("version")) == (GROUP, VERSION), "Wrong canonical coordinates")
    need("description" in properties and "artifactGroup" not in properties and "artifactVersion" not in properties, "Legacy root property")
    need('id("pathway.base")' in read("build.gradle.kts"), "Root has no own conventions")
    for module in MODULES:
        script = read(f"{module}/build.gradle.kts")
        need('id("pathway.' in script and 'id("game.' not in script and "includeBuild" not in script, f"Wrong module conventions: {module}")
        need(('id("pathway.publishing")' in script) == (module != "pathway-websocket-testkit-jvm"), f"Publication boundary: {module}")

    paths = subprocess.check_output(["git", "-C", str(ROOT), "ls-files", "-z", "--", "*.kt", "*.java"]).decode().split("\0")
    count = 0
    for name in filter(None, paths):
        path = Path(name)
        if path.parts[0] not in MODULES:
            continue
        tree = path.parts
        language = "kotlin" if path.suffix == ".kt" else "java"
        expected = ".".join(tree[tree.index(language) + 1:-1])
        source = read(path)
        package = re.search(r"^\s*package\s+([\w.]+)", source, re.MULTILINE)
        need(package is not None and package.group(1) == expected and expected.startswith("pathway."), f"Wrong actual namespace: {path}")
        need("su.arial" not in source, f"Legacy root in source: {path}")
        count += 1

    lock = json.loads(read("kotlin-js-store/wasm/package-lock.json"))
    need(lock["name"] == "pathway" and lock["version"] == VERSION and lock["packages"][""]["version"] == VERSION,
         "Root Wasm package version drift")
    for name, entry in lock["packages"].items():
        if name.startswith("packages/pathway-"):
            need(entry["version"] == VERSION, f"Workspace version drift: {name}")
    workflow = read(".github/workflows/verify.yml")
    publish = read(".github/workflows/publish.yml")
    need("publishToMavenLocal" in workflow and "publishAllPublicationsTo" not in workflow, "Verification must be local-only")
    need("on:\n  workflow_dispatch:" in publish and "\n  push:" not in publish and "\n  pull_request:" not in publish,
         "Remote workflow must be manual")
    print(f"Verified standalone {GROUP}:{VERSION}, four modules, {count} actual source namespaces and local/manual publication gates.")


if __name__ == "__main__":
    main()
