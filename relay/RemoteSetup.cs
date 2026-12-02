using System;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Reflection;
using System.Security.Cryptography;
using System.ServiceProcess;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using System.Web.Script.Serialization;
using System.Windows.Forms;

internal sealed class RemoteSetup : Form
{
    private const string Origin = "https://droplet-relay-562aed74.roplet.workers.dev";
    private const string InstallerUrl = "https://github.com/solah438-hub/droplet/releases/download/remote-access-preview.1/Droplet-PC-remote-preview.exe";
    private const string InstallerHash = "41C3C1B0012E5AAE186ACEB48DCF0D91265D8FE8A88D658870E229C24FDCD8F5";
    private static readonly Regex CodePattern = new Regex(@"\A([a-f0-9]{32})\.([A-Za-z0-9_-]{43})\z");
    private readonly string profile = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "DropletDesktop");
    private readonly string program = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "DropletDesktop", "Droplet PC.exe");
    private readonly TextBox code = new TextBox { UseSystemPasswordChar = true, Width = 440 };
    private readonly Button start = new Button { Text = "Set up remote access", AutoSize = true };
    private readonly Label status = new Label { AutoSize = true, MaximumSize = new System.Drawing.Size(440, 0) };
    private bool running;

    [STAThread]
    private static int Main(string[] args)
    {
        if (args.Length == 1 && args[0] == "--self-test") {
            var code = new string('a', 32) + "." + new string('B', 43);
            var room = new JavaScriptSerializer().Deserialize<Enrollment>("{\"route\":\"test\"}");
            return CodePattern.IsMatch(code) && !CodePattern.IsMatch(code + "\n") &&
                IsCredential(new string('x', 43)) && !IsCredential("invalid") &&
                room.route == "test" && ServiceScript().Length > 0 ? 0 : 1;
        }
        ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12;
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        Application.Run(new RemoteSetup());
        return 0;
    }

    private RemoteSetup()
    {
        Text = "Droplet Remote Access Setup";
        Icon = System.Drawing.Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        ClientSize = new System.Drawing.Size(487, 245);
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;
        Font = new System.Drawing.Font("Segoe UI", 10);
        AutoScaleMode = AutoScaleMode.Dpi;
        var body = new FlowLayoutPanel { Dock = DockStyle.Fill, Padding = new Padding(16), FlowDirection = FlowDirection.TopDown, WrapContents = false };
        body.Controls.Add(new Label {
            Text = "Set up Droplet on this PC", AutoSize = true,
            Font = new System.Drawing.Font(Font.FontFamily, 15, System.Drawing.FontStyle.Bold)
        });
        body.Controls.Add(new Label {
            Text = "Run this as the Windows user who owns Droplet. Close Droplet from the system tray if it’s already open.",
            AutoSize = true, MaximumSize = new System.Drawing.Size(440, 0)
        });
        body.Controls.Add(new Label { Text = "One-time setup code", AutoSize = true });
        code.AccessibleName = "One-time setup code";
        code.MaxLength = 150;
        body.Controls.Add(code);
        body.Controls.Add(start);
        body.Controls.Add(status);
        Controls.Add(body);
        AcceptButton = start;
        if (File.Exists(Path.Combine(profile, "relay.json"))) code.Enabled = false;
        start.Click += RunSetup;
        FormClosing += (sender, e) => { if (running) e.Cancel = true; };
    }

    private async void RunSetup(object sender, EventArgs e)
    {
        var enrollment = CodePattern.Match(code.Text.Trim());
        bool provisioned = File.Exists(Path.Combine(profile, "relay.json"));
        if (!provisioned && !enrollment.Success) {
            status.Text = "Paste the one-time setup code to continue.";
            return;
        }
        running = true;
        start.Enabled = false;
        code.Enabled = false;
        try {
            await Task.Run(() => SetUp(enrollment));
            code.Clear();
            status.Text = "Startup before sign-in is enabled.";
            MessageBox.Show(this, "Pair or sync Droplet on Android while both devices are on the same network. Open Mobile pairing in Droplet PC to check the relay status.", Text);
            running = false;
            Close();
        } catch (Exception failure) {
            status.Text = failure.Message;
        } finally {
            running = false;
            if (!IsDisposed) {
                code.Enabled = !File.Exists(Path.Combine(profile, "relay.json"));
                start.Enabled = true;
            }
        }
    }

    private void SetUp(Match enrollment)
    {
        string relayFile = Path.Combine(profile, "relay.json");
        string marker = Path.Combine(profile, "engine-service-enabled");
        if (File.Exists(marker) && ServiceRunning()) {
            Report("Opening Droplet PC…");
            Process.Start(program);
            return;
        }
        if (!ProfileIsIdle()) throw new IOException("Quit Droplet PC from the system tray, then click Set up again.");
        if (!File.Exists(relayFile)) {
            Report("Checking the relay connection…");
            CheckRelay();
        }
        if (!HasPreview()) InstallPreview();
        if (!File.Exists(Path.Combine(profile, "settings.json"))) InitializeProfile();
        if (!ProfileIsIdle()) throw new IOException("Quit Droplet PC from the system tray, then click Set up again.");
        if (!File.Exists(relayFile)) {
            Report("Activating this PC’s remote access…");
            Enroll(enrollment, relayFile);
        }
        Report("Approve the Windows prompt to start the service…");
        var command = "$ErrorActionPreference='Stop'; try { " +
            "& ([ScriptBlock]::Create(" + Decode(ServiceScript()) + ")) -ProfilePath " +
            Decode(Encoding.UTF8.GetBytes(profile)) + " -ExecutablePath " + Decode(Encoding.UTF8.GetBytes(program)) +
            "; exit 0 } catch { Add-Type -AssemblyName System.Windows.Forms; " +
            "[void][Windows.Forms.MessageBox]::Show($_.Exception.Message,'Droplet Remote Access'); exit 1 }";
        var system = Path.Combine(Environment.SystemDirectory, @"WindowsPowerShell\v1.0\powershell.exe");
        int result = Run(system, "-NoProfile -NonInteractive -WindowStyle Hidden -EncodedCommand " +
            Convert.ToBase64String(Encoding.Unicode.GetBytes(command)), true);
        if (result != 0 || !ServiceRunning()) throw new IOException("Windows could not start the service. Your setup is saved. Resolve the Windows error and click Set up again.");
        Report("Opening Droplet PC…");
        Process.Start(program);
    }

    private void InstallPreview()
    {
        Report("Downloading and verifying the Windows preview…");
        string installer = Path.Combine(Path.GetTempPath(), "Droplet-" + Guid.NewGuid().ToString("N") + ".exe");
        try {
            using (var download = new SetupWebClient()) download.DownloadFile(InstallerUrl, installer);
            using (var input = File.OpenRead(installer))
            using (var sha = SHA256.Create()) {
                if (BitConverter.ToString(sha.ComputeHash(input)).Replace("-", "") != InstallerHash)
                    throw new IOException("The Windows installer failed its checksum check.");
            }
            Report("Complete the Droplet PC installation in the Windows installer…");
            int result = Run(installer, "", false);
            if (result != 0 || !HasPreview()) throw new IOException("Install the preview in the default Program Files location, then retry setup.");
        } finally {
            if (File.Exists(installer)) File.Delete(installer);
        }
    }

    private bool HasPreview()
    {
        string app = Path.Combine(Path.GetDirectoryName(program), "app");
        if (!File.Exists(program) || !Directory.Exists(app)) return false;
        foreach (string jar in Directory.EnumerateFiles(app, "desktop-*.jar")) {
            using (var archive = ZipFile.OpenRead(jar)) {
                if (archive.GetEntry("service/Install-RemoteService.ps1") != null) return true;
            }
        }
        return false;
    }

    private void InitializeProfile()
    {
        Report("Preparing your Windows user profile…");
        using (var process = Process.Start(program)) {
            var timeout = Stopwatch.StartNew();
            while (timeout.Elapsed < TimeSpan.FromSeconds(45) && !process.HasExited) {
                if (File.Exists(Path.Combine(profile, "settings.json")) && process.CloseMainWindow()) {
                    if (process.WaitForExit(15000) && ProfileIsIdle()) return;
                    break;
                }
                Thread.Sleep(350);
                process.Refresh();
            }
        }
        throw new IOException("The PC profile is still open or could not start. Quit Droplet PC from the tray and retry.");
    }

    private void CheckRelay()
    {
        try {
            using (var client = new SetupWebClient()) {
                var health = new JavaScriptSerializer().DeserializeObject(client.DownloadString(Origin + "/health")) as System.Collections.Generic.Dictionary<string, object>;
                if (health == null || !health.ContainsKey("service") || !object.Equals(health["service"], "droplet-relay"))
                    throw new IOException("The server returned an unexpected response.");
            }
        } catch (WebException) {
            throw new IOException("This PC cannot reach the Droplet relay over HTTPS. The setup code is still unused. Check this PC’s connection and retry.");
        }
    }

    private static void Enroll(Match enrollment, string file)
    {
        if (!enrollment.Success) throw new IOException("Paste the one-time setup code to continue.");
        string temporary = file + "." + Guid.NewGuid().ToString("N") + ".tmp";
        try {
            using (var output = new StreamWriter(new FileStream(temporary, FileMode.CreateNew), new UTF8Encoding(false)))
            using (var client = new SetupWebClient()) {
                client.Headers[HttpRequestHeader.Authorization] = "Bearer " + enrollment.Groups[2].Value;
                var json = new JavaScriptSerializer();
                Enrollment room;
                try {
                    room = json.Deserialize<Enrollment>(client.UploadString(Origin + "/v1/enrollments/" + enrollment.Groups[1].Value, "POST", ""));
                } catch (WebException error) {
                    var reply = error.Response as HttpWebResponse;
                    if (reply != null && reply.StatusCode == HttpStatusCode.Unauthorized)
                        throw new IOException("The setup code is invalid, expired, or already used.");
                    throw new IOException("The activation request failed. Retry once. If the code was consumed, request a new one.");
                }
                if (room == null || room.route != enrollment.Groups[1].Value ||
                    !IsCredential(room.host) || !IsCredential(room.phone))
                    throw new IOException("The relay returned invalid activation data.");
                room.origin = Origin;
                output.Write(json.Serialize(room));
            }
            File.Move(temporary, file);
        } finally {
            if (File.Exists(temporary)) File.Delete(temporary);
        }
    }

    private bool ProfileIsIdle()
    {
        string path = Path.Combine(profile, "instance.lock");
        if (!File.Exists(path)) return true;
        try {
            using (File.Open(path, FileMode.Open, FileAccess.ReadWrite, FileShare.None)) return true;
        } catch (IOException) { return false; }
    }

    private static bool ServiceRunning()
    {
        try {
            using (var service = new ServiceController("DropletRemote"))
                return service.Status == ServiceControllerStatus.Running;
        } catch (InvalidOperationException) { return false; }
    }

    private static int Run(string executable, string arguments, bool elevate)
    {
        var options = new ProcessStartInfo(executable, arguments) { UseShellExecute = true };
        if (elevate) {
            options.Verb = "runas";
            options.WindowStyle = ProcessWindowStyle.Hidden;
        }
        try {
            using (var process = Process.Start(options)) {
                process.WaitForExit();
                return process.ExitCode;
            }
        } catch (Win32Exception error) {
            if (error.NativeErrorCode == 1223) throw new IOException("The Windows prompt was canceled. Click Set up again when you’re ready.");
            throw;
        }
    }

    private static bool IsCredential(string value)
    {
        return value != null && Regex.IsMatch(value, @"\A[A-Za-z0-9_-]{43}\z");
    }

    private static byte[] ServiceScript()
    {
        using (var resource = Assembly.GetExecutingAssembly().GetManifestResourceStream("ServiceSetup"))
        using (var result = new MemoryStream()) {
            resource.CopyTo(result);
            return result.ToArray();
        }
    }

    private static string Decode(byte[] bytes)
    {
        return "[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('" +
            Convert.ToBase64String(bytes) + "'))";
    }

    private void Report(string message)
    {
        Invoke(new Action(() => status.Text = message));
    }

    private sealed class SetupWebClient : WebClient
    {
        protected override WebRequest GetWebRequest(Uri address)
        {
            var request = (HttpWebRequest)base.GetWebRequest(address);
            request.Timeout = address.Host == new Uri(Origin).Host ? 15000 : 180000;
            request.ReadWriteTimeout = request.Timeout;
            request.AllowAutoRedirect = address.Host != new Uri(Origin).Host;
            request.UserAgent = "DropletRemoteSetup/1";
            return request;
        }
    }

    private sealed class Enrollment
    {
        public Enrollment() {}
        public string origin { get; set; }
        public string route { get; set; }
        public string host { get; set; }
        public string phone { get; set; }
    }
}
