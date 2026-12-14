using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Security.AccessControl;
using System.Security.Principal;
using System.ServiceProcess;
using System.Threading.Tasks;
using System.Web.Script.Serialization;
using System.Windows.Forms;

internal static class DropletInstaller
{
#if MACHINE
    internal static readonly bool Machine = true;
#else
    internal static readonly bool Machine = false;
#endif
    private const string ServiceName = "DropletRemote";
    internal static readonly string Profile = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "DropletDesktop");
    internal static readonly string InstallFolder = Machine
        ? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "DropletDesktop")
        : Profile;
    internal static readonly string AppPath = Path.Combine(InstallFolder, "Droplet PC.exe");
    internal static readonly string LegacyPath = Path.Combine(InstallFolder, "DropletDesktop.exe");

    [STAThread]
    private static int Main(string[] args)
    {
        if (args.Length == 1 && args[0] == "--apply")
        {
            if (Machine && !new WindowsPrincipal(WindowsIdentity.GetCurrent()).IsInRole(WindowsBuiltInRole.Administrator))
                return 5;
            return Apply();
        }
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        Application.Run(new SetupWindow(File.Exists(AppPath) || File.Exists(LegacyPath)));
        return 0;
    }

    internal static bool ClientOpen()
    {
        int session = Process.GetCurrentProcess().SessionId;
        foreach (string name in new[] { "Droplet PC", "DropletDesktop" })
        {
            foreach (Process process in Process.GetProcessesByName(name))
            using (process)
            {
                try
                {
                    if (process.SessionId == session && !process.HasExited)
                    {
                        string path = process.MainModule.FileName;
                        if (String.Equals(path, AppPath, StringComparison.OrdinalIgnoreCase) ||
                            String.Equals(path, LegacyPath, StringComparison.OrdinalIgnoreCase))
                            return true;
                    }
                }
                catch (InvalidOperationException) { }
                catch (System.ComponentModel.Win32Exception) { }
            }
        }
        return false;
    }

    private static ServiceController InstalledService()
    {
        var service = new ServiceController(ServiceName);
        try { var status = service.Status; return service; }
        catch (InvalidOperationException) { service.Dispose(); return null; }
    }

    private static DirectoryInfo PrivateScratch()
    {
        string root = Machine ? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows), "Temp") : Path.GetTempPath();
        string path = Path.Combine(root, "DropletSetup-" + Guid.NewGuid().ToString("N"));
        if (!Machine) return Directory.CreateDirectory(path);
        var security = new DirectorySecurity();
        security.SetAccessRuleProtection(true, false);
        var admins = new SecurityIdentifier(WellKnownSidType.BuiltinAdministratorsSid, null);
        var system = new SecurityIdentifier(WellKnownSidType.LocalSystemSid, null);
        security.SetOwner(admins);
        foreach (var sid in new[] { admins, system })
            security.AddAccessRule(new FileSystemAccessRule(sid, FileSystemRights.FullControl,
                InheritanceFlags.ContainerInherit | InheritanceFlags.ObjectInherit, PropagationFlags.None, AccessControlType.Allow));
        return Directory.CreateDirectory(path, security);
    }

    private static int Apply()
    {
        if (ClientOpen()) return 32;
        DirectoryInfo scratch = null;
        string msi = null;
        ServiceController service = null;
        bool restart = false;
        int result = 1603;
        try
        {
            scratch = PrivateScratch();
            msi = Path.Combine(scratch.FullName, "Droplet PC.msi");
            using (var payload = Assembly.GetExecutingAssembly().GetManifestResourceStream("DropletPayload"))
            using (var output = new FileStream(msi, FileMode.CreateNew, FileAccess.Write, FileShare.None))
                payload.CopyTo(output);
            if (Machine) service = InstalledService();
            if (service != null && service.Status != ServiceControllerStatus.Stopped)
            {
                var timeout = TimeSpan.FromSeconds(45);
                if (service.Status == ServiceControllerStatus.StartPending)
                    service.WaitForStatus(ServiceControllerStatus.Running, timeout);
                restart = service.Status != ServiceControllerStatus.StopPending;
                if (restart) service.Stop();
                service.WaitForStatus(ServiceControllerStatus.Stopped, timeout);
            }
            var info = new ProcessStartInfo(Path.Combine(Environment.SystemDirectory, "msiexec.exe"),
                "/i \"" + msi + "\" /qn /norestart");
            info.UseShellExecute = false;
            info.CreateNoWindow = true;
            using (var installer = Process.Start(info))
            {
                installer.WaitForExit();
                result = installer.ExitCode;
            }
        }
        catch (Exception ex) { Debug.WriteLine(ex); }
        finally
        {
            if (restart && service != null)
            {
                try
                {
                    service.Refresh();
                    if (service.Status == ServiceControllerStatus.Stopped) service.Start();
                    service.WaitForStatus(ServiceControllerStatus.Running, TimeSpan.FromSeconds(45));
                }
                catch (Exception ex) { Debug.WriteLine(ex); if (result == 0) result = 4001; }
            }
            if (service != null) service.Dispose();
            try
            {
                if (msi != null) File.Delete(msi);
                if (scratch != null) scratch.Delete();
            }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
        }
        return result;
    }
}

