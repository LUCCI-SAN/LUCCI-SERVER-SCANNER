# LUCCI SERVER SCANNER

Location-aware OPBR match-server discovery prototype for Android.

## User experience

- One main action: start or stop LUCCI.
- The app asks for Android's approximate location permission when the user first starts it.
- The app keeps the location only on the device. It is never uploaded to the catalogue service.
- The VPN engine continues to route OPBR traffic through the existing Hev relay.
- Match-pattern DNS observations are stored locally as metadata for later review.
- The app downloads a read-only region catalogue from `server-catalog/catalog.json` and caches it for offline use.

## Catalogue rules

The app recognizes the observed hostname format:

`obr-{region-token}-act-{number}.bounty-rush.com`

A hostname token is only a region hint. It does **not** prove the physical hosting location.

A region is eligible for geographic distance ranking only when:
- its catalogue entry has `status: "verified"`;
- valid latitude and longitude are present; and
- at least one non-retired server entry refers to that region.

The initial `oregon` entry is deliberately marked unverified. The known hostname and IP are stored as a candidate based on prior observation, but no physical coordinates or automatic filtering decision are inferred from them.

## Filtering status

Experimental region blocking runs while the engine is on; the start button controls both.

- Automatic (default): before starting, each region is timed with TCP connects. Regions above 150 ms, above 40 ms jitter or above 20% loss are blocked. The best region is always kept, and nothing is blocked if nothing answers.
- Manual: only the selected region is kept.

If match hosts do not answer, the AWS endpoint of the same-named area is used and marked as an estimate.

## Data handling

- The remote catalogue is read-only from the app.
- Newly observed hostnames and IP addresses are saved locally only.
- No packet payloads are stored by the discovery catalogue.
- Automatic mode sends TCP connection probes to match hosts (or the AWS regional endpoints) when measuring.
- The user's coordinates are not transmitted.
- Catalogue refresh is attempted at most once every six hours, with a bundled/cached fallback.

## Build

GitHub Actions workflow: `.github/workflows/android.yml`

The workflow runs unit tests and assembles the debug APK. The Hev 2.21.0 Android AAR is downloaded during CI and checked against its pinned SHA-256 before the build.
