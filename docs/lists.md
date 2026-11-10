# Blocklists and data sources

Checked: 2026-11-10. Rule: a source must allow commercial use (Lelaps has a paid Pro tier) and be compatible with GPL-3.0.

| Source | Use | License | Status | Note |
|---|---|---|---|---|
| Hagezi TIF (`wildcard/tif-onlydomains.txt`) | F1 scam / malware / phishing block | GPL-3.0 | ✓ used | ~1.05M domains. Aggregates many threat feeds (incl. URLhaus). |
| Hagezi native.* (`samsung`, `xiaomi`, `huawei`, `oppo-realme`, `vivo`, `apple`, `amazon`, `tiktok`) | F1 tracker / telemetry block | GPL-3.0 | ✓ used | OEM telemetry. Not ads. |
| Hagezi URL shorteners (`wildcard/urlshortener-onlydomains.txt`) | F8 short-link check | GPL-3.0 | ✓ used | ~9.8k domains. |
| Hagezi NRD (`hagezi/nrd`, `domains/nrd7.txt`) | F8 new-domain check | GPL-3.0 | ✓ used | ~2.8M domains. Shipped as Bloom filter (1% false positives, CAUTION only). |
| Lelaps app trackers (`packs/src/trackers.txt`) | F1/F2 app tracker block | GPL-3.0 (ours) | ✓ used | Curated analytics / attribution SDK domains. No ad networks. |
| StevenBlack hosts | – | MIT | ✗ not used | Base list is mostly ad domains (Play ad-blocking policy). |
| OpenPhish community feed | – | Non-commercial only | ✗ not used | Conflicts with Pro income. |
| URLhaus host file | – | CC0 | ✗ endpoint gone (HTTP 410) | Covered by Hagezi TIF. |
| MalwareBazaar SHA-256 export | F15 APK hashes | CC0 | ⏸ optional | Free export removed (HTTP 410). Needs free abuse.ch Auth-Key → GitHub secret `ABUSE_CH_AUTH_KEY`. Without it, F15 uses only the curated hash list. |
| Disconnect / DuckDuckGo Tracker Radar | – | CC BY-NC-SA | ✗ not used | Non-commercial. |

## Formats (built by `tools/list-builder`)

| File | Content | Format |
|---|---|---|
| `threats.bin` | TIF + own block list | Sorted 64-bit domain hashes |
| `trackers.bin` | native.* + app trackers | Sorted 64-bit domain hashes |
| `shorteners.bin` | URL shorteners | Sorted 64-bit domain hashes |
| `nrd.bloom` | NRD 7 days | Bloom filter |
| `apk-malware.bin` | Android malware SHA-256 | Sorted 256-bit hashes |

Every file is wrapped in a signed envelope (`SignedEnvelope`, Ed25519) or, for large files, has a signed `manifest.json` with SHA-256 of each file.
