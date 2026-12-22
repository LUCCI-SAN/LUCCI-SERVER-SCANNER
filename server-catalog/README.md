# Public server catalogue

The Android app reads this file over HTTPS:

`https://raw.githubusercontent.com/LUCCI-SAN/LUCCI-SERVER-SCANNER/feat/location-aware-server-catalog/server-catalog/catalog.json`

The catalogue is deliberately read-only to the mobile app. New observations are stored locally and must be reviewed before a maintainer adds them here.

## Schema version 1

- `schemaVersion`: must be `1`.
- `revision`: monotonically increasing integer.
- `updatedAt`: UTC timestamp.
- `regions[]`: region records.
- `servers[]`: observed server hostname/IP mappings.

A region requires:
- `id`: lowercase region token extracted from `obr-{token}-act-{number}`.
- `name`, `country`.
- `latitude`, `longitude`: null until the location is independently verified.
- `status`: `unverified` or `verified`.
- `confidence` and `evidence`: explain why the location is believed.

A server requires:
- `hostname`: full observed DNS name.
- `ipAddresses[]`: observed address list.
- `regionId`: matching region ID.
- `status`: `candidate`, `verified`, `retired`, or `disabled`.
- `confidence` and `evidence`.

## Review policy

1. A hostname token is a hint, not independent geolocation evidence.
2. IP geolocation databases can point to a provider or network registration location rather than the physical game server.
3. A region can only be used in distance ranking when its coordinates and physical location have been independently verified.
4. Do not copy a DNS candidate into the verified list solely because it matches the hostname pattern.
5. Keep historical and current IPs distinguishable and update the revision/timestamp with every accepted change.
