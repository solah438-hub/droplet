# Embedded Tailscale

Build from this directory with Go 1.27.5, one target at a time. On Windows PowerShell run

```powershell
go test .
go build -ldflags="-s -w" -o out/DropletTailnet.exe .
$env:GOOS="android"
$env:GOARCH="arm64"
$env:CGO_ENABLED="0"
go build -ldflags="-s -w" -o out/android/arm64-v8a/libdropletnode.so .
```

The Android binary runs from the extracted native library directory as a child process. Kotlin supplies network changes and a socket factory for pinned requests. The private capability on the local bridge is regenerated each launch. Only IPv4 tailnet destinations on port 46328 are permitted. No VPN service, exit node or torrent routing is enabled.

Windows bundles the executable beside the application jar. The engine exposes only the authenticated jobs resource on a random loopback port. The helper forwards TCP from the tailnet, leaving TLS verification and token checks in Droplet. Node state is kept in each app profile. Never distribute a state file or sign-in URL.
