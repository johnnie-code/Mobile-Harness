#!/usr/bin/env node
/**
 * PocketForge phone worker.
 *
 * Turns any machine that can run Node into a worker for a PocketForge instance: it
 * heartbeats, claims one job at a time, runs it, posts checkpoints while it runs and
 * finishes with a result. Mobile Harness runs the same protocol from its foreground
 * service; this script is the reference implementation and the no-rebuild path (paste
 * it into the Terminal tab, or run it on any Linux box).
 *
 *   POCKETFORGE_URL=https://pocketforge-x51d.onrender.com \
 *   POCKETFORGE_TOKEN=... \
 *   node pocketforge-worker.mjs
 *
 * Optional: POCKETFORGE_WORKER_ID, POCKETFORGE_NAME, POCKETFORGE_CAPS=shell,git,build,
 * POCKETFORGE_CWD, POCKETFORGE_IDLE_MS, POCKETFORGE_ONCE=1 (claim one job then exit).
 */
import { spawn } from 'node:child_process';
import os from 'node:os';
import path from 'node:path';

// Accept the base URL, the MCP door (…/mcp) or the REST root (…/api): this script calls
// /api/workers/* itself.
const BASE = (process.env.POCKETFORGE_URL ?? '')
  .trim()
  .replace(/\/+$/, '')
  .replace(/\/(mcp|api)$/, '')
  .replace(/\/+$/, '');
const TOKEN = process.env.POCKETFORGE_TOKEN ?? '';
const WORKER_ID = process.env.POCKETFORGE_WORKER_ID ?? `worker-${os.hostname()}-${process.pid}`;
const NAME = process.env.POCKETFORGE_NAME ?? `Node worker on ${os.hostname()}`;
const CAPS = (process.env.POCKETFORGE_CAPS ?? 'shell,git,build')
  .split(',')
  .map((value) => value.trim())
  .filter(Boolean);
const CWD = process.env.POCKETFORGE_CWD ?? process.cwd();
const IDLE_MS = Number(process.env.POCKETFORGE_IDLE_MS ?? 3000);
const ONCE = process.env.POCKETFORGE_ONCE === '1';

if (!BASE || !TOKEN) {
  console.error('POCKETFORGE_URL and POCKETFORGE_TOKEN are required');
  process.exit(2);
}

