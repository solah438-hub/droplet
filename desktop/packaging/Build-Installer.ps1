[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Msi,
    [Parameter(Mandatory)][string]$Output,
    [Parameter(Mandatory)][string]$Version,
    [Parameter(Mandatory)][ValidateSet('true','false')][string]$Machine
)
$ErrorActionPreference = 'Stop'
$csc = Join-Path $env:SystemRoot 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$msiPath = (Get-Item -LiteralPath $Msi).FullName
$outputPath = [IO.Path]::GetFullPath($Output)
$outputDirectory = [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($outputPath))
$icon = Join-Path $PSScriptRoot 'droplet.ico'
$source = Join-Path $PSScriptRoot 'DropletInstaller.cs'
$manifest = Join-Path $PSScriptRoot 'DropletInstaller.manifest'
$metadata = Join-Path $outputDirectory.FullName 'InstallerVersion.cs'
if ($Version -notmatch '^\d{1,5}\.\d{1,5}\.\d{1,5}$') { throw 'Invalid Droplet PC installer version.' }
try {
    @"
using System.Reflection;
[assembly: AssemblyTitle("Droplet PC Setup")]
[assembly: AssemblyProduct("Droplet PC")]
[assembly: AssemblyVersion("$Version.0")]
[assembly: AssemblyFileVersion("$Version.0")]
"@ | Set-Content -LiteralPath $metadata -Encoding UTF8
    $compilerOptions = @('/nologo','/target:winexe','/platform:x64','/optimize+',"/win32manifest:$manifest","/win32icon:$icon",
        '/reference:System.Windows.Forms.dll','/reference:System.Drawing.dll','/reference:System.ServiceProcess.dll',
        '/reference:System.Web.Extensions.dll',"/resource:$msiPath,DropletPayload","/out:$outputPath")
    if ($Machine -eq 'true') { $compilerOptions += '/define:MACHINE' }
    & $csc @compilerOptions $source $metadata
    if ($LASTEXITCODE -ne 0) { throw 'Could not compile the Droplet PC installer.' }
} finally {
    if (Test-Path -LiteralPath $metadata) { Remove-Item -LiteralPath $metadata }
}
