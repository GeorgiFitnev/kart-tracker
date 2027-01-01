# Assumptions

- Public registration requires a password and always creates a standard user account. Administrator roles are provisioned out-of-band by a trusted operator.
- Manual race setups do not assume KEB championship restrictions. Stints are entered by the user and validation is limited to schedule duration and the selected circuit's minimum pit time.
- Pit-lap fallback heuristics are disabled by default. When enabled, the provider pit rows remain authoritative and the heuristic only applies to sessions/providers that supply no pit data.
- Apex Pits parsing accepts the documented pipe/line-oriented Statistics shape and preserves every parsed column; no live Los Santos capture was available in this workspace, so the test fixture is synthetic and must be replaced with a redacted real response before production tuning.
- Feed connections are grouped by provider plus normalized feed URL. Reconnect and close decisions operate on the connection subscription set; session transponder filtering remains session-local.
- Presence is considered active when an SSE emitter is connected or the session was updated by an API call within the previous five minutes. API activity updates are best-effort and may be throttled by deployment load.
- Billing enforcement is off by default. An account with no entitlement is always allowed until the feature flag is enabled; manual grants reset sessions-used to zero.
- Cleanup assumes a single backend instance and protects active sessions by status plus recent activity. Lane settings and account/billing/auth records are retained.
- Live timing embedding stores the submitted page URL rather than the resolved WebSocket URL. Frame refusal is provider-controlled and the UI does not proxy or scrape timing pages.
- Lane dropdown and queue clipping is addressed with the dashboard flex chain, internal queue scrolling, and the existing mobile tab layout; fixed dropdown portals are left unnecessary because lane assignment controls are inline.
- Lane auto-assignment samples a configured lane and retries only if no available kart exists. Reset is session-scoped and starts from the current lane-name settings; performance history remains archived outside the active queue.
- Strategy plans store no kart pace or kart roster. Saved v1 plans are migrated to v2 by dropping kart fields and preserving only supported stint and setup fields.
- The greedy strategy prioritizes long early stints and leaves any unavoidable short stints at the race end. Closed-pit repairs and infeasible-tail explanations are best-effort and may require manual race-control confirmation.
- Pit-in regeneration is debounced for two seconds and replaces only future manual edits; the previous plan is retained for Undo. An observed pit-out updates the current stint start without regenerating the schedule.
- Lane sharing uses a random bearer link scoped to one active session and grants lane queue/counting only. The owner can revoke or rotate the link; session finish invalidates it. Anyone with the link can manage that session's lane queue, so the link is shared only with trusted team members.
