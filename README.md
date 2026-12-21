# LUCCI SERVER SCANNER

Android network-diagnostics prototype for One Piece Bounty Rush (OPBR).

## Current engine milestone (0.5.0)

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
- The local SOCKS5 relay is a pass-through bridge. It does not block destinations, modify game packets, decrypt game traffic, or force a server choice.
- The Shizuku integration remains optional permission/identity diagnostics only. Shizuku does not provide the VPN packet path.
- DNS answers and observed IP:port destinations are not proof that an endpoint is a match server. They may belong to login, CDN, telemetry, matchmaking, or other game services.
- TCP connect time and DNS response time are not OPBR match ping. This app does not currently calculate in-match UDP RTT, packet loss, or server load.
- Automatic filtering is intentionally disabled until match-server endpoints are verified and pass-through stability is confirmed on the device. Blocking a mistaken endpoint could interrupt login, matchmaking, resources, or an active match.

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
- Reliable identification of match-server endpoints.
- In-match UDP latency and packet-loss measurements.
- A conservative endpoint-quality policy.
- Any automatic allow/block decision.

## Version 0.6.1
- Added persistent notification actions to mark match start and match end without opening the app.
- The VPN engine remains active until the user stops it from the app.
