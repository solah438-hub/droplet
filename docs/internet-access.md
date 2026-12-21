# Reach Droplet PC over the internet

Use Droplet for Android and Droplet PC 1.11.15 or later for WebRTC. On Windows, use the machine installer if you want Droplet to start when the PC boots before anyone signs in. Keep your existing Droplet data when upgrading.

The Android app sends its WebRTC offer to Droplet PC over the paired HTTPS endpoint. Droplet PC answers there, then queue updates and commands travel over the encrypted data channel. LAN pairing works with no internet service. Over the internet, the apps use STUN to discover possible paths. There is no TURN relay. Your phone still needs to reach the PC’s HTTPS signaling address, and both networks must allow a direct WebRTC path. A reachable signaling address alone does not guarantee a connection.

Quit Droplet PC before opening the installer. The themed installer pauses a running **Droplet Remote Access** service during the upgrade and restarts it afterward. Choose **Start after Update** if you want the window to reopen. If the service was already stopped, open Droplet PC and use **Start Windows service** if prompted.

## Pair on Wi-Fi

1. Connect the phone and PC to the same network. On Windows, open **Mobile pairing** and choose the adapter that connects the PC to that network.
2. If prompted, allow Droplet through Windows Firewall. Choose **Show new QR**, then go to **Settings → Desktop handoff → Scan desktop QR** on Android. Select **Zoom** in Droplet PC if you want a larger code.
3. Confirm the PC appears under **Paired devices** on the phone. If you already paired this PC and local access still works, use the existing pairing.

## Connect through your private Tailscale network

Update both clients to 1.11.21 or later. The embedded clients create separate Tailscale devices. Existing system Tailscale installations can keep serving other apps.

1. Open **Mobile pairing → Enable built-in Tailscale** on PC and **Settings → Desktop handoff → Built-in Tailscale** on Android (ARM64).
2. Sign in in each browser and select the same tailnet. Approve both nodes if required. Restricted networks must allow the phone to reach the new PC node on TCP 46328.
3. Select **Show Tailscale QR** on Windows. Choose **Scan Tailscale QR** on Android and confirm privately. This QR contains a device credential. Existing pinned devices can instead save and test just the new address.
4. Enable **Startup before sign-in** in Droplet PC for unattended operation. The service starts the private listener using the same profile. Android reconnects while Droplet is open. Both clients retain their local queues offline.
5. Disabling built-in Tailscale stops the connection and preserves the identity. Remove the node in the Tailscale admin console to revoke its membership. Key expiry or revocation can require signing in again.

## Option A. Connect directly

Choose **Use router or public IPv6** in Droplet PC and approve the Windows prompt.

- For public IPv4, forward TCP **46328** on your router to this PC on the same port. Reserve the PC’s LAN address in the router. Use `https://your-public-address:46328/` on Android. If the public address changes, use a dynamic DNS hostname or enter the new address.
- For global IPv6, allow inbound TCP **46328** to this PC on the router. Copy the matching bracketed HTTPS address shown in Droplet PC. The phone’s network needs a working route to that IPv6 address.

If your ISP uses carrier-grade NAT or your router cannot accept inbound connections, try the private Tailscale route. [Carrier-grade NAT address range](https://www.rfc-editor.org/info/rfc6598/)

## Test from mobile data and after reboot

1. On Android, open **Settings → Desktop handoff** and enter the public HTTPS address under **Internet access**. Choose **Save and test internet address** with Wi-Fi off.
2. Confirm the transfer list loads and check that you can pause and resume a test transfer you sent. A phone has access to its own transfers by default. The PC owner can enable full queue access per device.
3. For startup before sign-in, use **Enable startup before sign-in** in Droplet PC. Restart Windows, leave it at the sign-in screen, and repeat the mobile-data test. The PC must remain powered on and online.

To disable internet access, choose **Turn off internet access** in Droplet PC. If you configured port forwarding, remove the router rule. Local pairing continues to use its own listener.

## Maintainer note

Keep phone-to-PC queue synchronization out of unrelated UI changes. Successful phone adds, pause/resume, and both removal commands signal the desktop through `remoteQueueActivity`. The Windows window then reads the authoritative `queue` through its shared refresh function. A receipt is shown only for a newly added torrent. Preserve the existing Android action names and file-deletion consent. Before changing this path, run the desktop handoff integration test and the rendered queue smoke check together.
