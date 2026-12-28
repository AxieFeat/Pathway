"""Verify the exact Pathway close candidate against the historical receipt and fresh Gradle XML."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

BASE = "398324f87c4edcc50e6a23b2e8fffeef8b9790fc"
HEAD = "5b1db300a56a097101f13b2f46f88e7b04af6e1b"
RECEIPT = "cfcd34e21de324f923615b8cf3ba04d3ada6553344603f7b509e821ed0029b29"
SOCKET = ("pathway-websocket-jvm", "test")
ADDED = {
    ("pathway.websocket.CloseAcknowledgementTest", "abnormalCloseReleasesAdmissionEvenWhenAcknowledgementThrows"),
    ("pathway.websocket.DisconnectFailureTest", "reentrantAbortRetainsTheSlotAndFirstOriginUntilDisconnectThrows"),
    ("pathway.websocket.DisconnectFailureTest", "hubCloseContinuesAfterTheFirstDisconnectFails"),
    ("pathway.websocket.DisconnectFailureTest", "lateOpenAfterCancellationDoesNotRetireTheReplacement"),
}


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def historical(receipt):
    data = receipt.read_bytes()
    require(hashlib.sha256(data).hexdigest() == RECEIPT, "wrong historical qualification receipt")
    stock = json.loads(data)["stock"]
    result = {(module, task): set(map(tuple, values["identities"]))
              for module, tasks in stock.items() for task, values in tasks.items()}
    require(len(result) == 6 and sum(map(len, result.values())) == 151 and not result[SOCKET] & ADDED,
            "historical role identities differ")
    return result


def git(root, *args):
    return subprocess.check_output(["git", "-C", str(root), *args])


def source(root, prior):
    require(git(root, "rev-parse", "HEAD").decode().strip() == HEAD, "run against exact candidate checkout")
    require(git(root, "rev-parse", "HEAD~2").decode().strip() == BASE, "wrong grandparent")
    require(not git(root, "status", "--porcelain", "--untracked-files=all"), "candidate must be clean")
    expected = {role: cases.copy() for role, cases in prior.items()}
    expected[SOCKET].update(ADDED)
    for (module, task), cases in expected.items():
        folder = root / module / ("jvmTest" if task == "test" else "commonTest") / "kotlin"
        actual = []
        for path in folder.rglob("*.kt"):
            data = path.read_bytes()
            require(not path.is_symlink() and data == git(root, "show", HEAD + ":" + path.relative_to(root).as_posix()),
                    f"unsealed test input {path.name}")
            text = data.decode("utf-8")
            methods = re.findall(r"(?m)^\s*@Test\s+fun (\w+)\(\)", text)
            if methods:
                package = re.search(r"(?m)^package ([\w.]+)$", text).group(1)
                actual.extend((package + "." + path.stem, method) for method in methods)
        require(Counter(actual) == Counter(cases), f"unexpected source inventory {module}/{task}")
    return expected


def suite(data, task, cls, methods):
    require(b"<!DOCTYPE" not in data and b"<!ENTITY" not in data and b"\x00" not in data, "unexpected XML declaration or encoding")
    root = ET.fromstring(data)
    label = cls.rsplit(".", 1)[-1] + "[jvm]" if task == "jvmTest" else cls
    require(root.tag == "testsuite" and root.get("name") == label, f"wrong suite {label}")
    require(root.get("tests") == str(len(methods)) and all(root.get(k) == "0" for k in ("skipped", "failures", "errors")),
            f"wrong counters {cls}")
    require(len(list(root.iter("testcase"))) == len(methods) and len(list(root.iter("testsuite"))) == 1, f"nested case {cls}")
    require(all(node.tag in {"testsuite", "testcase", "properties", "property", "system-out", "system-err"}
                for node in root.iter()), f"nonpassing or unexpected XML node {cls}")
    suffix = {"test": "", "jvmTest": "[jvm]", "wasmJsNodeTest": "[wasmJs, node]"}[task]
    found = []
    for case in root.findall("testcase"):
        require(not len(case) and case.get("classname") == cls and case.get("status", "passed") == "passed",
                f"invalid case {cls}")
        found.append(case.get("name"))
    require(Counter(found) == Counter(method + suffix for method in methods), f"missing, repeated or extra method {cls}")


def reports(root, expected, after):
    hashes = {}
    for (module, task), cases in expected.items():
        folder = root / module / "build" / "test-results" / task
        prefix = "wasmJsNodeTest." if task == "wasmJsNodeTest" else ""
        classes = {cls for cls, _ in cases}
        files = {"TEST-" + prefix + cls + ".xml": cls for cls in classes}
        require(folder.is_dir() and not folder.is_symlink() and folder.resolve() == folder,
                f"missing or redirected results {folder}")
        require({p.name for p in folder.glob("*.xml")} == set(files), f"wrong report set {module}/{task}")
        for name, cls in sorted(files.items()):
            path = folder / name
            require(path.is_file() and not path.is_symlink() and path.stat().st_mtime_ns > after
                    and path.stat().st_size <= 16 * 1024 * 1024, f"stale or invalid report {path}")
            data = path.read_bytes()
            suite(data, task, prefix + cls, {method for owner, method in cases if owner == cls})
            hashes[path.relative_to(root).as_posix()] = hashlib.sha256(data).hexdigest()
    return hashes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--candidate", required=True, type=Path)
    parser.add_argument("--receipt", required=True, type=Path)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--source-only", action="store_true")
    mode.add_argument("--reports-after", type=Path, help="empty marker created outside the checkout immediately before clean check")
    args = parser.parse_args()
    root = args.candidate.resolve(strict=True)
    expected = source(root, historical(args.receipt))
    result = {"source": HEAD, "baselineReceipt": RECEIPT, "cases": {"/".join(k): sorted(v) for k, v in expected.items()},
              "mode": "source-only"}
    if args.reports_after:
        marker = args.reports_after
        require(marker.is_file() and not marker.is_symlink() and marker.stat().st_size == 0
                and not marker.resolve().is_relative_to(root), "expected external empty run marker")
        result["afterNs"] = marker.stat().st_mtime_ns
        result["xmlSha256"] = reports(root, expected, result["afterNs"])
        result["mode"] = "xml-verified"
    print(json.dumps(result, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
