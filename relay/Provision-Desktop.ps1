[CmdletBinding()]
param(
    [Parameter(Mandatory)][uri]$RelayOrigin,
    [string]$ProfilePath = (Join-Path $env:LOCALAPPDATA 'DropletDesktop')
)
$ErrorActionPreference = 'Stop'
if ($RelayOrigin.Scheme -ne 'https' -or $RelayOrigin.AbsolutePath -ne '/' -or
    $RelayOrigin.Query -or $RelayOrigin.Fragment -or $RelayOrigin.UserInfo) {
    throw 'Use the HTTPS origin of the deployed Droplet Worker.'
}
$origin = $RelayOrigin.GetLeftPart([UriPartial]::Authority)
$root = (Get-Item -LiteralPath $ProfilePath).FullName
if (!(Test-Path -LiteralPath (Join-Path $root 'settings.json'))) { throw 'Open Droplet PC once to create its profile.' }
$file = Join-Path $root 'relay.json'
if (Test-Path -LiteralPath $file) { throw 'This PC already has relay credentials.' }
$secret = Read-Host 'Cloudflare Worker provisioning secret' -AsSecureString
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
try {
    $authorization = 'Bearer ' + [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
    $room = Invoke-RestMethod -Uri "$origin/v1/provision" -Method Post -Headers @{
        Authorization = $authorization
    } -MaximumRedirection 0 -TimeoutSec 25
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
    $authorization = $null
}
if ($room.route -cnotmatch '^[a-f0-9]{32}$' -or $room.host -cnotmatch '^[A-Za-z0-9_-]{43}$' -or
    $room.phone -cnotmatch '^[A-Za-z0-9_-]{43}$') { throw 'The relay returned invalid provisioning data.' }
$temp = Join-Path $root ('relay-' + [guid]::NewGuid().ToString('N') + '.tmp')
try {
    $settings = [ordered]@{origin=$origin; route=$room.route; host=$room.host; phone=$room.phone}
    [IO.File]::WriteAllText($temp, ($settings | ConvertTo-Json -Compress), [Text.UTF8Encoding]::new($false))
    [IO.File]::Move($temp, $file)
} finally {
    if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp }
}
'This PC has been provisioned. Open Mobile pairing in Droplet PC to check relay status.'
