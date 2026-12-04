#!/usr/bin/env python3
"""Replay the v1.0.25 credential/startup defects against the production shared helpers.
Run after Gradle resolves Kotlin dependencies. No Android device or model account is used.
The legacy fixture restores the old shared write and propagation of startup exceptions;
it is a behavior replay, not a claim to execute the old APK.
"""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
cache = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / "caches/modules-2/files-2.1"
artifacts = [
    ("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.2.21"),
    ("org.jetbrains.kotlin", "kotlin-stdlib", "2.2.21"),
    ("org.jetbrains.kotlin", "kotlin-script-runtime", "2.2.21"),
    ("org.jetbrains.kotlin", "kotlin-reflect", "2.0.21"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.9.0"),
    ("org.jetbrains", "annotations", "23.0.0"),
]
jars = [next((cache / group / artifact / version).glob("*/*.jar")) for group, artifact, version in artifacts]
cp = os.pathsep.join(map(str, jars))
source = (root / "app/src/main/java/com/jarves/mh/runtime/AgentSessionLaunch.kt").read_text()
legacy = source.replace('write(slot,secret.trim())', 'write(slot,secret.trim())\n    write("ANTHROPIC",secret.trim())').replace('catch(e: Exception) { failed(e) }', 'catch(e: Exception) { throw e }')
harness = '''package com.jarves.mh.runtime
import kotlinx.coroutines.runBlocking
fun main(args: Array<String>) = runBlocking {
    when(args.single()) {
        "credential" -> {
            val slots=mutableMapOf("ANTHROPIC" to "provider-original","phone-agent:mimo" to "mimo-original")
            savePhoneAgentCredential("pi","new-pi-key",{k,v->slots[k]=v},{slots[it]})
            check(slots["ANTHROPIC"]=="provider-original") {"Saving Pi overwrote the Anthropic provider credential"}
            check(slots["phone-agent:mimo"]=="mimo-original")
        }
        "startup" -> {
            var running=true
            launchAgentSession({throw IllegalStateException("Injected bridge startup failure")},{running=false})
            check(!running) {"Startup exception left the turn running"}
        }
        "preparation" -> {
            var running=true
            prepareAgentSession({throw IllegalStateException("Injected instruction read failure")},{running=false})
            check(!running) {"Preparation exception left the turn running"}
        }
    }
}
'''
with tempfile.TemporaryDirectory(prefix="mh-agent-regression-") as tmp:
    tmp = Path(tmp)
    (tmp / "Harness.kt").write_text(harness)
    for label, text in (("v1.0.25-behavior", legacy), ("fixed", source)):
        src = tmp / f"{label}.kt"
        src.write_text(text)
        out = tmp / label
        subprocess.run(["java", "-Xmx384m", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-classpath", cp, "-d", str(out), str(src), str(tmp / "Harness.kt")], check=True, capture_output=True)
        for mode in ("credential", "startup", "preparation"):
            result = subprocess.run(["java", "-cp", str(out) + os.pathsep + cp, "com.jarves.mh.runtime.HarnessKt", mode], capture_output=True, text=True)
            passed = result.returncode == 0
            print(f"{label}: {mode}: {'PASS' if passed else 'FAIL (expected)' if label != 'fixed' else 'FAIL'}", flush=True)
            if passed != (label == "fixed"):
                raise SystemExit(result.stderr or "Unexpected legacy pass")