internal sealed class SetupWindow : Form
{
    private readonly Label status;
    private readonly Label phase;
    private readonly Button apply;
    private readonly Button cancel;
    private readonly CheckBox startAfter;
    private readonly SetupProgress progress;
    private readonly LivingBackdrop backdrop;
    private readonly bool darkCaption;
    private readonly Color frameSurface;
    private readonly Color frameText;
    private readonly Color frameAccent;
    private readonly string operation;
    private bool working;
    private bool completed;

    internal SetupWindow(bool updating)
    {
        operation = updating ? "Update" : "Install";
        Text = "Droplet PC " + (updating ? "Update" : "Setup");
        Icon = System.Drawing.Icon.ExtractAssociatedIcon(typeof(SetupWindow).Assembly.Location) ?? SystemIcons.Application;
        FormBorderStyle = FormBorderStyle.FixedDialog;
        StartPosition = FormStartPosition.CenterScreen;
        MinimizeBox = false;
        MaximizeBox = false;
        AutoScaleMode = AutoScaleMode.Dpi;
        ClientSize = new Size(548, 412);
        Font = new Font("Segoe UI", 10);
        bool light;
        bool motion;
        Color accent = ReadAccent(out light, out motion);
        bool highContrast = SystemInformation.HighContrast;
        darkCaption = !light && !highContrast;
        Color surface = highContrast ? SystemColors.Window : Blend(
            light ? Color.FromArgb(249, 249, 253) : Color.FromArgb(17, 19, 29), accent, .045f);
        Color panel = highContrast ? SystemColors.Window : Blend(surface, accent, .08f);
        Color foreground = highContrast ? SystemColors.WindowText : light ? Color.FromArgb(22, 27, 42) : Color.FromArgb(245, 241, 253);
        Color secondary = highContrast ? SystemColors.WindowText : light ? Color.FromArgb(72, 78, 97) : Color.FromArgb(194, 188, 209);
        Color onAccent = highContrast ? SystemColors.HighlightText : light ? Color.White : Color.FromArgb(22, 25, 40);
        if (highContrast) accent = SystemColors.Highlight;
        frameSurface = panel;
        frameText = foreground;
        frameAccent = accent;
        BackColor = surface;
        ForeColor = foreground;

        backdrop = new LivingBackdrop(accent, surface, highContrast, motion) { Dock = DockStyle.Fill };
        var image = new PictureBox { Bounds = new Rectangle(26, 32, 54, 54), SizeMode = PictureBoxSizeMode.CenterImage,
            BackColor = Color.Transparent };
        using (var appIcon = new Icon(Icon, 48, 48)) image.Image = appIcon.ToBitmap();
        var title = new Label { Text = updating ? "Update Droplet PC" : "Install Droplet PC",
            Font = new Font("Segoe UI Semibold", 24), Bounds = new Rectangle(92, 27, 428, 47),
            ForeColor = foreground, BackColor = Color.Transparent };
        var version = Assembly.GetExecutingAssembly().GetName().Version.ToString(3);
        var subtitle = new Label { Text = "Version " + version,
            Bounds = new Rectangle(95, 79, 240, 25), ForeColor = secondary, BackColor = Color.Transparent };
        var details = new Panel { Bounds = new Rectangle(24, 146, 500, 126), BackColor = panel };
        phase = new Label { Bounds = new Rectangle(15, 13, 470, 25), ForeColor = foreground,
            Font = new Font("Segoe UI Semibold", 11), Text = "Ready to " + operation.ToLowerInvariant() };
        status = new Label { Bounds = new Rectangle(15, 44, 470, 48), ForeColor = secondary,
            Text = updating ? "Your transfers, settings, and paired phones will be kept." :
                "Manage torrent transfers and connect them to Droplet on your phone." };
        progress = new SetupProgress(accent, Blend(panel, foreground, .18f), motion && !highContrast) {
            Bounds = new Rectangle(17, 104, 466, 7) };
        details.Controls.AddRange(new Control[] { phase, status, progress });
        startAfter = new CheckBox { Bounds = new Rectangle(27, 288, 490, 31), Checked = true,
            Text = updating ? "Start after Update" : "Start after Install", ForeColor = foreground, BackColor = Color.Transparent };
        cancel = ActionButton("Cancel", panel, foreground, new Rectangle(244, 345, 128, 43));
        cancel.DialogResult = DialogResult.Cancel;
        apply = ActionButton(operation, accent, onAccent, new Rectangle(384, 345, 140, 43));
        apply.Click += RunSetup;
        AcceptButton = apply;
        CancelButton = cancel;
        backdrop.Controls.AddRange(new Control[] { image, title, subtitle, details, startAfter, cancel, apply });
        Controls.Add(backdrop);
        Activated += delegate { backdrop.SetActive(true); ApplyFrame(true); };
        Deactivate += delegate { backdrop.SetActive(false); ApplyFrame(false); };
        FormClosing += delegate(object sender, FormClosingEventArgs args) { args.Cancel = working; };
    }

    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(IntPtr window, int attribute, ref int value, int size);
    private const int ImmersiveDarkMode = 20;
    private const int BorderColor = 34;
    private const int CaptionColor = 35;
    private const int CaptionTextColor = 36;

