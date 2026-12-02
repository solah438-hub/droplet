# Droplet Remote Access

## One-time Windows setup

1. Download the [Droplet Remote Setup launcher](https://github.com/solah438-hub/droplet/releases/download/v1.11.6-preview/Droplet-Remote-Setup.exe) on the Windows PC. Use the Windows account that owns your Droplet settings. Quit Droplet from its tray menu if it is already running.
2. Paste the private, one-time setup code supplied by the relay operator and select **Set up remote access**. The launcher downloads and verifies the Windows preview if needed. Complete the installer and approve the Windows prompt to enable startup before sign-in.
3. Install the signed [Android preview APK](https://github.com/solah438-hub/droplet/releases/tag/v1.11.10-preview). Open the paired phone once while both devices are on the same network. If this is a new pairing, use **Mobile pairing** on Windows and **Desktop handoff** on Android.

The code expires after 72 hours. If you cancel the Windows prompt after activation, reopen the launcher to continue using the saved configuration. If the launcher reports that it cannot reach the relay, it checks connectivity before redeeming the code.

If the PC was set up with the earlier launcher, run the updated launcher and select **Set up remote access**. It changes the hosted relay address in the existing profile and preserves the room, Windows service, and paired devices. Allow about 30 seconds for the PC to reconnect and check **Mobile pairing**.

On Android 1.11.6 or newer, open **Settings → Desktop handoff → Test remote access** while still on Wi-Fi. This tests the relay directly. If it reports the PC is offline, open **Mobile pairing** on Windows and check whether the PC has connected to the relay. Use **Settings → Updates → Preview updates** to receive newer Android prereleases after installing the first build that supports this option.

On mobile data, Android uses the system’s default route. On supported versions, it can try Android’s HTTP/3-capable engine before standard HTTPS. Android 1.11.9 adds deadlines to both connections and caps **Test remote access** at 25 seconds. After updating Android, turn off Wi-Fi and run the test again. If it fails, share the DNS, TLS, timeout, or HTTPS result shown in the app.

Android 1.11.10 tries a dedicated WebView HTTPS transport first for the hosted relay. The relay’s phone capability is used for that HTTPS session. The app’s pinned TLS connection carries the PC pairing credential. The [browser check](https://droplet-pc-relay-562aed74.pages.dev/connection-check/) can compare health and session-opening requests on the same network using a dummy pairing.

### Issuing a setup code

Deploy the Worker below. The relay operator can send an authenticated `POST /v1/enrollments` to the Worker with the provisioning credential in the Authorization header and share only the returned `code` privately. The gateway pins the code to one room and returns the room credentials on redemption. The Windows launcher targets the hosted Droplet preview relay. A different operator can rebuild it with their own origin, installer URL, and installer SHA-256 in `RemoteSetup.cs`.

## Connect a free hosting account

Create a [Cloudflare account](https://dash.cloudflare.com/sign-up) and select **Workers Free**. Cloudflare supports SQLite Durable Objects and hibernating WebSockets on that tier. The free limits apply to all rooms under the account. [Cloudflare pricing](https://developers.cloudflare.com/durable-objects/platform/pricing/)

The account owner authorizes Wrangler through Cloudflare’s browser sign-in. Keep Cloudflare credentials, the provisioning secret, and room credentials out of chat, logs, and git. A free `workers.dev` address is enough.

The hosted preview also uses a [Cloudflare Pages service binding](https://developers.cloudflare.com/pages/functions/bindings/#service-bindings) as a public address for the same Worker. Deploy the optional gateway from `relay/pages` after updating the Pages project and Worker service names in its Wrangler configuration. The gateway forwards room connections and one-time code redemption. Code issuance and revocation stay on the Worker’s operator endpoint. The mobile HTTPS transport forwards the same encrypted TLS records and expires abandoned streams.

## Deployment and provisioning

1. From the `relay` directory, run the authenticated Wrangler deployment using `wrangler.jsonc`. Install Wrangler locally or use the team’s existing copy. Check the deployed `/health` endpoint and its protocol version.
2. Configure the Worker’s secret named `PROVISION_TOKEN` through Wrangler or the dashboard. Use 32 random bytes encoded as base64url without padding. Store it in an operator credential store, separate from app releases. A PC installation gets a room host credential and a separate phone tunnel credential.
3. On the intended Windows PC, run `Provision-Desktop.ps1` in the Droplet owner's Windows session. Supply the Worker HTTPS origin and enter the provisioning secret in the script’s protected prompt. The script writes `relay.json` inside the existing user profile.
4. Use the Droplet Windows machine installer so the executable is under Program Files. Open **Mobile pairing** and choose **Enable startup before sign-in**. Approve UAC. This installs the automatic Windows engine service under its virtual service account. The existing queue, pinned PC key, and paired-device registry remain in the owner profile.
5. Open the paired Android app on the same LAN once after provisioning. It learns the remote room over its existing authenticated HTTPS connection and stores it encrypted with Android Keystore.

The app installer needs `-PdropletMachineInstaller=true` for this mode. The service account needs explicit access to selected download folders. A mapped drive tied to the desktop sign-in session cannot be assumed to exist for the service. Use approved local paths or configure a service-accessible UNC path. Any upgrade of a machine installation with the service enabled must stop and start the service around the installer. The preview deliberately directs service users to the machine installer when they invoke the legacy in-app update.

## Verification before distribution

- Pair once. On the phone, turn Wi-Fi off and verify it can use mobile data to list, add, and control its authorized PC torrents.
- Close the Windows UI. Confirm the phone still works and transfers continue. Kill the engine service on a test PC and verify Windows recovers it.
- Reboot Windows and leave it at the sign-in screen. Verify the phone reconnects from a separate network, including a test with DHCP renewal or interrupted internet. Restart Android and repeat.
- Revoke a phone and confirm that both LAN and relay requests fail. Check that the relay cannot reach the local owner-only UI endpoint and receives no torrent content.
- Exercise the existing per-user-to-machine installer transition, capture reboots after upgrades, and verify the chosen download folders under the service account before distributing.

The Worker forwards TLS records to the PC and stores hashes of the two relay credentials. It handles no torrent payloads. The inner TLS session uses the phone’s saved PC public-key pin. The PC still checks the per-phone access token and queue permissions for every transfer operation. Local owner UI traffic uses a distinct loopback TLS listener protected by a per-start capability.
