# Self-host 4.28.0 upgrade (revision 1)

Update the DrCramer/calab fork and deployed API/web from 4.25.2 to published
upstream 4.28.0 (2b88a0e55b1effcd4e4a1660dbeabd2c364bdbd2).

Preserve preset wire IDs, quality order, permission and plan enforcement,
first-run server URL and fork update feed, site upload limits, secrets,
volumes, attribution and licences. Adopt upstream board, session and meeting logic
with its existing feature gate, authentication and permissions. Append upstream
migrations 157–158 as 159–160 without changing any applied migration.

Use the isolated release checkout and a versioned runtime. Run generation,
protocol/media checks, full fork CI and Windows install/start smoke. Rehearse
migration on a restored database and compare with a fresh schema. Take final
database, file and configuration backups, replace API/web only, and check
public API, assets, gateway and LiveKit control. Publish verified Windows
installer and feed on DrCramer/calab. The previous image and matching database
backup support rollback before new writes. Live recordings and physical Windows
media are outside the automated smoke. No bot announcement, per owner preference.
