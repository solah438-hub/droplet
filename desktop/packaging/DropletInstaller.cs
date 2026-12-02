using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Reflection;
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
    private readonly Button apply;
    private readonly CheckBox startAfter;
    private readonly ProgressBar progress;
    private bool working;
    private bool completed;

    internal SetupWindow(bool updating)
    {
        Text = "Droplet PC " + (updating ? "Update" : "Setup");
        Icon = System.Drawing.Icon.ExtractAssociatedIcon(typeof(SetupWindow).Assembly.Location) ?? SystemIcons.Application;
        FormBorderStyle = FormBorderStyle.FixedDialog;
        StartPosition = FormStartPosition.CenterScreen;
        MinimizeBox = false;
        MaximizeBox = false;
        AutoScaleMode = AutoScaleMode.Dpi;
        ClientSize = new Size(524, 348);
        Font = new Font("Segoe UI", 10);
        bool light;
        Color accent = ReadAccent(out light);
        Color surface = light ? Color.FromArgb(248, 251, 255) : Color.FromArgb(17, 28, 43);
        Color foreground = light ? Color.FromArgb(16, 37, 54) : Color.FromArgb(238, 245, 255);
        Color secondary = light ? Color.FromArgb(60, 86, 110) : Color.FromArgb(169, 185, 204);
        BackColor = surface;
        ForeColor = foreground;

        var header = new Banner(accent, surface, light) { Bounds = new Rectangle(0, 0, 524, 124) };
        var image = new PictureBox { Bounds = new Rectangle(24, 28, 52, 52), SizeMode = PictureBoxSizeMode.CenterImage,
            Image = new Icon(Icon, 44, 44).ToBitmap(), BackColor = Color.Transparent };
        var title = new Label { Text = "Droplet PC", Font = new Font("Segoe UI Semibold", 25),
            Bounds = new Rectangle(88, 23, 395, 45), BackColor = Color.Transparent };
        var version = Assembly.GetExecutingAssembly().GetName().Version.ToString(3);
        var subtitle = new Label { Text = (updating ? "Update" : "Windows setup") + "  ·  " + version,
            Bounds = new Rectangle(90, 73, 395, 24), ForeColor = secondary, BackColor = Color.Transparent };
        header.Controls.AddRange(new Control[] { image, title, subtitle });
        status = new Label { Bounds = new Rectangle(24, 149, 476, 58), ForeColor = secondary,
            Text = updating ? "Update Droplet PC and keep your transfers, settings, and paired devices." :
                "Install Droplet PC for torrent transfers and phone pairing on this computer." };
        startAfter = new CheckBox { Bounds = new Rectangle(22, 220, 469, 28), Checked = true,
            Text = updating ? "Start after Update" : "Start after Install" };
        progress = new ProgressBar { Bounds = new Rectangle(24, 253, 476, 5), Style = ProgressBarStyle.Marquee,
            MarqueeAnimationSpeed = 30, Visible = false };
        apply = new Button { Bounds = new Rectangle(366, 277, 134, 45), Text = updating ? "Update" : "Install",
            FlatStyle = FlatStyle.Flat, BackColor = accent, ForeColor = light ? Color.White : Color.FromArgb(8, 32, 44),
            Font = new Font("Segoe UI Semibold", 10), UseVisualStyleBackColor = false };
        apply.FlatAppearance.BorderSize = 0;
        apply.Click += RunSetup;
        AcceptButton = apply;
        Controls.AddRange(new Control[] { header, status, startAfter, progress, apply });
        FormClosing += delegate(object sender, FormClosingEventArgs args) { args.Cancel = working; };
    }

    private async void RunSetup(object sender, EventArgs args)
    {
        if (completed) { Close(); return; }
        if (DropletInstaller.ClientOpen())
        {
            status.Text = "Quit Droplet PC from its system tray menu, then try again.";
            return;
        }
        working = true;
        apply.Enabled = false;
        startAfter.Enabled = false;
        progress.Visible = true;
        status.Text = "Applying the Windows Installer package. Approve the Windows prompt if it appears.";
        try
        {
            int code = await Task.Run(() =>
            {
                var info = new ProcessStartInfo(Application.ExecutablePath, "--apply");
                info.UseShellExecute = true;
                if (DropletInstaller.Machine) info.Verb = "runas";
                using (var setup = Process.Start(info)) { setup.WaitForExit(); return setup.ExitCode; }
            });
            if (code == 0 || code == 3010 || code == 4001)
            {
                completed = true;
                apply.Text = "Done";
                status.Text = code == 3010 ? "Installation completed. Restart Windows to finish." :
                    code == 4001 ? "Installation completed. Start Droplet Remote Access in Windows Services if needed." :
                    "Droplet PC is ready.";
                if (code != 3010 && startAfter.Checked)
                {
                    try { Process.Start(new ProcessStartInfo(DropletInstaller.AppPath) { UseShellExecute = true }); }
                    catch (Exception) { status.Text += " Open Droplet PC from Start."; }
                }
            }
            else status.Text = code == 32 ? "Quit Droplet PC from its system tray menu, then try again." :
                "Windows Installer did not finish (code " + code + "). Try again.";
        }
        catch (System.ComponentModel.Win32Exception error)
        {
            status.Text = error.NativeErrorCode == 1223 ? "Setup was paused. Select " + apply.Text + " and approve the Windows prompt to continue." :
                "Windows could not open the installer. " + error.Message;
        }
        catch (Exception error)
        {
            status.Text = "Setup could not finish. " + error.Message;
        }
        finally
        {
            working = false;
            apply.Enabled = true;
            startAfter.Enabled = !completed;
            progress.Visible = false;
        }
    }

    private static Color ReadAccent(out bool light)
    {
        light = false;
        var dusk = Color.FromArgb(247, 205, 222);
        try
        {
            string text = File.ReadAllText(Path.Combine(DropletInstaller.Profile, "settings.json"));
            var settings = new JavaScriptSerializer().Deserialize<Dictionary<string, object>>(text);
            object theme, scene, living;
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

    private sealed class Banner : Panel
    {
        private readonly Color accent;
        private readonly Color surface;
        private readonly bool light;
        internal Banner(Color accent, Color surface, bool light)
        {
            this.accent = accent;
            this.surface = surface;
            this.light = light;
            DoubleBuffered = true;
        }
        protected override void OnPaintBackground(PaintEventArgs e)
        {
            var raised = light ? Color.FromArgb(230, 238, 248) : Color.FromArgb(36, 34, 61);
            using (var gradient = new LinearGradientBrush(ClientRectangle, raised, surface, 12f))
                e.Graphics.FillRectangle(gradient, ClientRectangle);
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            using (var brush = new SolidBrush(Color.FromArgb(25, accent)))
            {
                e.Graphics.FillEllipse(brush, 354, -84, 260, 236);
                e.Graphics.FillEllipse(brush, 424, -46, 184, 172);
            }
            using (var border = new Pen(Color.FromArgb(70, accent)))
                e.Graphics.DrawLine(border, 0, Height - 1, Width, Height - 1);
        }
    }
}
