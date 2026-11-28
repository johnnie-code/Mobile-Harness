# PocketForge worker

Mobile Harness can be the machine that does the work. Point it at a PocketForge
instance and the phone becomes a worker that an AI connected over MCP can dispatch
shell, git, build and agent jobs to.

The phone polls outward, so there is no inbound port, no tunnel and no ADB. PocketForge
keeps a ledger of jobs; the device claims one at a time, runs it inside the same PRoot
Ubuntu runtime the coding agents use, and posts the result back.

## Turn it on

1. Open **Settings → PocketForge**.
2. Paste the service URL (for example `https://pocketforge-x51d.onrender.com`) and the
   forge token for that instance.
3. Switch **Worker on**. The app posts a low-priority notification and stays available
   until you switch it off or stop it from the notification.

The token is stored in the app's Keystore vault beside the provider keys, not in plain
preferences. The worker refuses to start until the Linux runtime is installed, because
every job runs inside it.

## What the other side can ask for

| kind | payload | what runs |
| --- | --- | --- |
| `shell` | `command` | `/bin/bash -lc <command>` in `/workspace/<projectSlug>` |
| `git` | `args` or `command` | `git <args>` |
| `build` | `task` or `command` | `./gradlew <task>`, `assembleDebug` by default |
| `session` | `prompt`, optional `agent` | one agent turn: `claude`, `deepseek` or `antigravity` |
| `browser` | `url` | refused: this device does not advertise the capability |

`projectSlug` picks the workspace. It defaults to `pocketforge`, which maps to
`files/workspaces/pocketforge` on the device and `/workspace/pocketforge` in the guest,
so a job can create files and a later job sees them.

Timeouts are per job (`timeoutMs`, default ten minutes, capped at one hour). Output is
capped at 200k characters. A command that exits non-zero finishes the job with its
output attached and the error set, so the agent reads the failure instead of guessing.

## The protocol, if you are writing another worker

```
POST /api/workers/heartbeat          {id, name, platform, capabilities, busy}
POST /api/workers/claim              {workerId} -> {job|null}
POST /api/workers/jobs/:id/checkpoint {workerId, checkpoint}
POST /api/workers/jobs/:id/complete   {workerId, result, error?}
```

A lease lasts 60 seconds and is renewed by every checkpoint. A worker that dies mid-job
loses the lease and the job returns to the queue, so a crashed phone does not swallow
work.

`scripts/pocketforge-worker.mjs` is the same loop in Node, for a Linux box or for the
Terminal tab:

```bash
POCKETFORGE_URL=https://your-instance.onrender.com \
POCKETFORGE_TOKEN=... \
node scripts/pocketforge-worker.mjs
```

## What this does not do

- No inbound HTTP: PocketForge cannot push to the phone, it can only hand out work the
  phone asks for.
- No unattended start: the worker runs only after the owner switches it on, and the
  notification is the visible reminder that the device is accepting work.
- Session jobs are one-shot turns. Interactive approvals stay in the app's own chat.
