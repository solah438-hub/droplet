#Requires -RunAsAdministrator
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ProfilePath,
    [string]$ExecutablePath = (Join-Path ([Environment]::GetFolderPath('ProgramFiles')) 'DropletDesktop\Droplet PC.exe')
)
$ErrorActionPreference = 'Stop'
$service = 'DropletRemote'
$account = "NT SERVICE\$service"
$profile = (Get-Item -LiteralPath $ProfilePath).FullName
$exe = (Get-Item -LiteralPath $ExecutablePath).FullName
$programRoot = (Get-Item -LiteralPath ([Environment]::GetFolderPath('ProgramFiles'))).FullName.TrimEnd('\') + '\'
if (!$exe.StartsWith($programRoot, [StringComparison]::OrdinalIgnoreCase) -or
    [IO.Path]::GetFileName($exe) -ne 'Droplet PC.exe') {
    throw 'Install Droplet PC to Program Files with its machine installer.'
}
if ($profile -notmatch '\\AppData\\Local\\DropletDesktop$' -or !(Test-Path -LiteralPath (Join-Path $profile 'settings.json'))) {
    throw 'Select the existing DropletDesktop profile for the Windows account that owns the pairing.'
}
function Assert-ProtectedProgramPath([string]$path) {
    $item = Get-Item -LiteralPath $path
    if (($item.Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0) {
        throw "The service executable path contains a reparse point."
    }
    $acl = Get-Acl -LiteralPath $item.FullName
    $trusted = @('S-1-5-18', 'S-1-5-32-544', 'S-1-3-0', 'S-1-5-80-956008885-3418522649-1831038044-1853292631-2271478464')
    $writeMask = ([Security.AccessControl.FileSystemRights]::WriteData -bor
        [Security.AccessControl.FileSystemRights]::AppendData -bor
        [Security.AccessControl.FileSystemRights]::ChangePermissions -bor
        [Security.AccessControl.FileSystemRights]::TakeOwnership -bor
        [Security.AccessControl.FileSystemRights]::Delete)
    $owner = $acl.GetOwner([Security.Principal.SecurityIdentifier]).Value
    if ($owner -notin $trusted) { throw 'The service program path is owned by an untrusted account.' }
    foreach ($rule in $acl.GetAccessRules($true, $true, [Security.Principal.SecurityIdentifier])) {
        if ($rule.AccessControlType -eq 'Allow' -and ($rule.FileSystemRights -band $writeMask) -ne 0 -and
            $rule.IdentityReference.Value -notin $trusted) {
            throw 'The service program path is writable by an untrusted account.'
        }
    }
}
Assert-ProtectedProgramPath $exe
$directory = [IO.Path]::GetDirectoryName($exe)
while (($directory.TrimEnd('\') + '\').StartsWith($programRoot, [StringComparison]::OrdinalIgnoreCase)) {
    Assert-ProtectedProgramPath $directory
    $directory = [IO.Path]::GetDirectoryName($directory)
}
$profileEntry = Get-Item -LiteralPath $profile
if (($profileEntry.Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0) { throw 'The profile must be a local directory.' }
if (!(Test-Path -LiteralPath (Join-Path $profile 'relay.json'))) { throw 'Provision this PC on the relay first.' }
if (Get-Service -Name $service -ErrorAction SilentlyContinue) { throw 'The Droplet service is already registered.' }
# An exclusive profile lock avoids starting a second engine against the same queue.
$lockPath = Join-Path $profile 'instance.lock'
$lock = [IO.File]::Open($lockPath, 'OpenOrCreate', 'ReadWrite', 'None')
$marker = Join-Path $profile 'engine-service-enabled'
$created = $false
function Invoke-ServiceCommand([string[]]$Arguments) {
    $result = & sc.exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw ($result -join ' ') }
}
try {
    if (Test-Path -LiteralPath $marker) { throw 'Clear the previous service registration before retrying setup.' }
    $command = '"' + $exe + '" "--engine-service=' + $profile + '"'
    $installed = Invoke-CimMethod -ClassName Win32_Service -MethodName Create -Arguments @{
        Name=$service; DisplayName='Droplet Remote Access'; PathName=$command; ServiceType=[byte]16
        ErrorControl=[byte]1; StartMode='Automatic'; DesktopInteract=$false; StartName=$account; StartPassword=''
    }
    if ($installed.ReturnValue -ne 0) { throw "The Windows service could not be registered (code $($installed.ReturnValue))." }
    $created = $true
    Invoke-ServiceCommand @('config', $service, 'start=', 'delayed-auto')
    Invoke-ServiceCommand @('sidtype', $service, 'unrestricted')
    Invoke-ServiceCommand @('failure', $service, 'reset=', '86400', 'actions=', 'restart/5000/restart/15000/restart/30000')
    Invoke-ServiceCommand @('failureflag', $service, '1')
    $permission = $account + ':(OI)(CI)(M)'
    $null = & icacls.exe $profile /grant $permission
    if ($LASTEXITCODE -ne 0) { throw 'Could not grant service access to the Droplet profile.' }
    $homeDirectory = Split-Path (Split-Path (Split-Path $profile -Parent) -Parent) -Parent
    $standardDownloads = Join-Path (Join-Path $homeDirectory 'Downloads') 'Droplet'
    $settings = Get-Content -LiteralPath (Join-Path $profile 'settings.json') -Raw | ConvertFrom-Json
    if ($settings.downloadFolder -and
        [IO.Path]::GetFullPath($settings.downloadFolder).TrimEnd('\') -ieq $standardDownloads) {
        foreach ($folder in @($standardDownloads, (Split-Path $standardDownloads -Parent))) {
            if ((Test-Path -LiteralPath $folder) -and
                ((Get-Item -LiteralPath $folder).Attributes -band [IO.FileAttributes]::ReparsePoint) -ne 0) {
                throw 'Use a local download folder without a reparse point for Remote Access.'
            }
        }
        New-Item -ItemType Directory -Path $standardDownloads -Force | Out-Null
        $null = & icacls.exe $standardDownloads /grant $permission
        if ($LASTEXITCODE -ne 0) { throw 'Could not grant service access to the default download folder.' }
    }
    [IO.File]::WriteAllText($marker, 'version=1')
    $lock.Dispose()
    $lock = $null
    Start-Service -Name $service
    (Get-Service -Name $service).WaitForStatus('Running', [TimeSpan]::FromSeconds(45))
    'Droplet Remote Access is running.'
} catch {
    if ($created) {
        Stop-Service -Name $service -ErrorAction SilentlyContinue
        $null = & sc.exe delete $service
        if (Test-Path -LiteralPath $marker) { Remove-Item -LiteralPath $marker }
    }
    throw
} finally {
    if ($null -ne $lock) { $lock.Dispose() }
}
