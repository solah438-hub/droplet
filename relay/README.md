# Droplet Remote Access

## Connect a free hosting account

Create a [Cloudflare account](https://dash.cloudflare.com/sign-up) and select **Workers Free**. Cloudflare supports SQLite Durable Objects and hibernating WebSockets on that tier. The free limits apply to all rooms under the account. [Cloudflare pricing](https://developers.cloudflare.com/durable-objects/platform/pricing/)

The account owner authorizes Wrangler through Cloudflare’s browser sign-in. Keep Cloudflare credentials, the provisioning secret, and room credentials out of chat, logs, and git. A free `workers.dev` address is enough.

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
