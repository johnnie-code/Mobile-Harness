#!/usr/bin/env python3
"""Host-only stream round-trip test. Does not claim Android/run-as/SELinux evidence."""
import sys
sys.dont_write_bytecode = True
import importlib.util
import io
import pathlib
import tarfile
import tempfile

spec = importlib.util.spec_from_file_location("migration", pathlib.Path(__file__).with_name("pocketforge-data-migration.py"))
migration = importlib.util.module_from_spec(spec)
spec.loader.exec_module(migration)
source = io.BytesIO()
with tarfile.open(fileobj=source, mode="w") as archive:
    for name, value in {"./files/runtime/ubuntu/bin/tool": b"runtime-tool" * 1024, "./shared_prefs/settings.xml": b"settings", "./cache/temp": b"skip"}.items():
        entry = tarfile.TarInfo(name)
        entry.size = len(value)
        entry.mode = 0o755
        archive.addfile(entry, io.BytesIO(value))
    entry = tarfile.TarInfo("./files/runtime/ubuntu/bin/sh")
    entry.type = tarfile.SYMTYPE
    entry.linkname = "/bin/bash"
    archive.addfile(entry)
source.seek(0)
destination = io.BytesIO()
migration.filtered_archive(source, destination)
destination.seek(0)
with tarfile.open(fileobj=destination) as archive:
    assert "./cache/temp" not in archive.getnames()
    assert archive.extractfile("./files/runtime/ubuntu/bin/tool").read() == b"runtime-tool" * 1024
    assert archive.getmember("./files/runtime/ubuntu/bin/tool").mode == 0o755
    assert archive.getmember("./files/runtime/ubuntu/bin/sh").issym()
    assert archive.getmember("./files/runtime/ubuntu/bin/sh").linkname == "/bin/bash"
print("PASS: streaming tar preserves contents, modes and runtime symlinks; excludes disposable cache")