    protected override void OnHandleCreated(EventArgs e)
    {
        base.OnHandleCreated(e);
        ApplyFrame(false);
    }

    private void ApplyFrame(bool active)
    {
        if (!IsHandleCreated || SystemInformation.HighContrast) return;
        int dark = darkCaption ? 1 : 0;
        try
        {
            if (DwmSetWindowAttribute(Handle, ImmersiveDarkMode, ref dark, sizeof(int)) != 0)
                DwmSetWindowAttribute(Handle, 19, ref dark, sizeof(int));
            SetFrameColor(CaptionColor, frameSurface);
            SetFrameColor(CaptionTextColor, frameText);
            SetFrameColor(BorderColor, Blend(frameSurface, frameAccent, active ? .55f : .26f));
        }
        catch (DllNotFoundException) { }
        catch (EntryPointNotFoundException) { }
    }

    private void SetFrameColor(int attribute, Color color)
    {
        int value = ColorTranslator.ToWin32(color);
        DwmSetWindowAttribute(Handle, attribute, ref value, sizeof(int));
    }

    private static Button ActionButton(string label, Color background, Color foreground, Rectangle bounds)
    {
        var button = new Button { Text = label, Bounds = bounds, FlatStyle = FlatStyle.Flat,
            BackColor = background, ForeColor = foreground, UseVisualStyleBackColor = false,
            Font = new Font("Segoe UI Semibold", 10), TextAlign = ContentAlignment.MiddleCenter };
        button.FlatAppearance.BorderSize = 0;
        button.FlatAppearance.MouseOverBackColor = Blend(background, foreground, .13f);
        button.FlatAppearance.MouseDownBackColor = Blend(background, foreground, .2f);
        return button;
    }

