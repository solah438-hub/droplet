package com.eclipsevault.droplet.desktop;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class WindowsPairingFirewall {
    private static final String RULE_PREFIX = "Droplet.MobilePairing.";
    private final String setup;
    private final Path powershell;
    private final Path launcher;

    WindowsPairingFirewall() {
        this(ProcessHandle.current().info().command().map(Path::of).orElse(null));
    }

    private WindowsPairingFirewall(Path program) {
        String windows = System.getenv("SystemRoot");
        if (windows == null || program == null ||
            !program.getFileName().toString().matches("(?i)Droplet(?:Desktop| PC)\\.exe")) {
            powershell = null;
            setup = "";
            launcher = null;
            return;
        }
        powershell = Path.of(windows, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        launcher = program.toAbsolutePath().normalize();
        setup = setupFor(launcher);
    }

    private static String setupFor(Path launcher) {
        return setupFor(launcher, MobilePairing.PORT, "");
    }

    private static String setupFor(Path launcher, int port, String suffix) {
        var path = launcher.toString();
        var bytes = path.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        var name = RULE_PREFIX + java.util.HexFormat.of().formatHex(TransferEngine.digest("SHA-256", bytes), 0, 12) + suffix;
        String path64 = Base64.getEncoder().encodeToString(path.getBytes(StandardCharsets.UTF_8));
        return "$ErrorActionPreference='Stop'; $name='" + name + "'; $port=" + port + "; " +
            "$program=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('" + path64 + "')); ";
    }

    synchronized void allowInternet() throws IOException {
        allowRemote(false);
    }

    synchronized void allowTailnet() throws IOException {
        allowRemote(true);
    }

    private void allowRemote(boolean tailnet) throws IOException {
        if (powershell == null) throw new IOException("Install Droplet PC to enable its Windows firewall rule.");
        var suffix = tailnet ? ".Tailnet" : ".Internet";
        var scope = tailnet ? "-LocalAddress 100.64.0.0/10 -RemoteAddress 100.64.0.0/10 " : "";
        var title = tailnet ? "Droplet PC Tailscale access" : "Droplet PC internet access";
        var rule = """
            $existing = Get-NetFirewallRule -Name $name -ErrorAction SilentlyContinue
            if ($existing) {
                Enable-NetFirewallRule -Name $name
            } else {
                New-NetFirewallRule -Name $name -DisplayName '%s' -Group 'Droplet Desktop' -Program $program -Protocol TCP -LocalPort $port %s-Direction Inbound -Action Allow -Profile Any -EdgeTraversalPolicy Block | Out-Null
            }
            """.formatted(title, scope);
        var alternate = alternateLauncher();
        var elevated = "try { " + setupFor(launcher, MobilePairing.INTERNET_PORT, suffix) + rule
            + (alternate == null ? "" : setupFor(alternate, MobilePairing.INTERNET_PORT, suffix) + rule)
            + " exit 0 } catch { exit 1 }";
        run("$ErrorActionPreference='Stop'; $ps=Join-Path $PSHOME 'powershell.exe'; " +
            "$process=Start-Process -FilePath $ps -Verb RunAs -WindowStyle Hidden -Wait -PassThru " +
            "-ArgumentList '-NoProfile -NonInteractive -EncodedCommand " + encode(elevated) + "'; exit $process.ExitCode", 120);
    }

    private Path alternateLauncher() {
        if (launcher == null) return null;
        boolean modern = launcher.getFileName().toString().equalsIgnoreCase("Droplet PC.exe");
        Path alternate = launcher.resolveSibling(modern ? "DropletDesktop.exe" : "Droplet PC.exe");
        return Files.isRegularFile(alternate) ? alternate : null;
    }

    Path compatibleLauncher() {
        Path alternate = alternateLauncher();
        if (alternate == null || !"needsPermission".equals(status())) return null;
        return "allowed".equals(new WindowsPairingFirewall(alternate).status()) ? alternate : null;
    }

    String status() {
        if (powershell == null) return "unavailable";
        try {
            var output = run(setup + """
                $policy=New-Object -ComObject HNetCfg.FwPolicy2
                $profiles=$policy.CurrentProfileTypes
                $rules=@($policy.Rules | Where-Object {
                    $_.Enabled -and $_.Direction -eq 1 -and $_.ApplicationName -eq $program -and
                    ($_.Profiles -band $profiles) -and ($_.Protocol -eq 6 -or $_.Protocol -eq 256)
                })
                $blocked=@($rules | Where-Object { $_.Action -eq 0 -and
                    ($_.LocalPorts -eq '*' -or !$_.LocalPorts -or ($_.LocalPorts -split ',') -contains "$port")
                }).Count -gt 0
                if($blocked) { 'blocked'; exit }
                $own=@($rules | Where-Object { $_.Name -eq $name -and $_.Action -eq 1 -and
                    $_.Protocol -eq 6 -and $_.LocalPorts -eq "$port" -and $_.RemoteAddresses -eq 'LocalSubnet'
                }).Count -gt 0
                if($own) { 'allowed' } else { 'needsPermission' }
                """, 12);
            return switch (output) {
                case "blocked", "allowed", "needsPermission" -> output;
                default -> "unknown";
            };
        } catch (IOException ignored) {
            return "unknown";
        }
    }

    synchronized String allow() throws IOException {
        if (powershell == null) throw new IOException("Install Droplet for Windows to set up firewall access");
        if ("allowed".equals(status())) return "allowed";
        var addRule = """
            if(-not @($policy.Rules | Where-Object { $_.Name -eq $name -and $_.Enabled -and
                $_.Action -eq 1 -and $_.Direction -eq 1 -and $_.ApplicationName -eq $program -and
                $_.Protocol -eq 6 -and $_.LocalPorts -eq "$port" -and $_.RemoteAddresses -eq 'LocalSubnet' }).Count) {
                $rule=New-Object -ComObject HNetCfg.FWRule
                $rule.Name=$name
                $rule.Description='Allow Droplet Desktop pairing on the local subnet only.'
                $rule.Grouping='Droplet Desktop'
                $rule.ApplicationName=$program
                $rule.Protocol=6
                $rule.LocalPorts="$port"
                $rule.RemoteAddresses='LocalSubnet'
                $rule.Direction=1
                $rule.Action=1
                $rule.Profiles=7
                $rule.EdgeTraversal=$false
                $rule.Enabled=$true
                $policy.Rules.Add($rule)
            }
            """;
        Path alternate = alternateLauncher();
        var elevated = "$ErrorActionPreference='Stop'; try { $policy=New-Object -ComObject HNetCfg.FwPolicy2; " +
            setup + addRule + (alternate == null ? "" : setupFor(alternate) + addRule) + " exit 0 } catch { exit 1 }";
        run("$ErrorActionPreference='Stop'; $ps=Join-Path $PSHOME 'powershell.exe'; " +
            "$process=Start-Process -FilePath $ps -Verb RunAs -WindowStyle Hidden -Wait -PassThru " +
            "-ArgumentList '-NoProfile -NonInteractive -EncodedCommand " + encode(elevated) + "'; exit $process.ExitCode", 120);
        var state = status();
        if ("allowed".equals(state) || "blocked".equals(state)) return state;
        throw new IOException("Windows did not activate the pairing rule. Check Windows Firewall or ask your administrator.");
    }

    private String run(String script, int timeout) throws IOException {
        var process = new ProcessBuilder(powershell.toString(), "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
            "-EncodedCommand", encode(script)).redirectErrorStream(true).start();
        try {
            if (!process.waitFor(timeout, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("Windows Firewall did not respond");
            }
            if (process.exitValue() != 0) {
                throw new IOException("Windows Firewall access was declined or blocked by policy");
            }
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (InterruptedException interrupted) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Windows Firewall request was interrupted", interrupted);
        }
    }

    private static String encode(String script) {
        return Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
    }
}
