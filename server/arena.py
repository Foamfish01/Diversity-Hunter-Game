"""Opt-in supervisor for Polaris Manhunt dedicated servers (Python 3.12+)."""
from __future__ import annotations

import os
from datetime import datetime, timezone
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
import zipfile

PREFIX = "dhg-arena-"
CURRENT = ".dhg-current"
OWNER = ".dhg-owner"
DONE = ".dhg-complete"


def link(path: Path) -> bool:
    return path.is_symlink() or (hasattr(path, "is_junction") and path.is_junction())


def read_token(path: Path) -> str:
    if link(path) or not path.is_file() or path.stat().st_size > 64:
        raise RuntimeError(f"Invalid arena marker {path}")
    token = path.read_text(encoding="ascii").strip()
    if not re.fullmatch("[0-9a-f]{32}", token):
        raise RuntimeError("Malformed arena token")
    return token


def verify(root: Path, token: str) -> Path:
    if not re.fullmatch("[0-9a-f]{32}", token):
        raise RuntimeError("Invalid arena id")
    world = root / (PREFIX + token)
    if (root == root.parent or root.resolve() != root or link(world) or not world.is_dir()
            or world.resolve() != world or world.parent != root):
        raise RuntimeError("World must be a direct, non-linked arena directory")
    if read_token(root / CURRENT) != token or read_token(world / OWNER) != token:
        raise RuntimeError("Ownership mismatch. Preserving world.")
    return world


def arena(root: Path) -> tuple[Path, str]:
    state = root / CURRENT
    if state.exists() or link(state):
        token = read_token(state)
        world = verify(root, token)
        if (world / DONE).exists() or link(world / DONE):
            raise RuntimeError("Unconfirmed shutdown. Inspect the completed world and archive it manually.")
        return world, token
    token = secrets.token_hex(16)
    world = root / (PREFIX + token)
    world.mkdir(mode=0o700)
    (world / OWNER).write_text(token, encoding="ascii")
    with state.open("x", encoding="ascii") as output:
        output.write(token)
    return verify(root, token), token


def retire(root: Path, token: str, exit_code: int) -> bool:
    world = verify(root, token)
    finish = world / DONE
    if exit_code != 0 or not finish.exists():
        return False
    if read_token(finish) != token or not (world / "level.dat").is_file():
        raise RuntimeError("Unverified world completion. Preserving world.")
    # Reject directory junctions, symlinks and mount points anywhere in the tree.
    def fail(error):
        raise error
    for folder, dirs, files in os.walk(world, topdown=True, onerror=fail, followlinks=False):
        for name in dirs + files:
            item = Path(folder) / name
            if link(item) or item.is_mount():
                raise RuntimeError(f"Refusing linked entry {item}")
    print(f"[Polaris Manhunt] Removing completed arena {world.name}", flush=True)
    shutil.rmtree(verify(root, token))
    (root / CURRENT).unlink()
    return True


def snapshot(world: Path) -> dict[Path, tuple[int, int, int]]:
    """Refuse redirected or special entries. A partial directory walk is never a backup."""
    def fail(error):
        raise error
    entries = {}
    for folder, dirs, files in os.walk(world, onerror=fail, followlinks=False):
        for name in dirs + files:
            item = Path(folder) / name
            if (link(item) or item.is_mount() or not (item.is_file() or item.is_dir())
                    or "\\" in name or ":" in name):
                raise RuntimeError(f"Unsupported world entry {item}")
            info = item.stat()
            entries[item] = (info.st_ino, info.st_size, info.st_mtime_ns)
    if world / "level.dat" not in entries or not (world / "level.dat").is_file():
        raise RuntimeError("Missing level.dat. Keeping the world.")
    return entries


