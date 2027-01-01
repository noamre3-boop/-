// A window of Windows itself for Qiu, without a browser around it.  window.exe <address> <width> <height> <folder for its data> <icon or ->
using System; using System.Diagnostics; using System.Drawing; using System.IO; using System.Reflection; using System.Runtime.InteropServices; using System.Windows.Forms; using Microsoft.Web.WebView2.Core; using Microsoft.Web.WebView2.WinForms;
static class Program {
    [DllImport("dwmapi.dll")] static extern int DwmSetWindowAttribute(IntPtr h, int a, ref int v, int n);
    [DllImport("user32.dll")] static extern bool SetProcessDPIAware();
    [STAThread] static int Main(string[] a) {
        try { SetProcessDPIAware(); } catch (Exception) { } Application.EnableVisualStyles(); Application.SetCompatibleTextRenderingDefault(false);
        try { if (string.IsNullOrEmpty(CoreWebView2Environment.GetAvailableBrowserVersionString())) return 3; } catch (Exception) { return 3; }
        Window w = new Window(a[0], int.Parse(a[1]), int.Parse(a[2]), a[3], a.Length > 4 ? a[4] : "-", a.Length > 5 && a[5] == "bare"); Application.Run(w); return w.Code;
    }
    class Window : Form {
        public int Code; readonly WebView2 view = new WebView2(); readonly string address, data;
        readonly bool bare;
        [StructLayout(LayoutKind.Sequential)] struct Box { public int Left, Top, Right, Bottom; } [DllImport("user32.dll")] static extern int GetSystemMetrics(int i);
        /* the strip that Windows draws on top is taken away; its edges, its shadow and its snapping stay */
        protected override void WndProc(ref Message m) {
            if (bare && m.Msg == 0x83 && m.WParam != IntPtr.Zero && FormBorderStyle != FormBorderStyle.None) { Box was = (Box)Marshal.PtrToStructure(m.LParam, typeof(Box)); base.WndProc(ref m); Box now = (Box)Marshal.PtrToStructure(m.LParam, typeof(Box)); now.Top = was.Top + (WindowState == FormWindowState.Maximized ? GetSystemMetrics(33) + GetSystemMetrics(92) : 0); Marshal.StructureToPtr(now, m.LParam, false); m.Result = IntPtr.Zero; return; }
            base.WndProc(ref m);
        }
        void Said(object o, CoreWebView2WebMessageReceivedEventArgs e) { string t; try { t = e.TryGetWebMessageAsString(); } catch (Exception) { return; } if (t == "min") WindowState = FormWindowState.Minimized; else if (t == "max") WindowState = WindowState == FormWindowState.Maximized ? FormWindowState.Normal : FormWindowState.Maximized; else if (t == "close") Close(); }
        public Window(string address, int w, int h, string data, string icon, bool bare) {
            this.bare = bare;
            this.address = address; this.data = data; Text = Path.GetFileNameWithoutExtension(Application.ExecutablePath); BackColor = Color.Black; StartPosition = FormStartPosition.CenterScreen; Rectangle s = Screen.PrimaryScreen.WorkingArea; float k = DeviceDpi / 96f; ClientSize = new Size(Math.Min((int)(w * k), s.Width - 40), Math.Min((int)(h * k), s.Height - 60)); MinimumSize = new Size(480, 420);
            try { if (File.Exists(icon)) Icon = new Icon(icon); } catch (Exception) { } view.Dock = DockStyle.Fill; view.DefaultBackgroundColor = Color.Black; Controls.Add(view); Load += Start; Resize += Rest;
        }
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); int on = 1; try { DwmSetWindowAttribute(Handle, 20, ref on, 4); } catch (Exception) { } }
        async void Start(object o, EventArgs e) {
            try {
                CoreWebView2EnvironmentOptions p = new CoreWebView2EnvironmentOptions("--disable-background-networking --disable-component-update --disable-extensions --disable-sync --disable-backgrounding-occluded-windows --disable-renderer-backgrounding --disable-background-timer-throttling --disable-features=CalculateNativeWinOcclusion,Translate,OptimizationHints,MediaRouter,msSmartScreenProtection,SpareRendererForSitePerProcess --autoplay-policy=no-user-gesture-required");
                CoreWebView2Environment env = await CoreWebView2Environment.CreateAsync(null, data, p); await view.EnsureCoreWebView2Async(env); CoreWebView2 c = view.CoreWebView2; c.Settings.AreDevToolsEnabled = false; c.Settings.IsStatusBarEnabled = false; c.Settings.IsGeneralAutofillEnabled = false; c.Settings.IsPasswordAutosaveEnabled = false; if (bare) { c.Settings.IsNonClientRegionSupportEnabled = true; c.WebMessageReceived += Said; }
                c.DocumentTitleChanged += delegate { Text = string.IsNullOrEmpty(c.DocumentTitle) ? Path.GetFileNameWithoutExtension(Application.ExecutablePath) : c.DocumentTitle; }; string home = new Uri(address).GetLeftPart(UriPartial.Authority);
                c.NewWindowRequested += delegate(object q, CoreWebView2NewWindowRequestedEventArgs n) { n.Handled = true; Out(n.Uri); };
                c.NavigationStarting += delegate(object q, CoreWebView2NavigationStartingEventArgs n) { if (!n.Uri.StartsWith(home + "/") && !n.Uri.StartsWith("blob:") && n.Uri != "about:blank") { n.Cancel = true; if (n.IsUserInitiated) Out(n.Uri); } };
                c.ContainsFullScreenElementChanged += delegate { bool f = c.ContainsFullScreenElement; WindowState = FormWindowState.Normal; FormBorderStyle = f ? FormBorderStyle.None : FormBorderStyle.Sizable; WindowState = f ? FormWindowState.Maximized : FormWindowState.Normal; };
                c.ProcessFailed += delegate(object q, CoreWebView2ProcessFailedEventArgs n) { if (n.ProcessFailedKind == CoreWebView2ProcessFailedKind.RenderProcessExited) c.Reload(); };
                c.Navigate(address);
            } catch (Exception x) { Console.Error.WriteLine(x.Message); Code = 4; Close(); }
        }
        static void Out(string u) { if (u.StartsWith("http://") || u.StartsWith("https://")) try { Process.Start(u); } catch (Exception) { } }
        /* out of sight it gives its memory back */
        void Rest(object o, EventArgs e) { try { if (view.CoreWebView2 != null) view.CoreWebView2.MemoryUsageTargetLevel = WindowState == FormWindowState.Minimized ? CoreWebView2MemoryUsageTargetLevel.Low : CoreWebView2MemoryUsageTargetLevel.Normal; } catch (Exception) { } }
    }
}
