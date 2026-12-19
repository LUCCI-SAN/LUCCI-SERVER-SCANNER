# LUCCI SERVER SCANNER

Android diagnostic prototype for discovering DNS names requested by One Piece Bounty Rush (OPBR).

## Current prototype
- Dark royal-blue, black and silver visual identity with Rob Lucci-inspired artwork.
- Android background-setup guide for battery/autostart settings.
- User-approved, local Android VPN service.
- DNS-only observation limited to package `com.bandainamcoent.opbrww`.
- Records DNS A answers (IPv4) and displays discovered domain/IP pairs.\n- Keeps first-seen/last-seen timestamps, repeat-observation counts, and distinct monitor-session counts for each domain/IP pair.\n- Preserves existing TCP probe metadata when the same endpoint is observed again.\n- Caps stored history at 150 unique domain/IP pairs to limit device storage.
- Runs a lightweight TCP/443 reachability check for each observed IP and ranks the results in the UI.

## Optional Shizuku integration
- Includes the official Shizuku API/provider (13.1.5) as an optional integration.
- Detects whether the Shizuku binder is available, requests app-specific permission, and reports whether the backend runs as ADB/Shell (UID 2000) or Root (UID 0).
- Shizuku is not required. If absent, stopped, or permission is denied, the regular DNS monitor remains available.
- This first phase performs status and permission diagnostics only. It does not execute privileged shell commands, alter system settings, force the app to stay alive, inspect encrypted game traffic, or select/block game servers.

## Important limitations
- DNS observation sees only names resolved while the monitor is active. Cached, hard-coded IPs, encrypted DNS, IPv6-only answers, and non-DNS discovery methods may not appear.
- A DNS answer does not prove that an IP is a match server; it may be a CDN, login, analytics, or another service.
- TCP/443 connection time is not OPBR match latency, UDP performance, packet loss, or server load.
- The current build is **monitor-only**. It does not block endpoints, alter DNS answers, route match traffic, or force the game to select a server.
- No filtering should be enabled until candidate match-server domains and the impact of filtering have been independently verified. Blocking an unverified address could prevent login, matchmaking, assets, or an active match from connecting.

## How to try the monitor
1. Install the debug APK on the Android device where OPBR is installed.
2. Open LUCCI SERVER SCANNER and tap **Start monitoring** in the automatic discovery card.
3. Approve Android's VPN permission prompt.
4. Launch OPBR and use it normally for a short test.
5. Return to LUCCI and tap **Refresh results**.
6. Stop monitoring after the test.

The local VPN routes only the observer's DNS resolver address through the tunnel. Other OPBR traffic is not intentionally routed into the tunnel. Still, DNS behavior varies by Android version, Private DNS configuration, and network provider; verify that the game continues working on the device before leaving monitoring enabled.

## Build
GitHub Actions workflow: `.github/workflows/android.yml`