def archive_world(root: Path, world: Path, seed: int) -> Path:
    backups = root / "backups"
    if (root == root.parent or root.resolve() != root or world.parent != root
            or not world.is_dir() or link(world) or world.is_mount() or world.resolve() != world
            or world.name.casefold() == "backups" or link(backups)):
        raise RuntimeError("Invalid world or backup path")
    backups.mkdir(exist_ok=True)
    if backups.resolve() != backups or not backups.is_dir():
        raise RuntimeError("Cannot verify backups directory")
    before = snapshot(world)
    stamp = datetime.now(timezone.utc).strftime("%Y%m%d-%H%M%S")
    archive = backups / f"{world.name}-{stamp}-{secrets.token_hex(6)}.zip"
    with tempfile.NamedTemporaryFile(dir=backups, suffix=".partial", delete=False) as tmp:
        pending = Path(tmp.name)
    try:
        with pending.open("wb") as stream:
            with zipfile.ZipFile(stream, "w", zipfile.ZIP_DEFLATED, compresslevel=3, strict_timestamps=False) as out:
                out.comment = f"Polaris Manhunt | seed={seed}".encode("ascii")
                for entry in before:
                    out.write(entry, entry.relative_to(root).as_posix())
            stream.flush()
            os.fsync(stream.fileno())
        with zipfile.ZipFile(pending) as check:
            expected = {p.relative_to(root).as_posix(): size for p, (_, size, _) in before.items() if p.is_file()}
            actual = {f.filename: f.file_size for f in check.infolist() if not f.is_dir()}
            if actual != expected or check.testzip() is not None or before != snapshot(world):
                raise RuntimeError("Backup verification failed or world changed. Keeping the world.")
        if archive.exists() or link(archive):
            raise FileExistsError(archive)
        pending.rename(archive)
    finally:
        pending.unlink(missing_ok=True)
    print(f"[Polaris Manhunt] Verified backup: {archive}", flush=True)
    return archive


def replace_properties(path: Path, data: bytes) -> None:
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as tmp:
        temp = Path(tmp.name)
        tmp.write(data)
        tmp.flush()
        os.fsync(tmp.fileno())
    try:
        shutil.copymode(path, temp)
        temp.replace(path)
    finally:
        temp.unlink(missing_ok=True)


def reset_world(root: Path, marker: Path, token: str) -> Path:
    """The mod attests the actual world and seed. Only act after its Java process exits."""
    if link(marker) or not marker.is_file() or marker.stat().st_size > 1024:
        raise RuntimeError("Invalid reset request")
    request = marker.read_text(encoding="utf-8").splitlines()
    if len(request) != 3 or request[0] != token or not re.fullmatch(r"-?\d{1,20}", request[1]):
        raise RuntimeError("Unverified reset request")
    seed, name = int(request[1]), request[2]
    if not name or name in (".", "..") or re.search(r"[/\\:\x00-\x1f]", name) or name != name.rstrip(" ."):
        raise RuntimeError("Expected a single world folder in the server directory")
    world = root / name
    props = root / "server.properties"
    if link(props) or not props.is_file():
        raise RuntimeError("Cannot verify server.properties")
    original = props.read_bytes()
    # The dedicated server saves canonical key=value lines on startup. Preserve every other byte.
    configured = re.findall(rb"(?m)^level-name=([^\r\n]*)", original)
    if len(configured) != 1 or re.sub(r"\\u([0-9a-fA-F]{4})", lambda m: chr(int(m[1],16)),
                                      configured[0].decode("utf-8")) != name:
        raise RuntimeError("level-name does not match the active world")
    next_seed = secrets.randbits(63)
    while (next_seed & ((1 << 48) - 1)) == (seed & ((1 << 48) - 1)):
        next_seed = secrets.randbits(63)
    updated, count = re.subn(rb"(?m)^level-seed=[^\r\n]*", f"level-seed={next_seed}".encode("ascii"), original)
    if count != 1:
        raise RuntimeError("Missing or duplicate level-seed in server.properties")
    archive = archive_world(root, world, seed)
    retired = root / (".dhg-retired-" + token)
    if (retired.exists() or link(retired) or props.read_bytes() != original or link(world)
            or world.resolve() != world or not archive.is_file()):
        raise RuntimeError("World or server configuration changed during backup")
    replace_properties(props, updated)
    try:
        world.rename(retired)
    except OSError:
        replace_properties(props, original)
        raise
    marker.unlink()
    # Only the verified, renamed copy is retired. Never remove a new world at the original path.
    if retired.parent != root or link(retired) or retired.resolve() != retired or not archive.is_file():
        raise RuntimeError("Unverified retired directory")
    shutil.rmtree(retired)
    return archive


