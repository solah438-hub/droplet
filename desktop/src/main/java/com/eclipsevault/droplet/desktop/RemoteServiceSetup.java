package com.eclipsevault.droplet.desktop;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

final class RemoteServiceSetup {
    private RemoteServiceSetup() {}

    static void launch(Path profile) throws IOException {
        if (!Files.isRegularFile(profile.resolve("relay.json"))) throw new IOException("This PC is waiting for relay provisioning.");
        String program = System.getProperty("jpackage.app-path", "");
        String windows = System.getenv("SystemRoot"), programs = System.getenv("ProgramFiles");
        if (windows == null || programs == null || program.isBlank() ||
            !Path.of(program).normalize().toAbsolutePath().startsWith(Path.of(programs).normalize().toAbsolutePath())) {
            throw new IOException("Install Droplet PC in Program Files before enabling Remote Access.");
        }
        byte[] script;
        try (var input = RemoteServiceSetup.class.getResourceAsStream("/service/Install-RemoteService.ps1")) {
            if (input == null) throw new IOException("The Windows service setup is missing.");
            script = input.readAllBytes();
        }
        var elevated = """
            $ErrorActionPreference='Stop'
            try {
                $app=Get-Process -Id %d -ErrorAction SilentlyContinue
                if($null -ne $app -and !$app.WaitForExit(30000)) { throw 'Droplet PC is still running.' }
                $installer=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('%s'))
                $profile=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('%s'))
                $program=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('%s'))
                & ([ScriptBlock]::Create($installer)) -ProfilePath $profile -ExecutablePath $program
                exit 0
            } catch {
                Add-Type -AssemblyName System.Windows.Forms
                [void][Windows.Forms.MessageBox]::Show($_.Exception.Message, 'Droplet Remote Access')
                exit 1
            }
            """.formatted(ProcessHandle.current().pid(), Base64.getEncoder().encodeToString(script),
                encode(profile.toAbsolutePath().toString(), StandardCharsets.UTF_8), encode(program, StandardCharsets.UTF_8));
        String wrapper = "Start-Process -FilePath (Join-Path $PSHOME 'powershell.exe') -Verb RunAs -WindowStyle Hidden " +
            "-ArgumentList '-NoProfile -NonInteractive -EncodedCommand " + encode(elevated, StandardCharsets.UTF_16LE) + "'";
        Path powershell = Path.of(windows, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        new ProcessBuilder(powershell.toString(), "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
            "-Command", wrapper).start();
    }

    private static String encode(String value, java.nio.charset.Charset encoding) {
        return Base64.getEncoder().encodeToString(value.getBytes(encoding));
    }
}
