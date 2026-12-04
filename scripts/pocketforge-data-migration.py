#!/usr/bin/env python3
"""Offline full-private-data archive and guarded restore for a debuggable Mobile Harness.

No install/uninstall is performed. Prefer building with the original pf5 signing key.
Archive contains secrets: protect it as carefully as the phone itself.
"""
import argparse
import pathlib
import subprocess
import sys
import tarfile

PACKAGE = "com.jarves.mh"
SKIP = {"lib", "cache", "code_cache"}  # installation-specific link and disposable caches


def filtered_archive(source, destination):
    """Stream without loading a multi-GB PRoot filesystem into RAM; retain symlinks/modes."""
    with tarfile.open(fileobj=source, mode="r|*") as incoming, tarfile.open(fileobj=destination, mode="w|") as outgoing:
        for member in incoming:
            name = pathlib.PurePosixPath(member.name)
            if name.is_absolute() or ".." in name.parts:
                raise ValueError(f"Unsafe archive member: {member.name}")
            parts = [part for part in name.parts if part != "."]
            if parts and parts[0] in SKIP:
                continue
            # Preserve runtime absolute/relative symlinks as symlinks; never dereference them.
            outgoing.addfile(member, incoming.extractfile(member) if member.isfile() else None)


def adb(*args, **kwargs):
    return subprocess.run(["adb", *args], check=True, **kwargs)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=["backup", "restore"])
    parser.add_argument("archive", type=pathlib.Path)
    parser.add_argument("--confirm-new-install", action="store_true", help="Confirm destination is a fresh debug install and credential recovery is arranged")
    args = parser.parse_args()
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "run-as", PACKAGE, "pwd")
    if args.operation == "backup":
        with args.archive.open("xb") as output:
            adb("exec-out", "run-as", PACKAGE, "tar", "-cf", "-", ".", stdout=output)
        with tarfile.open(args.archive) as archive:
            count = 0
            total = 0
            for member in archive:
                count += 1
                total += member.size
        print(f"Verified archive structure: {count} entries, {total} file bytes, {args.archive.stat().st_size} archive bytes")
        print("Keep this archive off the phone before uninstalling. Export the app's password-protected backup too: Android Keystore keys do not survive uninstall.")
    else:
        if not args.confirm_new_install:
            parser.error("Restore requires --confirm-new-install. It overwrites fresh-install private files; no uninstall is automated.")
        # -T avoids a PTY, preserving tar's binary bytes. run-as creates files with the NEW app UID.
        process = subprocess.Popen(["adb", "shell", "-T", "run-as", PACKAGE, "tar", "-xf", "-"], stdin=subprocess.PIPE)
        try:
            with args.archive.open("rb") as source:
                filtered_archive(source, process.stdin)
            process.stdin.close()
            if process.wait() != 0:
                raise RuntimeError("Device restore failed; retain the original archive")
        except BaseException:
            process.kill()
            process.wait()
            raise
        adb("shell", "am", "force-stop", PACKAGE)
        print("Private files restored. Reopen the app and import encrypted credentials/re-authenticate. Device validation is still required.")


if __name__ == "__main__":
    main()
