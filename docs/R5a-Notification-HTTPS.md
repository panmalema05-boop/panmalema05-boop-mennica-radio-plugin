# R5a — adaptive notification feeds, compatible with deployed A11

Base R4 296efafbad4029e6b6d4aaf59a6746ab3315167b. A11 production deploy commit 361a99d0aa8ab4c8a28272a12a45f5dc8f03bc59. The three existing anonymous GET endpoints have separate ID cursors and pages of up to 50. There is no combined plugin feed in deployed source. This step reduces actual HTTPS immediately without a new Worker deployment or a change to the API. A future combined native-client feed or realtime transport requires a separate compatible backend stage; do not spoof browser Origin or send private credentials to public realtime.

| Feed | R4 steady HTTPS/min | R5a idle | R5a active | SQL statements/request on A11 |
|---|---:|---:|---:|---:|
| radio/plugin/events | 4 | 2 | 4 | 2 (CREATE IF NOT EXISTS + SELECT) |
| radio/plugin/listener-events | 4 | 2 | 4 | 1 (heartbeat schema flag true) |
| radio/plugin/discord-events | 4 | 1 | 1 | 2 (CREATE IF NOT EXISTS + SELECT) |
| Total | 12 | 5 | 9 | 20/min R4, 8/min idle R5a, 14/min active R5a |

Radio and listener feed cadence is 15s when a track or active paired browser is known, or for 60s following a nonempty response that advances the cursor, otherwise 30s. Discord 60s. A page of 50 with cursor progress is drained with a 5s cadence; failure returns to normal polling. No cursor resets except existing feature-off bootstrap; disabled streams make no requests. The scheduler checks locally once per second; actual request attempts use monotonic clocks, and existing in-flight guards are retained. The interval is based on attempted requests, not success. No changes to event content or chat routing. With no track state available, background radio/listener announcements may take up to ~30s plus network/scheduling delay, Discord ~60s, including when other global activity has not yet been detected. Announcements are delayed, not discarded; full pages catch up provided the backend retains the events.

Model assumes steady successful reads, all three feeds enabled, no backlog. SQL statements != rows read/written or billed operations. Verify Worker endpoints individually if possible: one plugin, no website; then plugin + active radio. Allow at least 5 minutes after transition for measurement. Test radio start/end, listener count changes, Discord announcements, disabling/re-enabling each feed, reconnecting after failure, active/idle transitions. CI cadence and regression tests; no production probes or synthetic events. Rollback: R4 artifact run 50869425265.