async function call(method, route, body) {
  const response = await fetch(`${BASE}${route}`, {
    method,
    headers: { Authorization: `Bearer ${TOKEN}`, 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await response.text();
  const parsed = text ? JSON.parse(text) : {};
  if (!response.ok) throw new Error(`${method} ${route} -> ${response.status} ${parsed.error ?? text.slice(0, 200)}`);
  return parsed;
}

/** One command, bounded output, killed by its own timeout so a stuck build cannot wedge the worker. */
function runCommand(command, cwd, timeoutMs = 600_000) {
  return new Promise((resolve) => {
    const startedAt = Date.now();
    const child = spawn('/bin/bash', ['-lc', command], { cwd, env: process.env });
    let stdout = '';
    let stderr = '';
    let timedOut = false;
    const cap = (current, chunk) => (current.length > 200_000 ? current : current + chunk.toString());
    const timer = setTimeout(() => {
      timedOut = true;
      child.kill('SIGKILL');
    }, timeoutMs);
    child.stdout.on('data', (chunk) => { stdout = cap(stdout, chunk); });
    child.stderr.on('data', (chunk) => { stderr = cap(stderr, chunk); });
    child.on('error', (error) => {
      clearTimeout(timer);
      resolve({ exitCode: 127, stdout, stderr: `${stderr}${error.message}`, durationMs: Date.now() - startedAt, timedOut });
    });
    child.on('close', (code) => {
      clearTimeout(timer);
      resolve({ exitCode: code ?? 1, stdout, stderr, durationMs: Date.now() - startedAt, timedOut });
    });
  });
}

/** Maps a job to one shell command. Unknown kinds are refused rather than guessed at. */
function plan(job) {
  const payload = job.payload ?? {};
  const cwd = typeof payload.cwd === 'string' && payload.cwd.trim() ? payload.cwd : CWD;
  const timeoutMs = Number(payload.timeoutMs) > 0 ? Number(payload.timeoutMs) : 600_000;
  switch (job.kind) {
    case 'shell':
      return { command: String(payload.command), cwd, timeoutMs };
    case 'git':
      return { command: payload.command ? String(payload.command) : `git ${String(payload.args ?? '')}`, cwd, timeoutMs };
    case 'build':
      return { command: payload.command ? String(payload.command) : `./gradlew ${String(payload.task ?? 'assembleDebug')}`, cwd, timeoutMs };
    case 'session':
      // A session job is a one-shot agent turn. The agent CLI is chosen by name.
      return { command: sessionCommand(payload), cwd, timeoutMs };
    case 'browser':
      throw new Error('this worker has no browser capability');
    default:
      throw new Error(`unsupported job kind '${job.kind}'`);
  }
}

function sessionCommand(payload) {
  const prompt = String(payload.prompt ?? '').trim();
  if (!prompt) throw new Error('a session job needs a prompt');
  const quoted = JSON.stringify(prompt);
  const agent = String(payload.agent ?? 'claude').toLowerCase();
  if (agent === 'claude') return `claude -p ${quoted} --output-format json --max-turns 25`;
  if (agent === 'deepseek') return `dsh -p ${quoted}`;
  if (agent === 'antigravity') return `agy -p ${quoted}`;
  throw new Error(`unknown agent '${agent}'`);
}

async function heartbeat(busy) {
  await call('POST', '/api/workers/heartbeat', {
    id: WORKER_ID,
    name: NAME,
    platform: `${process.platform}-${os.arch()}`,
    capabilities: Object.fromEntries(['shell', 'git', 'build', 'browser'].map((key) => [key, CAPS.includes(key)])),
    busy,
  });
}

async function work(job) {
  const jobId = job.id;
  console.log(`[${jobId}] ${job.kind} claimed`);
  await call('POST', `/api/workers/jobs/${jobId}/checkpoint`, { workerId: WORKER_ID, checkpoint: { phase: 'running', at: new Date().toISOString() } });
  let result;
  let error;
  try {
    const step = plan(job);
    console.log(`[${jobId}] $ ${step.command}`);
    result = await runCommand(step.command, step.cwd, step.timeoutMs);
    if (result.timedOut) error = 'command timed out';
    else if (result.exitCode !== 0) error = `command exited with ${result.exitCode}`;
  } catch (failure) {
    error = failure instanceof Error ? failure.message : String(failure);
    result = { exitCode: 1, stdout: '', stderr: error, durationMs: 0 };
  }
  await call('POST', `/api/workers/jobs/${jobId}/complete`, { workerId: WORKER_ID, result, error });
  console.log(`[${jobId}] ${error ? `failed: ${error}` : 'completed'}`);
}

async function main() {
  console.log(`worker ${WORKER_ID} -> ${BASE} (caps: ${CAPS.join(',') || 'none'})`);
  let stopping = false;
  process.on('SIGINT', () => { stopping = true; console.log('stopping after the current job'); });
  while (!stopping) {
    try {
      await heartbeat(false);
      const claimed = await call('POST', '/api/workers/claim', { workerId: WORKER_ID });
      if (claimed.job) {
        await work(claimed.job);
        if (ONCE) break;
      } else {
        await new Promise((resolve) => setTimeout(resolve, IDLE_MS));
      }
    } catch (failure) {
      console.error(`loop error: ${failure instanceof Error ? failure.message : failure}`);
      await new Promise((resolve) => setTimeout(resolve, 5000));
    }
  }
  console.log('worker stopped');
}

main().catch((failure) => {
  console.error(failure);
  process.exit(1);
});
