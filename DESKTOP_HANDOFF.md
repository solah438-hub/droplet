# Desktop handoff integration

Droplet for Android can pair to a desktop or NAS over HTTPS, send a torrent with its file priorities and category, and display progress. The desktop application owns torrent execution and storage.

## Pairing

Expose a base URL such as `https://downloads.example.net/` and give the user a revocable, high-entropy access token. The Android app appends `api/v1/jobs` to the base URL. A base path such as `https://example.net/droplet/` is supported. Serve the API without redirects using a TLS certificate trusted by Android.

Requests have `Accept: application/json` and `Authorization: Bearer <token>`. A successful `GET` completes pairing. Android encrypts the token with Android Keystore before storing it.

## List transfers

`GET /api/v1/jobs` returns HTTP 200 with a `jobs` array. The Android handoff screen polls about every 15 seconds while open.

```json
{
  "jobs": [
    {
      "id": "job-f63a",
      "name": "Linux ISO",
      "state": "Downloading",
      "progress": 0.42,
      "message": "Connected to eight peers"
    }
  ]
}
```

Keep `id` stable. Use a short, user-facing `state` and a progress fraction from 0 to 1. The `message` is optional. Keep the complete response below 256 KiB and return only jobs visible to the token.

## Accept a torrent

`POST /api/v1/jobs` receives a JSON object and returns a single job object with HTTP 200 or 201.

| Field | Meaning |
| --- | --- |
| `infoHash` | Hex torrent identifier. Android can send a 40-character v1 or legacy v2 identifier, or a 64-character v2 hash. Validate it against the metadata. |
| `name` | User-facing torrent name. |
| `magnet` | Optional magnet URI. |
| `torrentBase64` | Optional Base64-encoded `.torrent` metadata. Android includes it when available and the binary is at most 8 MiB. |
| `filePriorities` | Optional file-indexed array of libtorrent priorities from 0 to 7. Zero skips that file. Apply after metadata arrives if only a magnet was provided. |
| `category` | Optional category name. Resolve it to a destination using desktop preferences. |

At least one source is present. When both are supplied, use the validated `.torrent` metadata to preserve ordering and private-tracker rules. Repeated POSTs for the same torrent should return the existing job. Use the supplied hash and the torrent engine's v1/v2 aliases for deduplication.

Return 401 for an invalid token, 403 for a token without access, and 400 for invalid torrent metadata or priorities. Android keeps the local torrent queued after handoff so the user can choose when to stop it.

## Integration checks

- Pair with an empty queue and confirm that Android shows an empty transfer list.
- Submit a magnet and a `.torrent` file. Confirm file priorities and the selected category on the desktop.
- Submit the same torrent twice. Confirm the job ID stays the same.
- Change a job's progress on the desktop and confirm the Android list refreshes.
- Revoke the access token and verify that Android reports the authentication error.
