// OpenGI.exe: starts the newest OpenGI that lies beside it. The first time it takes Java's runtime over from Qiu.
using System; using System.Diagnostics; using System.IO; using System.Text.RegularExpressions; using System.Windows.Forms;
static class Program {
    static void Copy(string from, string to) { Directory.CreateDirectory(to); foreach (string f in Directory.GetFiles(from)) File.Copy(f, Path.Combine(to, Path.GetFileName(f)), true); foreach (string d in Directory.GetDirectories(from)) Copy(d, Path.Combine(to, Path.GetFileName(d))); }
    [STAThread] static int Main() {
        string at = AppDomain.CurrentDomain.BaseDirectory.TrimEnd(new char[] { '\\' }), run = Path.Combine(at, "runtime"), java = Path.Combine(run, "bin\\javaw.exe"), old = Path.Combine(at, "..\\Qiu-PC\\Qiu\\runtime");
        try {
            if (!File.Exists(java)) { if (!File.Exists(Path.Combine(old, "bin\\javaw.exe"))) { MessageBox.Show("חסרה התיקייה runtime ליד OpenGI.exe", "OpenGI", MessageBoxButtons.OK, MessageBoxIcon.Warning, MessageBoxDefaultButton.Button1, MessageBoxOptions.RtlReading | MessageBoxOptions.RightAlign); return 1; } string half = run + ".part"; if (Directory.Exists(half)) Directory.Delete(half, true); Copy(old, half); if (Directory.Exists(run)) Directory.Delete(run, true); Directory.Move(half, run); }
            string jar = null; int best = -1; foreach (string f in Directory.GetFiles(at, "opengi-*.jar")) { Match m = Regex.Match(Path.GetFileName(f), "^opengi-(\\d+)\\.jar$"); if (m.Success && int.Parse(m.Groups[1].Value) > best) { best = int.Parse(m.Groups[1].Value); jar = Path.GetFileName(f); } }
            if (jar == null) { MessageBox.Show("חסר הקובץ opengi ליד OpenGI.exe", "OpenGI"); return 1; }
            ProcessStartInfo p = new ProcessStartInfo(java, "-XX:+IgnoreUnrecognizedVMOptions -Xmx480m -XX:+UseSerialGC -Dfile.encoding=UTF-8 -Dqiu.own=true -Dqiu.place=. -Dqiu.dir=. -jar " + jar); p.WorkingDirectory = at; p.UseShellExecute = false; Process.Start(p); return 0;
        } catch (Exception x) { MessageBox.Show(x.Message, "OpenGI"); return 1; }
    }
}
