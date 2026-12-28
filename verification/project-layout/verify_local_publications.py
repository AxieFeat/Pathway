"""Check actual Maven Local artifact identities, dependency versions and published metadata."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET
import zipfile


GROUP = "pathway.messaging"
DEFAULT_VERSION = "0.1.0-layout-SNAPSHOT"
ARTIFACTS = {
    "pathway-session",
    "pathway-session-jvm",
    "pathway-session-wasm-js",
    "pathway-testkit",
    "pathway-testkit-jvm",
    "pathway-testkit-wasm-js",
    "pathway-websocket-jvm",
}
KMP_ROOTS = {"pathway-session", "pathway-testkit"}
NS = {"m": "http://maven.apache.org/POM/4.0.0"}


def need(condition, message):
    if not condition:
        raise ValueError(message)


def check_coordinate(group, artifact, version, selected):
    if group == GROUP or artifact in ARTIFACTS:
        need(group == GROUP and artifact in ARTIFACTS and version == selected,
             f"Mixed or unexpected Pathway coordinate: {group}:{artifact}:{version}")


def check_pom(path, artifact, version):
    root = ET.parse(path).getroot()
    field = lambda name: root.findtext("m:" + name, namespaces=NS)
    need((field("groupId"), field("artifactId"), field("version")) == (GROUP, artifact, version),
         f"POM identity mismatch: {path.name}")
    for dependency in root.findall(".//m:dependency", NS):
        group = dependency.findtext("m:groupId", namespaces=NS)
        name = dependency.findtext("m:artifactId", namespaces=NS)
        selected = dependency.findtext("m:version", namespaces=NS)
        check_coordinate(group, name, selected, version)


def check_module(path, artifact, version):
    document = json.loads(path.read_text(encoding="utf-8"))
    component = document.get("component", {})
    # Gradle's KMP variant files intentionally point to their root component, unlike their variant-specific POM.
    owner = next((base for base in KMP_ROOTS if artifact in {base + "-jvm", base + "-wasm-js"}), artifact)
    need((component.get("group"), component.get("module"), component.get("version")) == (GROUP, owner, version),
         f"Gradle metadata identity mismatch: {path.name}")
    if owner != artifact:
        target = path.parent.parent.parent / owner / version / f"{owner}-{version}.module"
        need((path.parent / component.get("url", "")).resolve() == target.resolve() and target.is_file(),
             f"Wrong KMP root metadata redirect: {path.name}")
    for variant in document.get("variants", []):
        available = variant.get("available-at")
        if available:
            check_coordinate(available["group"], available["module"], available["version"], version)
            if available["group"] == GROUP:
                destination = path.parent / available["url"]
                target = path.parent.parent.parent / available["module"] / version / f"{available['module']}-{version}.module"
                need(destination.resolve() == target.resolve() and target.is_file(), f"Wrong related Gradle variant: {destination.name}")
        for dependency in variant.get("dependencies", []):
            if dependency.get("group") == GROUP:
                constraint = dependency.get("version", {})
                selected = constraint.get("requires") or constraint.get("strictly")
                check_coordinate(GROUP, dependency.get("module"), selected, version)
        for file in variant.get("files", []):
            name = file.get("url", "")
            need(name and Path(name).name == name, f"Invalid artifact location in {path.name}")
            actual = path.parent / name
            need(actual.is_file(), f"Missing referenced payload: {actual.name}")
            if "size" in file:
                need(actual.stat().st_size == file["size"], f"Wrong payload size: {actual.name}")
            if "sha256" in file:
                need(hashlib.sha256(actual.read_bytes()).hexdigest() == file["sha256"],
                     f"Wrong payload bytes: {actual.name}")


def check_repository(repository, version):
    need(re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,79}", version) is not None, "Invalid selected version")
    group = repository / "pathway" / "messaging"
    found = {p.name for p in group.glob("pathway-*") if (p / version).is_dir()}
    need(found == ARTIFACTS, f"Expected exactly seven Pathway artifacts: {sorted(found)}")
    for artifact in sorted(ARTIFACTS):
        folder = group / artifact / version
        stem = folder / f"{artifact}-{version}"
        paths = {suffix: Path(str(stem) + suffix) for suffix in (
            ".pom", ".module", "-sources.jar", ".klib" if artifact.endswith("-wasm-js") else ".jar")}
        if artifact in KMP_ROOTS:
            paths["-kotlin-tooling-metadata.json"] = Path(str(stem) + "-kotlin-tooling-metadata.json")
        for path in paths.values():
            need(path.is_file() and path.stat().st_size > 0, f"Missing or empty artifact: {path}")
            if path.suffix in {".jar", ".klib"}:
                with zipfile.ZipFile(path) as archive:
                    need(all("su/arial/" not in name for name in archive.namelist()), f"Legacy package path: {path.name}")
        check_pom(paths[".pom"], artifact, version)
        check_module(paths[".module"], artifact, version)
    print(f"Verified seven actual {GROUP}:*:{version} publications, including JVM/Wasm variants and matching project dependencies.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repository", type=Path, default=Path.home() / ".m2" / "repository")
    parser.add_argument("--version", default=DEFAULT_VERSION)
    args = parser.parse_args()
    check_repository(args.repository, args.version)


if __name__ == "__main__":
    main()