def reset_world_server(root: Path, command: list[str]) -> int:
    while True:
        token = secrets.token_hex(16)
        marker = root / (".dhg-reset-" + token)
        result = subprocess.run(command, env={**os.environ, "DHG_RESET_WORLD_TOKEN": token})
        if result.returncode != 0 or not marker.exists():
            return result.returncode
        reset_world(root, marker, token)
        print("[Polaris Manhunt] Starting a new world with a different seed.", flush=True)


def keep_world_server(root: Path, command: list[str]) -> int:
    """Relaunch the original command only after a match-requested, clean exit."""
    while True:
        token = secrets.token_hex(16)
        marker = root / (".dhg-restart-" + token)
        result = subprocess.run(command, env={**os.environ, "DHG_KEEP_WORLD_TOKEN": token})
        if result.returncode != 0 or not marker.exists():
            return result.returncode
        if read_token(marker) != token:
            raise RuntimeError("Invalid restart marker. Server stopped.")
        marker.unlink()
        print("[Polaris Manhunt] Restarting with the same world.", flush=True)


def main(command: list[str], *, keep_world: bool = False, reset: bool = False) -> int:
    if sys.version_info < (3, 12):
        raise SystemExit("Python 3.12 or later required")
    if not command or (keep_world and reset) or (not keep_world and any(a.split("=")[0] in {"--world", "--universe", "--gameDir"} for a in command)):
        raise SystemExit("Usage: python arena.py [--reset-world | --keep-world] -- java -Xmx4G -jar server.jar nogui")
    if any(key in os.environ for key in ("DHG_ARENA_TOKEN", "DHG_KEEP_WORLD_TOKEN", "DHG_RESET_WORLD_TOKEN")):
        raise SystemExit("Do not nest Polaris Manhunt supervisors")
    root = Path.cwd().resolve()
    if root == root.parent:
        raise SystemExit("Use a dedicated server directory")
    props = root / "server.properties"
    if not keep_world and not reset and props.exists():
        for line in props.read_text(encoding="latin1").splitlines():
            if re.match(r"^\s*level-seed\b", line) and not re.fullmatch(r"\s*level-seed\s*[:=]\s*", line):
                raise SystemExit("Clear level-seed in server.properties for random seeds")
    lock = root / ".dhg-supervisor.lock"
    with lock.open("x", encoding="ascii") as f:
        f.write(str(os.getpid()))
    try:
        if reset:
            return reset_world_server(root, command)
        if keep_world:
            return keep_world_server(root, command)
        while True:
            world, token = arena(root)
            print(f"[Polaris Manhunt] Starting {world.name}", flush=True)
            result = subprocess.run([*command, "--world", world.name],
                                    env={**os.environ, "DHG_ARENA_TOKEN": token})
            if not retire(root, token, result.returncode):
                print("[Polaris Manhunt] Server stopped. Keeping the arena.", flush=True)
                return result.returncode
    finally:
        lock.unlink(missing_ok=True)


if __name__ == "__main__":
    if sys.argv[1:3] == ["--reset-world", "--"]:
        sys.exit(main(sys.argv[3:], reset=True))
    if sys.argv[1:3] == ["--keep-world", "--"]:
        sys.exit(main(sys.argv[3:], keep_world=True))
    sys.exit(main(sys.argv[2:] if sys.argv[1:2] == ["--"] else []))
