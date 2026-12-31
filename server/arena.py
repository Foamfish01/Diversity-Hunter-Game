"""Opt-in process supervisor for disposable Polaris Manhunt worlds (Python 3.12+)."""
from __future__ import annotations

import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import sys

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


def main(command: list[str]) -> int:
    if sys.version_info < (3, 12):
        raise SystemExit("Python 3.12 or later required")
    if not command or any(a.split("=")[0] in {"--world", "--universe", "--gameDir"} for a in command):
        raise SystemExit("Usage: python arena.py -- java -Xmx4G -jar server.jar nogui")
    root = Path.cwd().resolve()
    if root == root.parent:
        raise SystemExit("Use a dedicated server directory")
    props = root / "server.properties"
    if props.exists():
        for line in props.read_text(encoding="latin1").splitlines():
            if re.match(r"^\s*level-seed\b", line) and not re.fullmatch(r"\s*level-seed\s*[:=]\s*", line):
                raise SystemExit("Clear level-seed in server.properties for random seeds")
    lock = root / ".dhg-supervisor.lock"
    with lock.open("x", encoding="ascii") as f:
        f.write(str(os.getpid()))
    try:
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
    sys.exit(main(sys.argv[2:] if sys.argv[1:2] == ["--"] else []))
