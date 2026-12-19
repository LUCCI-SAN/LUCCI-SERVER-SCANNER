# LUCCI SERVER SCANNER

Android-first network diagnostics project for studying endpoint quality relevant to One Piece Bounty Rush (OPBR).

## Project goals
- Discover and record network endpoints observed during normal gameplay, where Android platform capabilities permit.
- Separate verified game-session endpoints from unrelated services before drawing conclusions.
- Measure connection latency and reliability without treating a generic TCP probe as an in-game ping measurement.
- Present clear diagnostics while avoiding changes that interrupt an active match.

## Important limitations
A discovered IP address or a successful DNS/TCP probe does not by itself prove that the address is an OPBR match server, nor that the game can be made to connect to it. Android non-root networking restrictions also limit what a companion app can observe or control. Any filtering or routing feature must be validated separately and must not be described as guaranteed server selection.

## Current status
Project setup and capability validation are in progress. Features will be marked complete only after they are implemented and tested on a device.

## Planned platforms
- Android: primary application.
- Windows: later companion implementation sharing endpoint analysis logic, with platform-specific networking code.