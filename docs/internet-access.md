# Reach Droplet PC over the internet

Use Droplet for Android and Droplet PC 1.11.15 or later for WebRTC. On Windows, use the machine installer if you want Droplet to start when the PC boots before anyone signs in. Keep your existing Droplet data when upgrading.

The Android app sends its WebRTC offer to Droplet PC over the paired HTTPS endpoint. Droplet PC answers there, then queue updates and commands travel over the encrypted data channel. LAN pairing works with no internet service. Over the internet, the apps use STUN to discover possible paths. There is no TURN relay. Your phone still needs to reach the PC’s HTTPS signaling address, and both networks must allow a direct WebRTC path. A reachable signaling address alone does not guarantee a connection.

Quit Droplet PC before opening the installer. The themed installer pauses a running **Droplet Remote Access** service during the upgrade and restarts it afterward. Choose **Start after Update** if you want the window to reopen. If the service was already stopped, open Droplet PC and use **Start Windows service** if prompted.

## Pair on Wi-Fi

1. Connect the phone and PC to the same network. On Windows, open **Mobile pairing** and choose the adapter that connects the PC to that network.
2. If prompted, allow Droplet through Windows Firewall. Choose **Show new QR**, then go to **Settings → Desktop handoff → Scan desktop QR** on Android. Select **Zoom** in Droplet PC if you want a larger code.
3. Confirm the PC appears under **Paired devices** on the phone. If you already paired this PC and local access still works, use the existing pairing.

## Connect through your private Tailscale network

Update both apps to 1.11.17 or later. If you already use Tailscale for Jellyfin on this PC, use that same tailnet. Droplet PC listens on its Tailscale IPv4 address, and Droplet Android verifies the PC's existing certificate and uses the same paired-device permissions. [Tailscale IP addresses](https://tailscale.com/docs/concepts/tailscale-ip-addresses)

1. Connect both devices to the same tailnet.
2. In Droplet PC, open **Mobile pairing → Use Tailscale**. Select **Allow Tailscale in Windows Firewall** if Windows blocks the connection. The rule is scoped to the Droplet program and Tailscale IPv4 range on TCP **46328**.
3. Select **Show Tailscale QR** on Windows. On Android, go to **Settings → Connections → Desktop handoff → Scan Tailscale QR**. Review the address and masked access token, then connect. The QR contains a device token and should be treated as a credential. The same dialog can copy the HTTPS address and token for manual pairing. If you already have a working pinned pairing, you can instead copy just the address and use **Save and test Tailscale address**.
4. If your tailnet restricts traffic by port, allow the phone to reach the PC on TCP **46328** in addition to Jellyfin's port. [Tailscale connectivity troubleshooting](https://tailscale.com/docs/reference/troubleshooting/connectivity/connect-device-failure)
5. To reconnect after a PC reboot before Windows sign-in, enable **Run unattended** in Tailscale and **Enable startup before sign-in** in Droplet PC. [Tailscale unattended mode](https://tailscale.com/docs/how-to/run-unattended)

## Option A. Connect directly

Choose **Use router or public IPv6** in Droplet PC and approve the Windows prompt.

- For public IPv4, forward TCP **46328** on your router to this PC on the same port. Reserve the PC’s LAN address in the router. Use `https://your-public-address:46328/` on Android. If the public address changes, use a dynamic DNS hostname or enter the new address.
- For global IPv6, allow inbound TCP **46328** to this PC on the router. Copy the matching bracketed HTTPS address shown in Droplet PC. The phone’s network needs a working route to that IPv6 address.

If your ISP uses carrier-grade NAT or your router cannot accept inbound connections, try the private Tailscale route or the signaling fallback below. [Carrier-grade NAT address range](https://www.rfc-editor.org/info/rfc6598/)

## Optional signaling fallback. Run Tailscale on Windows

Funnel can make signaling reachable when router forwarding is unavailable. It uses Tailscale’s managed service and does not relay the WebRTC data channel. The networks still need to allow the channel to connect directly.

1. Install Tailscale on the PC, sign in, and enable Funnel for that PC. Tailscale provides the public endpoint through its managed service. Android only needs Droplet. [Tailscale Funnel requirements](https://tailscale.com/docs/features/tailscale-funnel)
2. In Droplet PC, choose **Use a desktop tunnel**. Copy and run the command shown in PowerShell on the PC.

   ```powershell
   tailscale funnel --bg --tcp=443 tcp://127.0.0.1:46328
   ```

3. Take the public hostname from the command output and prefix it with `https://`, such as `https://pc.example-tailnet.ts.net/`. Use raw TCP forwarding so Android can verify Droplet PC’s original TLS certificate. [Tailscale Funnel CLI](https://tailscale.com/docs/reference/tailscale-cli/funnel)
4. Enable **Run unattended** in the Tailscale Windows tray menu if the PC should be reachable before sign-in. [Tailscale unattended mode](https://tailscale.com/docs/how-to/run-unattended)

## Test from mobile data and after reboot

1. On Android, open **Settings → Desktop handoff** and enter the public HTTPS address under **Internet access**. Choose **Save and test internet address** with Wi-Fi off.
2. Confirm the transfer list loads and check that you can pause and resume a test transfer you sent. A phone has access to its own transfers by default. The PC owner can enable full queue access per device.
3. For startup before sign-in, use **Enable startup before sign-in** in Droplet PC. Restart Windows, leave it at the sign-in screen, and repeat the mobile-data test. The PC must remain powered on and online. If you use Tailscale, confirm unattended mode is enabled there too.

To disable internet access, choose **Turn off internet access** in Droplet PC. If you configured port forwarding, remove the router rule. If you enabled Funnel, run `tailscale funnel --tcp=443 off` on the PC. Local pairing continues to use its own listener.

## Maintainer note

Keep phone-to-PC queue synchronization out of unrelated UI changes. Successful phone adds, pause/resume, and both removal commands signal the desktop through `remoteQueueActivity`. The Windows window then reads the authoritative `queue` through its shared refresh function. A receipt is shown only for a newly added torrent. Preserve the existing Android action names and file-deletion consent. Before changing this path, run the desktop handoff integration test and the rendered queue smoke check together.