    private async void RunSetup(object sender, EventArgs args)
    {
        if (completed) { Close(); return; }
        if (DropletInstaller.ClientOpen())
        {
            phase.Text = "Droplet PC is still open";
            status.Text = "Quit Droplet PC from its system tray menu, then try again.";
            return;
        }
        working = true;
        apply.Enabled = false;
        cancel.Enabled = false;
        startAfter.Enabled = false;
        progress.SetState(true, false);
        phase.Text = DropletInstaller.Machine ? "Waiting for Windows approval" : "Starting " + operation.ToLowerInvariant();
        status.Text = "Keep this window open while setup runs.";
        try
        {
            int code = await Task.Run(() =>
            {
                var info = new ProcessStartInfo(Application.ExecutablePath, "--apply");
                info.UseShellExecute = true;
                if (DropletInstaller.Machine) info.Verb = "runas";
                using (var setup = Process.Start(info))
                {
                    BeginInvoke((Action)delegate {
                        if (!working) return;
                        phase.Text = operation == "Update" ? "Updating Droplet PC" : "Installing Droplet PC";
                        status.Text = "Windows is applying the package. Droplet will reopen if you selected that option.";
                    });
                    setup.WaitForExit();
                    return setup.ExitCode;
                }
            });
            if (code == 0 || code == 3010 || code == 4001)
            {
                completed = true;
                phase.Text = code == 3010 ? "Restart required" : operation + " complete";
                apply.Text = "Done";
                cancel.Visible = false;
                status.Text = code == 3010 ? "Installation completed. Restart Windows to finish." :
                    code == 4001 ? "Installation completed. Start Droplet Remote Access in Windows Services if needed." :
                    "Droplet PC is ready.";
                if (code != 3010 && startAfter.Checked)
                {
                    try { Process.Start(new ProcessStartInfo(DropletInstaller.AppPath) { UseShellExecute = true }); }
                    catch (Exception) { status.Text += " Open Droplet PC from Start."; }
                }
            }
            else
            {
                phase.Text = operation + " interrupted";
                status.Text = code == 32 ? "Quit Droplet PC from its system tray menu, then try again." :
                    "Windows Installer did not finish (code " + code + "). Try again.";
            }
        }
        catch (System.ComponentModel.Win32Exception error)
        {
            phase.Text = operation + " paused";
            status.Text = error.NativeErrorCode == 1223 ? "Setup was paused. Select " + apply.Text + " and approve the Windows prompt to continue." :
                "Windows could not open the installer. " + error.Message;
        }
        catch (Exception error)
        {
            phase.Text = operation + " interrupted";
            status.Text = "Setup could not finish. " + error.Message;
        }
        finally
        {
            working = false;
            apply.Enabled = true;
            cancel.Enabled = !completed;
            startAfter.Enabled = !completed;
            progress.SetState(false, completed);
        }
    }

    private static Color Blend(Color first, Color second, float fraction)
    {
        return Color.FromArgb(
            (int)(first.R + (second.R - first.R) * fraction),
            (int)(first.G + (second.G - first.G) * fraction),
            (int)(first.B + (second.B - first.B) * fraction));
    }

    private static Color ReadAccent(out bool light, out bool motion)
    {
        light = false;
        motion = SystemInformation.IsMenuAnimationEnabled;
        var dusk = Color.FromArgb(247, 205, 222);
        try
        {
            string text = File.ReadAllText(Path.Combine(DropletInstaller.Profile, "settings.json"));
            var settings = new JavaScriptSerializer().Deserialize<Dictionary<string, object>>(text);
            object theme, scene, living;
            object savedMotion;
            if (settings.TryGetValue("motion", out savedMotion) && Object.Equals(savedMotion, false)) motion = false;
            settings.TryGetValue("theme", out theme);
            light = (theme as string) == "Light" || (theme as string) == "System" &&
                (int)Microsoft.Win32.Registry.GetValue(@"HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize",
                    "AppsUseLightTheme", 0) == 1;
            var standard = light ? Color.FromArgb(0, 103, 137) : Color.FromArgb(158, 232, 253);
            if (settings.TryGetValue("livingTheme", out living) && Object.Equals(living, false)) return standard;
            settings.TryGetValue("livingScene", out scene);
            switch (scene as string)
            {
                case "Tide": return standard;
                case "Ember Bloom": return light ? Color.FromArgb(140, 73, 47) : Color.FromArgb(255, 210, 180);
                case "Aurora": return light ? standard : Color.FromArgb(163, 240, 203);
                case "Polar Glass": return light ? Color.FromArgb(23, 93, 124) : Color.FromArgb(185, 236, 253);
                case "Solar Eclipse": return light ? Color.FromArgb(93, 79, 139) : Color.FromArgb(246, 219, 163);
                default: return light ? Color.FromArgb(128, 59, 104) : dusk;
            }
        }
        catch (Exception) { light = false; return dusk; }
    }

