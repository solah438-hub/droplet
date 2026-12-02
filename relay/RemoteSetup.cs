using System;
using System.ComponentModel;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Reflection;
using System.Runtime.InteropServices;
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
    private const string Origin = "https://droplet-pc-relay-562aed74.pages.dev";
    private const string LegacyOrigin = "https://droplet-relay-562aed74.roplet.workers.dev";
    private const string InstallerUrl = "https://github.com/solah438-hub/droplet/releases/download/remote-access-preview.1/Droplet-PC-remote-preview.exe";
    private const string InstallerHash = "41C3C1B0012E5AAE186ACEB48DCF0D91265D8FE8A88D658870E229C24FDCD8F5";
    private static readonly Regex CodePattern = new Regex(@"\A([a-f0-9]{32})\.([A-Za-z0-9_-]{43})\z");
    private readonly string profile = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "DropletDesktop");
    private readonly string program = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "DropletDesktop", "Droplet PC.exe");
    private static readonly Color Canvas = Color.FromArgb(25, 27, 47);
    private static readonly Color Surface = Color.FromArgb(34, 37, 62);
    private static readonly Color Outline = Color.FromArgb(61, 66, 98);
    private static readonly Color Foreground = Color.FromArgb(242, 242, 255);
    private static readonly Color Muted = Color.FromArgb(189, 197, 223);
    private static readonly Color Accent = Color.FromArgb(202, 207, 255);
    private static readonly Color Failure = Color.FromArgb(255, 177, 188);
    private readonly TextBox code = new TextBox { UseSystemPasswordChar = true, Dock = DockStyle.Fill };
    private readonly Button start = new Button { Text = "Set up remote access", AutoSize = true };
    private readonly Label status = new Label { AutoSize = true, Dock = DockStyle.Fill, Visible = false };
    private readonly SetupStep[] steps = {
        new SetupStep("Relay connection", "Check secure access from this PC."),
        new SetupStep("Droplet PC", "Verify or install the Windows preview."),
        new SetupStep("PC activation", "Redeem your code or reuse this PC’s existing pairing."),
        new SetupStep("Startup before sign-in", "Ask Windows for approval and check the service.")
    };
    private int activeStep = -1;
    private bool running;
    private bool completed;

    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(IntPtr window, int attribute, ref int value, int size);

    protected override void OnHandleCreated(EventArgs e)
    {
        base.OnHandleCreated(e);
        int enabled = 1;
        DwmSetWindowAttribute(Handle, 20, ref enabled, sizeof(int));
    }

    [STAThread]
    private static int Main(string[] args)
    {
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        if (args.Length > 0 && args[0] == "--self-test") {
            var code = new string('a', 32) + "." + new string('B', 43);
            var room = new JavaScriptSerializer().Deserialize<Enrollment>("{\"route\":\"test\"}");
            using (var preview = new RemoteSetup()) {
                preview.CreateControl();
                preview.PerformLayout();
                if (preview.steps.Length != 4 || preview.steps[3].Height == 0) return 1;
                if (args.Length == 2) {
                    preview.Show();
                    Application.DoEvents();
                    using (var image = new Bitmap(preview.Width, preview.Height)) {
                        preview.DrawToBitmap(image, new Rectangle(Point.Empty, image.Size));
                        image.Save(args[1], System.Drawing.Imaging.ImageFormat.Png);
                    }
                }
            }
            return CodePattern.IsMatch(code) && !CodePattern.IsMatch(code + "\n") &&
                IsCredential(new string('x', 43)) && !IsCredential("invalid") &&
                room.route == "test" && ServiceScript().Length > 0 ? 0 : 1;
        }
        ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12;
        Application.Run(new RemoteSetup());
        return 0;
    }

    private RemoteSetup()
    {
        Text = "Droplet Remote Access Setup";
        Icon = System.Drawing.Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        ClientSize = new Size(550, 620);
        MinimumSize = new Size(515, 590);
        MaximizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;
        Font = new Font("Segoe UI", 10);
        BackColor = Canvas;
        ForeColor = Foreground;
        AutoScaleMode = AutoScaleMode.Dpi;
        var scroll = new Panel { Dock = DockStyle.Fill, AutoScroll = true };
        var body = new TableLayoutPanel { Dock = DockStyle.Top, ColumnCount = 1, AutoSize = true, Padding = new Padding(24, 20, 24, 20) };
        body.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
        var brand = new FlowLayoutPanel { Dock = DockStyle.Fill, AutoSize = true, WrapContents = false, Margin = new Padding(0, 0, 0, 4) };
        brand.Controls.Add(new PictureBox { Image = Icon.ToBitmap(), Size = new Size(30, 30), SizeMode = PictureBoxSizeMode.Zoom, Margin = new Padding(0, 0, 9, 0) });
        brand.Controls.Add(new Label { Text = "DROPLET PC", ForeColor = Accent, AutoSize = true, Font = new Font(Font, FontStyle.Bold), Margin = new Padding(0, 6, 0, 0) });
        body.Controls.Add(brand);
        body.Controls.Add(new Label { Text = "Remote access setup", AutoSize = true, Font = new Font(Font.FontFamily, 23, FontStyle.Bold), Margin = new Padding(0) });
        body.Controls.Add(new Label { Text = "Set up this Windows account so your phone can reach Droplet when you’re away.", Dock = DockStyle.Fill, AutoSize = true, ForeColor = Muted, Margin = new Padding(0, 3, 0, 13) });
        var codeLabel = new Label { Text = "One-time setup code", AutoSize = true, Margin = new Padding(0, 0, 0, 4) };
        body.Controls.Add(codeLabel);
        code.AccessibleName = "One-time setup code";
        code.MaxLength = 150;
        code.BackColor = Surface;
        code.ForeColor = Foreground;
        code.BorderStyle = BorderStyle.FixedSingle;
        code.Margin = new Padding(0, 0, 0, 6);
        body.Controls.Add(code);
        var hint = new Label { Text = "Quit Droplet from its tray menu if it’s already running.", AutoSize = true, Dock = DockStyle.Fill, ForeColor = Muted, Margin = new Padding(0, 0, 0, 12) };
        body.Controls.Add(hint);
        for (int i = 0; i < steps.Length; i++) {
            steps[i].Number.Text = (i + 1).ToString("00");
            body.Controls.Add(steps[i]);
        }
        status.ForeColor = Muted;
        status.Margin = new Padding(0, 6, 0, 0);
        body.Controls.Add(status);
        start.FlatStyle = FlatStyle.Flat;
        start.FlatAppearance.BorderColor = Accent;
        start.BackColor = Accent;
        start.ForeColor = Canvas;
        start.Font = new Font(Font, FontStyle.Bold);
        start.Padding = new Padding(11, 5, 11, 5);
        start.Margin = new Padding(0, 12, 0, 0);
        body.Controls.Add(start);
        scroll.Controls.Add(body);
        Controls.Add(scroll);
        AcceptButton = start;
        if (File.Exists(Path.Combine(profile, "relay.json"))) {
            code.Visible = false;
            codeLabel.Text = "Existing PC setup found";
            hint.Text = "Your saved room and paired devices will be reused.";
        }
        start.Click += RunSetup;
        FormClosing += (sender, e) => { if (running) e.Cancel = true; };
    }

    private async void RunSetup(object sender, EventArgs e)
    {
        if (completed) { Close(); return; }
        var enrollment = CodePattern.Match(code.Text.Trim());
        bool provisioned = File.Exists(Path.Combine(profile, "relay.json"));
        if (!provisioned && !enrollment.Success) {
            status.Text = "Paste the one-time setup code to continue.";
            status.ForeColor = Failure;
            status.Visible = true;
            code.Focus();
            return;
        }
        running = true;
        activeStep = -1;
        foreach (var step in steps) step.Reset();
        status.Text = "";
        status.Visible = false;
        status.ForeColor = Muted;
        start.Enabled = false;
        code.Enabled = false;
        try {
            await Task.Run(() => SetUp(enrollment));
            code.Clear();
            steps[activeStep].SetState("Done", Accent);
            completed = true;
            status.Text = "Next, open Desktop handoff on Android while both devices are on Wi-Fi and tap Test remote access.";
            status.Visible = true;
            start.Text = "Close setup";
        } catch (Exception failure) {
            if (activeStep >= 0) steps[activeStep].SetState("Needs attention", Failure);
            status.ForeColor = Failure;
            status.Text = failure.Message;
            status.Visible = true;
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
        BeginStep(0, "Checking the secure relay address…");
        bool alreadyRunning = File.Exists(marker) && ServiceRunning();
        if (File.Exists(relayFile)) MigrateHostedRelay(relayFile);
        else CheckRelay();
        Report("The relay check is complete.");
        BeginStep(1, "Checking the Windows installation and this account’s profile…");
        if (!alreadyRunning) {
            if (!ProfileIsIdle()) throw new IOException("Quit Droplet PC from the system tray, then click Set up again.");
            if (!HasPreview()) InstallPreview();
            if (!File.Exists(Path.Combine(profile, "settings.json"))) InitializeProfile();
            if (!ProfileIsIdle()) throw new IOException("Quit Droplet PC from the system tray, then click Set up again.");
        }
        Report("Droplet PC and the Windows account profile are ready.");
        BeginStep(2, "Checking this PC’s saved activation…");
        if (!File.Exists(relayFile)) {
            Report("Activating this PC’s remote access…");
            Enroll(enrollment, relayFile);
            Report("Activation saved to this Windows account.");
        } else {
            Report("Saved activation and paired devices are ready to reuse.");
        }
        BeginStep(3, "Checking the Windows background service…");
        if (!alreadyRunning) {
            Report("Waiting for Windows administrator approval and service startup…");
            StartServiceForProfile();
        }
        Report("The Windows service is running. Opening Droplet PC…");
        Process.Start(program);
    }

    private void StartServiceForProfile()
    {
        var command = "$ErrorActionPreference='Stop'; try { " +
            "& ([ScriptBlock]::Create(" + Decode(ServiceScript()) + ")) -ProfilePath " +
            Decode(Encoding.UTF8.GetBytes(profile)) + " -ExecutablePath " + Decode(Encoding.UTF8.GetBytes(program)) +
            "; exit 0 } catch { Add-Type -AssemblyName System.Windows.Forms; " +
            "[void][Windows.Forms.MessageBox]::Show($_.Exception.Message,'Droplet Remote Access'); exit 1 }";
        var system = Path.Combine(Environment.SystemDirectory, @"WindowsPowerShell\v1.0\powershell.exe");
        int result = Run(system, "-NoProfile -NonInteractive -WindowStyle Hidden -EncodedCommand " +
            Convert.ToBase64String(Encoding.Unicode.GetBytes(command)), true);
        if (result != 0 || !ServiceRunning()) throw new IOException("Windows could not start the service. Your setup is saved. Resolve the Windows error and click Set up again.");
    }

    private void MigrateHostedRelay(string file)
    {
        var json = new JavaScriptSerializer();
        var room = json.Deserialize<Enrollment>(File.ReadAllText(file));
        if (room == null || room.origin == null || !IsCredential(room.host) || !IsCredential(room.phone) ||
            room.route == null || !Regex.IsMatch(room.route, @"\A[a-f0-9]{32}\z"))
            throw new IOException("Droplet found a saved relay configuration but couldn’t read it. Ask the relay operator to check the setup.");
        string savedOrigin = room.origin.TrimEnd('/');
        if (savedOrigin == Origin) { CheckRelay(); return; }
        if (savedOrigin != LegacyOrigin) return;
        Report("Switching this PC to the new relay address…");
        CheckRelay();
        room.origin = Origin;
        string temporary = file + "." + Guid.NewGuid().ToString("N") + ".tmp";
        try {
            using (var output = new StreamWriter(new FileStream(temporary, FileMode.CreateNew), new UTF8Encoding(false))) {
                output.Write(json.Serialize(room));
            }
            File.Replace(temporary, file, null);
        } finally {
            if (File.Exists(temporary)) File.Delete(temporary);
        }
    }

    private void InstallPreview()
    {
        Report("Downloading and verifying the Windows preview…");
        string installer = Path.Combine(Path.GetTempPath(), "Droplet-" + Guid.NewGuid().ToString("N") + ".exe");
        try {
            using (var download = new SetupWebClient()) {
                int lastBucket = -1;
                download.DownloadProgressChanged += (sender, e) => {
                    int bucket = e.ProgressPercentage / 5;
                    if (bucket <= Volatile.Read(ref lastBucket)) return;
                    Interlocked.Exchange(ref lastBucket, bucket);
                    Report("Downloading the Windows preview · " + e.ProgressPercentage + "%");
                };
                download.DownloadFileTaskAsync(new Uri(InstallerUrl), installer).GetAwaiter().GetResult();
            }
            using (var input = File.OpenRead(installer))
            using (var sha = SHA256.Create()) {
                Report("Checking the installer’s SHA-256 checksum…");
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
        Invoke(new Action(() => steps[activeStep].Detail.Text = message));
    }

    private void BeginStep(int index, string message)
    {
        Invoke(new Action(() => {
            if (activeStep >= 0) steps[activeStep].SetState("Done", Accent);
            activeStep = index;
            steps[index].Detail.Text = message;
            steps[index].SetState("In progress", Accent);
        }));
    }

    private sealed class SetupStep : TableLayoutPanel
    {
        internal readonly Label Number = new Label { Dock = DockStyle.Fill, TextAlign = ContentAlignment.MiddleCenter, ForeColor = Accent, BackColor = Surface };
        internal readonly Label Detail = new Label { Dock = DockStyle.Fill, AutoSize = true, ForeColor = Muted, BackColor = Surface };
        private readonly Label state = new Label { AutoSize = true, Anchor = AnchorStyles.Top | AnchorStyles.Right, BackColor = Surface };
        private readonly string pending;
        private Color border = Outline;

        internal SetupStep(string title, string pending)
        {
            this.pending = pending;
            DoubleBuffered = true;
            Dock = DockStyle.Fill;
            AutoSize = true;
            ColumnCount = 3;
            RowCount = 2;
            Margin = new Padding(0, 0, 0, 7);
            Padding = new Padding(7, 7, 10, 7);
            ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 41));
            ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
            Controls.Add(Number, 0, 0);
            SetRowSpan(Number, 2);
            Controls.Add(new Label { Text = title, AutoSize = true, Font = new Font("Segoe UI Semibold", 10), ForeColor = Foreground, BackColor = Surface }, 1, 0);
            Controls.Add(state, 2, 0);
            Controls.Add(Detail, 1, 1);
            SetColumnSpan(Detail, 2);
            Reset();
        }

        internal void Reset()
        {
            Detail.Text = pending;
            SetState("Waiting", Muted);
        }

        internal void SetState(string value, Color color)
        {
            state.Text = value;
            state.ForeColor = color;
            border = value == "In progress" || value == "Needs attention" ? color : Outline;
            Invalidate();
        }

        protected override void OnPaintBackground(PaintEventArgs e)
        {
            base.OnPaintBackground(e);
            if (Width < 22 || Height < 22) return;
            int radius = 18;
            using (var shape = new GraphicsPath())
            using (var fill = new SolidBrush(Surface))
            using (var outline = new Pen(border)) {
                shape.AddArc(0, 0, radius, radius, 180, 90);
                shape.AddArc(Width - radius - 1, 0, radius, radius, 270, 90);
                shape.AddArc(Width - radius - 1, Height - radius - 1, radius, radius, 0, 90);
                shape.AddArc(0, Height - radius - 1, radius, radius, 90, 90);
                shape.CloseFigure();
                e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
                e.Graphics.FillPath(fill, shape);
                e.Graphics.DrawPath(outline, shape);
            }
        }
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
