# Reach Droplet PC over the internet

Use Droplet for Android 1.11.11 or later and Droplet PC 1.11.11 or later. On Windows, use the machine installer if you want Droplet to start when the PC boots before anyone signs in. Keep your existing Droplet data when upgrading.

Quit Droplet PC before opening the installer. The themed installer pauses a running **Droplet Remote Access** service during the upgrade and restarts it afterward. Choose **Start after Update** if you want the window to reopen. If the service was already stopped, open Droplet PC and use **Start Windows service** if prompted.

## Pair on Wi-Fi

1. Connect the phone and PC to the same network. On Windows, open **Mobile pairing** and choose the adapter that connects the PC to that network.
2. If prompted, allow Droplet through Windows Firewall. Choose **Show new QR**, then go to **Settings → Desktop handoff → Scan desktop QR** on Android. Select **Zoom** in Droplet PC if you want a larger code.
3. Confirm the PC appears under **Paired devices** on the phone. If you already paired this PC and local access still works, use the existing pairing.

## Option A. Connect directly

Choose **Use router or public IPv6** in Droplet PC and approve the Windows prompt.

- For public IPv4, forward TCP **46328** on your router to this PC on the same port. Reserve the PC’s LAN address in the router. Use `https://your-public-address:46328/` on Android. If the public address changes, use a dynamic DNS hostname or enter the new address.
- For global IPv6, allow inbound TCP **46328** to this PC on the router. Copy the matching bracketed HTTPS address shown in Droplet PC. The phone’s network needs a working route to that IPv6 address.

If your ISP uses carrier-grade NAT or your router cannot accept inbound connections, use Option B. [Carrier-grade NAT address range](https://www.rfc-editor.org/info/rfc6598/)

## Option B. Run Tailscale on Windows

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
