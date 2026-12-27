"""Review the exact package-only adapter migration using an immutable local Git baseline.

This is a historical source/namespace check, not a bytecode ABI verifier or a shallow-CI replacement.
"""
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]
BASE = "267b74498d59fb5df512fa7023f29c49957b7824"
MODULE = ROOT / "pathway-websocket-jvm"
MAIN = MODULE / "jvmMain/kotlin/pathway/websocket"
TEST = MODULE / "jvmTest/kotlin/pathway/websocket"
PREFIX = "pathway.websocket."
COHORT = set("""
BinaryAssembler DialFailureClassifier EngineAction JettyClient JettyConfiguration JettyPeer JettyReadEvents
JettyServer NativeBinaryWriter NativeWriteLedger PeerState PendingUpgrade SocketHub TrackedDelivery
TrackedJettyPeer TrackedPeerState TrackedWrite
""".split())
FACADES = set("""
JvmWebSocketClient JvmWebSocketServer SocketOptions SocketPeer SocketUsage TerminationOrigin TrackedOffer
TrackedSocketPeer TrackedWebSocketClient TrackedWebSocketServer TrackedWriteLimits TrackedWriteState
TrackedWriteTicket TrackedWriterUsage TransportTermination
""".split())
RECONNECT_FACADES = {"JvmReconnectController", "ReconnectException", "ReconnectTicket"}

# Independently reviewed imports from old same-package references and the one explicit nested-type path.
FACADE_IMPORTS = {
    "JettyClient": "SocketOptions SocketPeer SocketUsage TrackedWebSocketClient TrackedWriteLimits TrackedWriterUsage",
    "JettyConfiguration": "SocketOptions",
    "JettyPeer": "SocketPeer TerminationOrigin TrackedOffer TransportTermination",
    "JettyReadEvents": "TerminationOrigin",
    "JettyServer": "JvmWebSocketServer SocketOptions SocketPeer SocketUsage TrackedWebSocketServer TrackedWriteLimits TrackedWriterUsage",
    "NativeWriteLedger": "TrackedWriteLimits TrackedWriterUsage",
    "PeerState": "TerminationOrigin",
    "SocketHub": "SocketOptions SocketPeer SocketUsage TrackedWriteLimits TrackedWriterUsage",
    "TrackedDelivery": "TerminationOrigin jetty.TrackedPeerState.Completion",
    "TrackedJettyPeer": "TrackedOffer TrackedSocketPeer TransportTermination",
    "TrackedPeerState": "TerminationOrigin TrackedOffer TrackedWriteState",
    "TrackedWrite": "TrackedWriteState TrackedWriteTicket",
    "JvmWebSocketClient": "jetty.JettyClient",
    "JvmWebSocketServer": "jetty.JettyServer",
    "ReconnectRun": "jetty.DialFailureClassifier",
    "NativeWriteLedgerTest": "jetty.NativeWriteLedger",
    "TrackedSecureWriterTest": "jetty.JettyClient jetty.NativeBinaryWriter",
}


def git(*args):
    return subprocess.check_output(["git", "-C", str(ROOT), *args]).decode("utf-8")


def relative(path):
    return path.relative_to(ROOT).as_posix()


def baseline_path(path):
    if path.parent == MAIN / "jetty":
        original = MAIN / ("reconnect" if path.stem == "DialFailureClassifier" else "")
        return original / path.name
    return path


def package_of(text):
    match = re.search(r"^package ([\w.]+)$", text, re.MULTILINE)
    assert match, "Missing package."
    return match.group(1)


def imports_of(text):
    entries = re.findall(r"^import (.*)$", text, re.MULTILINE)
    assert len(entries) == len(set(entries)), "Repeated import."
    return set(entries)


def body_of(text, name):
    text = re.sub(r"^(?:package|import) .*\n", "", text, flags=re.MULTILINE).lstrip("\n")
    # These are the only two files with the preceding, separately committed documentation-tag separator correction.
    if name in {"JvmWebSocketClient", "JvmWebSocketServer"}:
        text = re.sub(r"^ +\* *\n", "", text, flags=re.MULTILINE)
    return text


def expected_package(path):
    source = MAIN if path.is_relative_to(MAIN) else TEST
    return ".".join(("pathway", "websocket", *path.parent.relative_to(source).parts))


def verify_file(path, old, new):
    assert package_of(new) == expected_package(path), path
    assert body_of(old, path.stem) == body_of(new, path.stem), f"Changed declaration/body: {path.name}"
    expected = imports_of(old) | {PREFIX + name for name in FACADE_IMPORTS.get(path.stem, "").split()}
    if path.stem == "TrackedDelivery":
        expected.remove(PREFIX + "TrackedPeerState.Completion")
    assert imports_of(new) == expected, f"Unexpected import difference: {path.name}"
    if path.is_relative_to(MAIN) and path.parent.name != "jetty":
        assert not any(name.startswith("org.eclipse.jetty.") for name in imports_of(new)), path
    for name in COHORT:
        assert PREFIX + name not in imports_of(new), (path, name)


def check_inventory(paths, originals):
    assert {relative(baseline_path(path)) for path in paths} == originals
    assert {path.stem for path in paths if path.parent == MAIN} == FACADES
    assert {path.stem for path in paths if path.parent == MAIN / "jetty"} == COHORT
    assert RECONNECT_FACADES.issubset({path.stem for path in paths if path.parent == MAIN / "reconnect"})
    assert len(paths) == len(originals)


def must_reject(action, name):
    try:
        action()
    except AssertionError:
        return
    raise AssertionError(f"Undetected source mutation: {name}")


def main():
    if not __debug__:
        raise SystemExit("Run without -O: assertions enforce the source comparison.")
    originals = set(git("ls-tree", "-r", "--name-only", BASE, relative(MODULE)).splitlines())
    originals = {name for name in originals if name.endswith(".kt")}
    paths = sorted([*MAIN.rglob("*.kt"), *TEST.rglob("*.kt")])
    check_inventory(paths, originals)
    for path in paths:
        old = git("show", f"{BASE}:{relative(baseline_path(path))}")
        verify_file(path, old, path.read_text("utf-8"))

    client = MAIN / "JvmWebSocketClient.kt"
    old = git("show", f"{BASE}:{relative(client)}")
    new = client.read_text("utf-8")
    must_reject(lambda: verify_file(client, old, new.replace("import pathway.websocket.jetty.JettyClient", "")), "missing adapter import")
    must_reject(lambda: verify_file(client, old, new.replace("package pathway.websocket", "package pathway.websocket.jetty")), "moved facade")
    must_reject(lambda: verify_file(client, old, new.replace("return JettyClient.open", "return error")), "body modification")
    must_reject(lambda: verify_file(client, old, new.replace("import java.net.URI", "import org.eclipse.jetty.websocket.api.Session")), "engine leak")
    must_reject(lambda: check_inventory([path for path in paths if path != client], originals), "missing facade")

    assert git("diff", BASE, "--", "pathway-websocket-jvm/build.gradle.kts", "gradle", "build-logic") == ""
    print(f"Compared {len(paths)} exact Kotlin declarations/bodies and reviewed imports against the pinned source.")
    print(f"{len(FACADES)} facade and {len(RECONNECT_FACADES)} reconnect contract paths unchanged; {len(COHORT)} internal types moved.")
    print("Five source mutation controls passed. Build inputs unchanged. JVM/KMP binary compatibility not tested.")


if __name__ == "__main__":
    main()
