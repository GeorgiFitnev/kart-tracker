# Assumptions

- Passwordless login is temporary and enabled by default. An account typed with the configured admin email is assigned administrator privileges.
- Pit-lap fallback heuristics are disabled by default. When enabled, the provider pit rows remain authoritative and the heuristic only applies to sessions/providers that supply no pit data.
- Apex Pits parsing accepts the documented pipe/line-oriented Statistics shape and preserves every parsed column; no live Los Santos capture was available in this workspace, so the test fixture is synthetic and must be replaced with a redacted real response before production tuning.
- Feed connections are grouped by provider plus normalized feed URL. Reconnect and close decisions operate on the connection subscription set; session transponder filtering remains session-local.
