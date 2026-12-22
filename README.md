# LUCCI SERVER SCANNER

## Version 0.9.3 — comprehensive passive diagnostics

## Version 0.9.4 — standalone UDP diagnostics export

- Adds a dedicated Statistics button that copies only `udpEndpointDiagnostics` as formatted JSON, independent of the full diagnostic report.
- The export uses the same in-memory passive endpoint snapshot as the full report; it does not start probes, change routing, or modify forwarded packets.

- Records metadata for every UDP destination IP/port successfully observed by the local SOCKS relay, not only UDP/5111 and UDP/6001.
- Per-endpoint records include TX/RX packet and byte counts, Lobby/Match phase counts, payload-size histograms, and independent TX/RX inter-arrival summaries.
- Inter-arrival percentiles are explicitly descriptive timing only. They are not RTT, loss, or proof of server delay.
- Current-session DNS mappings are separated from historical DNS records. Match detection no longer seeds its IP/domain map from DNS observations made in previous sessions.
- Removes active TCP/443 reachability checks against DNS endpoints. Real TCP connection establishment timings are retained only when they belong to actual OPBR TCP CONNECT traffic.
- The full JSON report includes all-port UDP diagnostics, current-session DNS associations, explicit coverage limits, and a bounded endpoint cap with an overflow counter.
- UDP payload contents are not stored by the new all-port tracker. The existing 6001 field scanner remains a correlation heuristic only; it does not validate protocol semantics or authorize server ranking/blocking.
- Adds tests for all-port direction/phase accounting, payload-size families, inter-arrival gaps, current-session DNS scope, endpoint-cap reporting, variable packet lengths, and independent random traffic.

## Remaining measurement limits

- IPv6 is still outside the VPN tunnel and is not covered by the relay telemetry.
- A match-domain name plus UDP/6001 remains a candidate heuristic, not proof of a dedicated match-server role.
- The current packet-field scanner does not establish the meaning of sequence, acknowledgement, timestamp, or request-ID fields. No RTT or packet-loss verdict is approved for server selection.
- These diagnostics do not predict the quality of a future match server before the game connects to it.
- No active UDP probes are sent and the new diagnostic capture does not modify, delay, or drop forwarded packets.


Android network-diagnostics prototype for One Piece Bounty Rush (OPBR).

## Current engine milestone (0.9.0)

- Dark royal-blue, black and silver visual identity with Rob Lucci artwork.
- Background-setup guide and foreground notification with an explicit stop action.
- Android `VpnService` allowlist restricted to `com.bandainamcoent.opbrww`.
- IPv4 traffic from OPBR is sent through the VPN TUN interface.
- Hev Socks5 Tunnel 2.21.0 is pinned as an Android AAR and connected through its JNI API.
- A local SOCKS5 relay supports TCP CONNECT and UDP ASSOCIATE, including UDP DNS queries.
- Outbound relay sockets are protected from the VPN to avoid routing loops.
- The relay records observed destination IPs, ports and protocols, as well as DNS A/AAAA answers seen in UDP/53 responses.
- Hev packet/byte counters are persisted and shown in the app.
- A low-overhead SOCKS relay diagnostic panel records accepted SOCKS sessions, greeting/request stages, TCP connect successes/failures, TCP payload bytes in both directions, UDP association state, outgoing UDP packets/bytes, matched return packets/bytes, unmatched replies, malformed SOCKS datagrams, and relay errors.
- Recent diagnostic events contain only stage transitions and failures; packet counters remain in memory and are flushed by the watchdog to avoid per-packet preference writes.
- A watchdog checks the native tunnel and local SOCKS server. If either stops, the VPN is closed to restore the normal Android network route.
- A default-network callback stops the tunnel on network changes so the relay does not continue using an obsolete local address.
- Stored destination history is capped at 250 entries; DNS history is capped at 150 entries.

## Current routing boundaries

- **IPv4 only is routed through Hev in this milestone.** IPv6 is deliberately not added to the VPN route yet, so IPv6 traffic follows Android's normal network route instead of being silently blackholed.
- The local SOCKS5 relay passes forwarded traffic through unchanged in the comprehensive diagnostics build. The legacy UDP/6001 Fallback Test is disabled in code, removed from the dashboard and notification, and cannot drop packets.
- The Shizuku integration remains optional permission/identity diagnostics only. Shizuku does not provide the VPN packet path.
- DNS answers and observed IP:port destinations are not proof that an endpoint is a match server. They may belong to login, CDN, telemetry, matchmaking, or other game services.
- TCP connect time and DNS response time are not OPBR match ping. Packet-spacing gaps are not RTT and are not used as RTT.
- Automatic filtering and legacy packet-drop fault injection are disabled. The diagnostic capture does not delay or drop forwarded traffic.

## First device test

1. Install the debug APK on an Android 10+ device with OPBR installed.
2. Stop any other VPN application first; Android normally permits only one active VPN service.
3. Start LUCCI from the OPBR lobby, not while a match is active, and approve the Android VPN permission prompt.
4. Open OPBR and use the lobby normally. Confirm that the tunnel packet counters and observed destinations increase.
5. Only after the lobby remains stable should a short normal match be used to check whether the route remains connected.
6. Stop the engine from the app or its persistent notification after the test.

If the game loses connectivity, stop LUCCI immediately. The watchdog is intended to fail open when it detects a stopped component, but this still requires real-device testing.

## Build and dependency integrity

GitHub Actions workflow: `.github/workflows/android.yml`

The Hev 2.21.0 AAR is downloaded during CI and verified against its pinned SHA-256 before Gradle builds the APK. The library requires Android API 29 or newer, which is reflected in this app's `minSdk`.

