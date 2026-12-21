# Desktop handoff integration

Droplet for Android can pair to a desktop or NAS over HTTPS, send a torrent with its file priorities and category, and display progress. The desktop application owns torrent execution and storage.

## Droplet for Windows QR pairing

Droplet PC listens on the selected private IPv4 adapter over TCP port **46327**. Select **Allow local network** in Mobile pairing and approve the Windows administrator prompt. Droplet creates rules for its installed launchers and the local subnet on that port. Regular updates retain the existing TLS identity, credentials, and permissions. Opening the app from a different installation path may require firewall approval again. An administrator-managed policy or an explicit firewall block takes precedence.

Android scans or pastes a URI of the form:

```text
droplet://desktop?v=3&data=<base64url-payload>
```

- The payload is 70 bytes. It contains a 4-byte IPv4 address, a 2-byte unsigned network-order port, a 32-byte ticket, and a 32-byte SHA-256 digest of the PC’s public key. Use URL-safe Base64 without padding. The Android client also reads earlier QR formats.
- The PC creates a ticket when the user shows a QR. The ticket is single-use and expires after three minutes. The TLS identity is stable across app restarts.
- Android checks the certificate validity and TLS public key against the scanned pin before sending a ticket or a bearer token. The pin applies only to the paired PC.
- Android sends `POST /api/v1/pair` with JSON `{"ticket":"…","name":"Phone model"}`. The server returns HTTP 201 and `{"token":"…" }`. Each phone gets a different token. Replayed or expired tickets return 401.
- Windows stores token digests and revokes devices individually. Use a fresh QR for each phone. If the PC gets a new address, choose **Update PC address** on Android. The existing token and TLS pin remain in use.
- A pinned HTTPS request to `GET /api/v1/health` checks reachability without enrollments or access tokens. A successful response contains `{"service":"droplet-desktop"}`.

## Internet access

The built-in Droplet-to-Droplet transport uses WebRTC. The authenticated phone posts a data-only SDP offer to `/api/v1/webrtc` on the paired HTTPS listener. Droplet PC returns the SDP answer. The resulting ordered, reliable data channel carries queue requests through the same per-device access checks. Older Droplet versions and compatible third-party endpoints can still use the HTTPS queue API.

Follow the [internet access setup](docs/internet-access.md). Built-in Tailscale supports initial pairing by private QR. The engine forwards the authenticated jobs API over its private node. Pair locally first for direct WebRTC access. Android uses the same saved certificate pin, device token, and transfer permissions with the internet address. Enrollment and health checks stay on the local listener.

## Manual pairing

In Droplet for Windows, open **Mobile pairing**, choose the PC’s private address, and generate an access token for the intended device. Copy the HTTPS address and the complete token to Android. The Windows manual token has the form **droplet-pc.\<pin\>.\<token\>**. Android uses the pin during TLS verification and sends only the token as the bearer credential. Manual credentials appear in the same individually revocable device list as QR enrollments.

### Compatible third-party servers

Expose a base URL such as `https://downloads.example.net/` and give the user a revocable, high-entropy access token. The Android app appends `api/v1/jobs` to the base URL. A base path such as `https://example.net/droplet/` is supported. Serve the API without redirects using a TLS certificate trusted by Android.

Requests have `Accept: application/json` and `Authorization: Bearer <token>`. A successful `GET` completes pairing. Android encrypts the token with Android Keystore before storing it.

## List transfers

`GET /api/v1/jobs` returns HTTP 200 with a `jobs` array and a `scope` of `own` or `all`. Only jobs submitted by the authenticated device are visible by default. The PC owner can enable full queue access per device. A `next` cursor indicates another page is available at `GET /api/v1/jobs?after=<next>`.

```json
{
  "scope": "own",
  "jobs": [
    {
      "id": "job-f63a",
      "name": "Linux ISO",
      "state": "Downloading",
      "progress": 0.42,
      "message": "Connected to eight peers",
      "downloadBytesPerSecond": 2260992,
      "uploadBytesPerSecond": 163840
    }
  ]
}
```

Keep `id` stable. Use a short, user-facing `state` and a progress fraction from 0 to 1. The message and speed fields are optional. Keep the complete response below 256 KiB and return only jobs visible to the token. Android polls authorized transfers while its main window is in the foreground and displays them on the Torrents home screen.

`POST /api/v1/jobs/<id>/action` accepts `{"action":"pause"}`, `{"action":"resume"}`, `{"action":"stop"}`, or `{"action":"remove-with-files"}`. Stop removes a job and preserves its files. Android sends `remove-with-files` only after the user opts in to deletion and confirms the removal. Return 404 for a job outside the caller's scope. Older jobs without an owner are visible only to full-queue devices.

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
| `startPaused` | Optional. A true value queues the torrent paused. |
| `sequential` | Optional. Apply the requested sequential download setting when supplied. |

At least one source is present. When both are supplied, use the validated `.torrent` metadata to preserve ordering and private-tracker rules. Repeated POSTs for an accessible torrent return the existing job. A duplicate outside the caller’s scope returns 409 without granting access. Use the supplied hash and the torrent engine's v1/v2 aliases for deduplication.

Return 401 for an invalid token, 403 for a token without access, and 400 for invalid torrent metadata or priorities. Sending an existing Android torrent keeps the phone copy queued. Sending from Android Torrent Search or the clipboard creates only the PC job.

## Integration checks

- Pair with an empty queue and confirm that Android shows an empty transfer list.
- Submit a magnet and a `.torrent` file. Confirm file priorities and the selected category on the desktop.
- Submit the same torrent twice. Confirm the job ID stays the same.
- Change a job's progress on the desktop and confirm the Android list refreshes.
- Pair two phones with different QR codes. Reuse the same code and verify that enrollment is rejected.
- Generate a Windows manual token. Verify that Android accepts the complete address and token and rejects an altered pin.
- Revoke one phone and verify that the other still reaches the transfer queue. Confirm that Android hides **Send to PC** when reachability fails.
