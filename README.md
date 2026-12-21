# LUCCI SERVER SCANNER

Android network-diagnostics prototype for One Piece Bounty Rush (OPBR).

## Current engine milestone (0.7.0)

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
- The local SOCKS5 relay normally passes traffic through unchanged. Only after the user explicitly arms Fallback Test can it drop outbound UDP/6001 packets to the first matched candidate for 6 seconds; forwarding is then restored automatically. It does not decrypt game traffic or force the game to accept another server.
- The Shizuku integration remains optional permission/identity diagnostics only. Shizuku does not provide the VPN packet path.
- DNS answers and observed IP:port destinations are not proof that an endpoint is a match server. They may belong to login, CDN, telemetry, matchmaking, or other game services.
- TCP connect time and DNS response time are not OPBR match ping. This app does not currently calculate in-match UDP RTT, packet loss, or server load.
- Continuous automatic filtering remains disabled. The optional Fallback Test is an explicit, one-shot fault-injection experiment and can interrupt or end the active match.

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

## Not yet implemented

- Full IPv6 tunnel routing and dual-stack UDP relay validation.
- Confirmation that every `obr-…-act-…` endpoint is exclusively a match server across all game modes and regions.
- True in-match UDP RTT and packet-loss measurement at the game-protocol level.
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
