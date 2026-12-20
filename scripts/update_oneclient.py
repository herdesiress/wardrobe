import hashlib
import json
import os
import pathlib
import re
import shutil
import socket
import sqlite3
import subprocess
import sys
import tempfile
import time
import zipfile

PROFILE = ("1.21.11 Fabric", "1.21.11")
JAR_NAME = re.compile(r"island-wardrobe-tools-(\d+\.\d+\.\d+)\+1\.21\.11\.jar")


def digest(path, algorithm):
    with path.open("rb") as stream:
        result = hashlib.new(algorithm)
        for block in iter(lambda: stream.read(128 * 1024), b""):
            result.update(block)
    return result.hexdigest()


def atomic_write(destination, data):
    with tempfile.NamedTemporaryFile(dir=destination.parent, delete=False) as stream:
        pending = pathlib.Path(stream.name)
        stream.write(data)
    try:
        pending.replace(destination)
    finally:
        pending.unlink(missing_ok=True)


def install(root, source, checksum):
    match = JAR_NAME.fullmatch(source.name)
    if not match or digest(source, "sha256") != checksum:
        raise ValueError("The release checksum did not match")
    with zipfile.ZipFile(source) as archive:
        manifest = json.loads(archive.read("fabric.mod.json"))
        if archive.testzip() or (manifest.get("id"), manifest.get("version")) != ("island_wardrobe", match[1]):
            raise ValueError("The downloaded jar is not the requested Wardrobe build")
        if manifest["depends"]["minecraft"] != PROFILE[1]:
            raise ValueError("The release targets a different Minecraft version")

    profile = root / "clusters" / PROFILE[0]
    registry = profile / ".oneclient-mods.json"
    imports = root / "metadata/packages/mods/local/imported"
    sha = digest(source, "sha1")
    stored = imports / sha[:16] / source.name
    stored.parent.mkdir(parents=True, exist_ok=True)
    if not stored.exists():
        with tempfile.NamedTemporaryFile(dir=stored.parent, delete=False) as stream:
            pending = pathlib.Path(stream.name)
            with source.open("rb") as contents:
                shutil.copyfileobj(contents, stream)
        try:
            pending.replace(stored)
        finally:
            pending.unlink(missing_ok=True)
    if digest(stored, "sha256") != checksum:
        raise ValueError("OneClient already has a mismatching imported jar")

    with sqlite3.connect(root / "user_data.db", timeout=5) as db:
        db.execute("PRAGMA foreign_keys=ON")
        db.execute("BEGIN IMMEDIATE")
        cluster, = db.execute("SELECT id FROM clusters WHERE folder_name=? AND mc_version=?", PROFILE).fetchall()
        record, = db.execute(
            "SELECT hash,cluster_file_name FROM cluster_artifacts WHERE cluster_id=? AND enabled=1 "
            "AND cluster_file_name LIKE 'island-wardrobe-tools-%'", cluster).fetchall()
        old_sha, old_name = record
        if not JAR_NAME.fullmatch(old_name):
            raise ValueError("The OneClient profile does not have a managed Wardrobe build")
        if old_sha == sha:
            return
        if tuple(map(int, match[1].split("."))) <= tuple(map(int, JAR_NAME.fullmatch(old_name)[1].split("."))):
            raise ValueError("OneClient already has this version or a newer build")
        old = profile / "mods" / old_name
        new = profile / "mods" / source.name
        original = registry.read_bytes()
        inventory = json.loads(original)
        entry, = [item for item in inventory["entries"] if item["path"] == f"mods/{old_name}"]
        if (entry["hash"] != old_sha or not old.is_symlink() or not old.is_file()
                or digest(old, "sha1") != old_sha or os.path.lexists(new)):
            raise ValueError("The OneClient profile changed during the update")
        old_target = old.readlink()
        path = str(stored.relative_to(root))
        db.execute("INSERT OR IGNORE INTO artifacts(hash,content_type,path,file_name,size_bytes) VALUES (?,0,?,?,?)",
                   (sha, path, source.name, stored.stat().st_size))
        if db.execute("SELECT path,file_name FROM artifacts WHERE hash=?", (sha,)).fetchone() != (path, source.name):
            raise ValueError("OneClient has a conflicting registration for this jar")
        db.execute("UPDATE cluster_artifacts SET hash=?,cluster_file_name=? WHERE cluster_id=? AND hash=?",
                   (sha, source.name, cluster[0], old_sha))
        new.symlink_to(stored)
        try:
            entry.update(path=f"mods/{source.name}", hash=sha)
            atomic_write(registry, (json.dumps(inventory, indent=2) + "\n").encode())
            old.unlink()
            db.commit()
        except BaseException:
            if not old.is_symlink():
                old.symlink_to(old_target)
            new.unlink(missing_ok=True)
            atomic_write(registry, original)
            raise


def verify(root, jar_name, checksum):
    profile = root / "clusters" / PROFILE[0]
    registry = json.loads((profile / ".oneclient-mods.json").read_bytes())
    path = profile / "mods" / jar_name
    with sqlite3.connect(root / "user_data.db", timeout=5) as db:
        (sha, name, imported), = db.execute(
            "SELECT ca.hash, ca.cluster_file_name, a.path FROM cluster_artifacts ca "
            "JOIN clusters c ON c.id=ca.cluster_id JOIN artifacts a ON a.hash=ca.hash "
            "WHERE c.folder_name=? AND c.mc_version=? AND ca.enabled=1 "
            "AND ca.cluster_file_name LIKE 'island-wardrobe-tools-%'", PROFILE).fetchall()
    mapped, = [entry["hash"] for entry in registry["entries"] if entry["path"] == f"mods/{jar_name}"]
    if (name != jar_name or mapped != sha or not path.is_symlink()
            or path.resolve(strict=True) != (root / imported).resolve(strict=True)
            or digest(path, "sha256") != checksum):
        raise ValueError("OneClient did not register the verified update")


def relaunch(root, parent, jar_name, checksum):
    try:
        for _ in range(180):
            try:
                os.kill(parent, 0)
            except ProcessLookupError:
                break
            time.sleep(0.5)
        else:
            return
        time.sleep(2)
        verify(root, jar_name, checksum)
        with socket.socket(socket.AF_UNIX) as connection:
            connection.settimeout(8)
            connection.connect(str(root / "ipc.sock"))
            message = json.dumps({"Window": {"Launch": PROFILE[0]}}) + "\n"
            connection.sendall(message.encode())
            with connection.makefile("rb") as reply:
                for _ in range(8):
                    line = reply.readline(4096)
                    if not line or "Exit" in json.loads(line):
                        break
    finally:
        directory = pathlib.Path(__file__).resolve().parent
        if directory.name.startswith("island-wardrobe-update"):
            shutil.rmtree(directory, ignore_errors=True)


def main():
    root = pathlib.Path.home() / "Library/Application Support/Polyfrost/OneClient"
    if len(sys.argv) == 5 and sys.argv[1] == "--relaunch":
        relaunch(root, int(sys.argv[2]), sys.argv[3], sys.argv[4])
        return 0
    jar, checksum, *restart = sys.argv[1:]
    try:
        source = pathlib.Path(jar)
        install(root, source, checksum)
        verify(root, source.name, checksum)
        if restart and (root / "ipc.sock").is_socket():
            subprocess.Popen(
                [sys.executable, __file__, "--relaunch", restart[0], source.name, checksum],
                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                start_new_session=True,
            )
            print("relaunch-queued")
    except (OSError, ValueError, TypeError, KeyError, sqlite3.Error, zipfile.BadZipFile) as error:
        print(error, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