    private sealed class LivingBackdrop : Panel
    {
        private readonly Color accent;
        private readonly Color surface;
        private readonly bool highContrast;
        private readonly Timer timer;
        private int frame;

        internal LivingBackdrop(Color accent, Color surface, bool highContrast, bool motion)
        {
            this.accent = accent;
            this.surface = surface;
            this.highContrast = highContrast;
            DoubleBuffered = true;
            if (motion && !highContrast)
            {
                timer = new Timer { Interval = 40 };
                timer.Tick += delegate
                {
                    frame = (frame + 1) % 250;
                    Invalidate();
                    foreach (Control child in Controls)
                        if (child.BackColor == Color.Transparent) child.Invalidate();
                };
            }
        }

        internal void SetActive(bool active)
        {
            if (timer != null) timer.Enabled = active;
        }

        protected override void OnPaintBackground(PaintEventArgs e)
        {
            if (ClientSize.Width <= 0 || ClientSize.Height <= 0) return;
            var raised = highContrast ? surface : Blend(surface, accent, .16f);
            using (var gradient = new LinearGradientBrush(ClientRectangle, raised, surface, 62f))
                e.Graphics.FillRectangle(gradient, ClientRectangle);
            if (highContrast) return;
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            float wave = (float)Math.Sin(frame * Math.PI / 125);
            float width = ClientSize.Width;
            float height = ClientSize.Height;
            for (int i = 0; i < 6; i++)
            {
                float step = height * .055f * i;
                using (var line = new Pen(Color.FromArgb(34 - i * 4, accent), 2))
                    e.Graphics.DrawBezier(line, -width * .1f, height * .92f + step,
                        width * (.49f + wave * .12f), height * (-.25f + wave * .10f) + step,
                        width * (.65f - wave * .1f), height * (.78f - wave * .14f) + step,
                        width * 1.10f, -height * .19f + step);
            }
        }

        protected override void Dispose(bool disposing)
        {
            if (disposing && timer != null) timer.Dispose();
            base.Dispose(disposing);
        }
    }

    private sealed class SetupProgress : Control
    {
        private readonly Color accent;
        private readonly Color track;
        private readonly Timer timer;
        private int frame;
        private bool working;
        private bool complete;

        internal SetupProgress(Color accent, Color track, bool motion)
        {
            this.accent = accent;
            this.track = track;
            AccessibleName = "Installation progress";
            AccessibleRole = AccessibleRole.ProgressBar;
            SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer, true);
            if (motion)
            {
                timer = new Timer { Interval = 32 };
                timer.Tick += delegate { frame = (frame + 1) % 50; Invalidate(); };
            }
        }

        internal void SetState(bool installing, bool completed)
        {
            working = installing;
            complete = completed;
            if (timer != null) timer.Enabled = working;
            AccessibleDescription = complete ? "Complete" : working ? "In progress" : "Ready";
            Invalidate();
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            using (var background = new SolidBrush(track)) e.Graphics.FillRectangle(background, ClientRectangle);
            if (!working && !complete) return;
            var segment = Width * .31f;
            float start = complete ? 0 : timer == null ? (Width - segment) / 2f : (Width + segment) * frame / 49f - segment;
            using (var fill = new SolidBrush(accent))
                e.Graphics.FillRectangle(fill, start, 0, complete ? Width : segment, Height);
        }

        protected override void Dispose(bool disposing)
        {
            if (disposing && timer != null) timer.Dispose();
            base.Dispose(disposing);
        }
    }
}