## Current RTT-correlation check and remaining limits

- The passive UDP/6001 analyzer runs only in MATCH phase and only for an endpoint mapped in the current session to an `obr-{name}-act-{num}.bounty-rush.com` DNS name.
- The strong detector scans 8-byte candidates in the first 256 payload bytes. The weaker fallback scans 4-byte aligned candidates in the first 64 bytes.
- A token match is counted only when one inbound packet maps to one outstanding outbound packet and exactly one token position can be identified for that pair.
- The report records the outbound and inbound byte offsets. A correlation pattern is surfaced only when one exact offset pair accounts for at least 80% of the unambiguous position matches and reaches the 20-sample 64-bit or 50-sample 32-bit threshold.
- A stable offset pair is still only a protocol-correlation candidate. It does **not** prove that the field is a request/response identifier or that the derived delay is valid server RTT. Reports explicitly keep `protocolSemanticsValidated=false` and `rttApprovedForServerQualityDecisions=false`.
- Until protocol semantics are independently confirmed and the candidate delay is compared against repeated real-match outcomes, do not use these values to rank, block, or select servers.
- The analyzer stores no payload bytes or token values, sends no probes, and does not block or delay traffic. TCP timings and packet gaps are excluded from RTT calculations.

## Not yet implemented

- Full IPv6 tunnel routing and dual-stack UDP relay validation.
- Confirmation that every `obr-…-act-…` endpoint is exclusively a match server across all game modes and regions.
- Validated packet-loss, server-load, and endpoint-quality measurements.
- A validated endpoint-quality policy and automatic allow/block decisions.

## Version 0.6.1
- Added persistent notification actions to mark match start and match end without opening the app.
- The VPN engine remains active until the user stops it from the app.


## Version 0.7.0 — automatic match detection and fallback experiment

- Matches DNS names using the strict pattern `obr-{name}-act-{num}.bounty-rush.com` and associates the result with its observed IP.
- A match candidate is counted only when OPBR traffic is observed on UDP/6001 to that mapped IP.
- `MATCH_PENDING` becomes `MATCH_ACTIVE` only after repeated outbound and inbound UDP traffic to the same candidate endpoint. This is a network heuristic, not direct access to the game's internal match state.
- The dashboard and copied report display candidate match endpoints separately from other game destinations.
- An optional Fallback Test can be armed while in the lobby. After `MATCH_ACTIVE` is detected, it drops outbound UDP/6001 packets to the first candidate for 6 seconds, restores pass-through automatically, then watches for up to 25 seconds for bidirectional traffic to a different matching endpoint.
- A detected alternative means only that traffic to another candidate was observed. It does not prove the game recovered or that the match continued successfully.
- Ending the match or stopping the VPN cancels any armed or active fault-injection test.


## Version 0.8.0 — passive pre-match UDP/5111 instrumentation

- Adds passive observation of game-originated UDP/5111 datagrams as they successfully leave the local relay and return to the game.
- Records only current-session Lobby traffic. Candidate DNS associations are accepted only when the matching `obr-…-act-…` DNS response is observed during the current scanner session; old endpoint history is not used to infer current-session quality.
- Reports per-endpoint outbound/inbound packet counts, bytes, packet-size ranges, inter-arrival spacing percentiles, and first/last timestamps.
- Compares CRC32+length fingerprints transiently. Identical outbound/inbound payload fingerprints are reported only as possible echo-return timing samples; they are not treated as confirmed application-level RTT.
- Does not save packet payloads, generate active probes, or block/alter any UDP/5111 or UDP/6001 traffic. The 5111 protocol role and its relationship to actual match quality remain unverified until device reports are compared with the selected match endpoint.


## Version 0.9.1 — verify stable token positions

- Records the TX and RX byte offset for every unambiguous token correlation and exports the offset-pair histogram without exposing token values or payload data.
- Requires one dominant offset pair to account for at least 80% of position-confirmed samples before reporting a correlation pattern.
- Reports `CORRELATION_PATTERN_FOUND_NOT_PROTOCOL_VALIDATED`, `NO_STABLE_CORRELATION_PATTERN`, or `INSUFFICIENT_DATA`; none means that RTT is approved for server-quality decisions.
- Adds tests for fixed but different TX/RX offsets, changing field positions, repeated static fields, ambiguous replies, stale requests, and sample thresholds.
- Remains entirely passive: no probes, no packet blocking/delay, and no payload persistence.


## Version 0.9.2 — unified full diagnostic capture

- Replaces the partial text export with one structured JSON snapshot containing app/device metadata, available memory, battery and thermal readings, active network capabilities and link DNS, tunnel status and native counters, persisted tunnel counters, every SOCKS/TCP/UDP relay counter, match detection, passive UDP/6001 and UDP/5111 analysis, DNS associations, observed destinations, and timestamped relay events.
- Adds a one-tap user marker for a noticeable gameplay lag event so the event can be compared with network timestamps.
- Records a bounded device/network timeline every 10 seconds while the VPN service is active (memory availability, battery readings, thermal status, power-save state, active network validation/type, bandwidth estimates, signal-strength reading when exposed, interface and DNS servers).
- The capture is read-only: it sends no probes, changes no routing, blocks/delays/drops no packets, and stores no payload or token values.
- Fields unavailable to Android or the current engine are omitted or explicitly marked unavailable; signal strength and thermal values are observations, not server-quality measurements.
- Export is JSON copied to the clipboard from Statistics. Paste the complete JSON into the diagnostic conversation.
