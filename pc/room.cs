// Runs one command line in a closed room of Windows (an AppContainer): it sees and changes only its own folder, and may use the internet.
// room.exe <folder> <seconds> <output file> <command in base64>
using System; using System.ComponentModel; using System.IO; using System.Runtime.InteropServices; using System.Security.AccessControl; using System.Security.Principal; using System.Text;
static class Room {
    [StructLayout(LayoutKind.Sequential)] struct Cap { public IntPtr Sid; public uint Attributes; }
    [StructLayout(LayoutKind.Sequential)] struct Caps { public IntPtr Container; public IntPtr List; public uint Count; public uint Reserved; }
    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] struct Start { public int cb; public string a, desktop, title; public int x, y, w, h, cx, cy, fill, flags; public short show, r2; public IntPtr r3, input, output, error; }
    [StructLayout(LayoutKind.Sequential)] struct StartEx { public Start s; public IntPtr list; }
    [StructLayout(LayoutKind.Sequential)] struct Proc { public IntPtr process, thread; public int pid, tid; }
    [StructLayout(LayoutKind.Sequential)] struct Sec { public int n; public IntPtr d; public int inherit; }
    [StructLayout(LayoutKind.Sequential)] struct Basic { public long a, b; public uint flags; public UIntPtr min, max; public uint count; public UIntPtr affinity; public uint priority, sched; }
    [StructLayout(LayoutKind.Sequential)] struct Io { public ulong a, b, c, d, e, f; }
    [StructLayout(LayoutKind.Sequential)] struct Limits { public Basic b; public Io io; public UIntPtr process, job, peakP, peakJ; }
    [DllImport("userenv.dll", CharSet = CharSet.Unicode)] static extern int CreateAppContainerProfile(string n, string d, string t, IntPtr caps, uint count, out IntPtr sid);
    [DllImport("userenv.dll", CharSet = CharSet.Unicode)] static extern int DeriveAppContainerSidFromAppContainerName(string n, out IntPtr sid);
    [DllImport("advapi32.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern bool ConvertStringSidToSid(string s, out IntPtr sid);
    [DllImport("kernel32.dll", SetLastError = true)] static extern bool InitializeProcThreadAttributeList(IntPtr l, int n, int f, ref IntPtr size);
    [DllImport("kernel32.dll", SetLastError = true)] static extern bool UpdateProcThreadAttribute(IntPtr l, uint f, IntPtr a, IntPtr v, IntPtr size, IntPtr p, IntPtr r);
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern bool CreateProcess(string app, StringBuilder line, IntPtr p, IntPtr t, bool inherit, uint flags, IntPtr env, string dir, ref StartEx s, out Proc o);
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern IntPtr CreateFile(string n, uint access, uint share, ref Sec s, uint how, uint flags, IntPtr t);
    [DllImport("kernel32.dll", SetLastError = true)] static extern IntPtr CreateJobObject(IntPtr a, string n);
    [DllImport("kernel32.dll", SetLastError = true)] static extern bool SetInformationJobObject(IntPtr j, int c, ref Limits l, int n);
    [DllImport("kernel32.dll", SetLastError = true)] static extern bool AssignProcessToJobObject(IntPtr j, IntPtr p);
    [DllImport("kernel32.dll")] static extern bool TerminateJobObject(IntPtr j, uint c);
    [DllImport("kernel32.dll")] static extern bool TerminateProcess(IntPtr p, uint c);
    [DllImport("kernel32.dll")] static extern uint ResumeThread(IntPtr t);
    [DllImport("kernel32.dll")] static extern uint WaitForSingleObject(IntPtr h, uint ms);
    [DllImport("kernel32.dll")] static extern bool GetExitCodeProcess(IntPtr p, out uint c);
    static void Must(bool ok, string what) { if (!ok) throw new Win32Exception(Marshal.GetLastWin32Error(), what + ": " + new Win32Exception(Marshal.GetLastWin32Error()).Message); }
    static int Main(string[] a) {
        try { return Run(Path.GetFullPath(a[0]), int.Parse(a[1]), Path.GetFullPath(a[2]), Encoding.UTF8.GetString(Convert.FromBase64String(a[3]))); } catch (Exception e) { Console.Error.WriteLine("ROOM " + e.Message); return 9009; }
    }
    static int Run(string dir, int seconds, string log, string command) {
        IntPtr sid; if (CreateAppContainerProfile("Qiu.Room", "Qiu", "The closed room of Qiu", IntPtr.Zero, 0, out sid) != 0) { int h = DeriveAppContainerSidFromAppContainerName("Qiu.Room", out sid); if (h != 0) Marshal.ThrowExceptionForHR(h); }
        DirectoryInfo d = Directory.CreateDirectory(dir); Directory.CreateDirectory(Path.Combine(dir, "temp")); SecurityIdentifier who = new SecurityIdentifier(sid); DirectorySecurity ds = d.GetAccessControl(AccessControlSections.Access); bool has = false;
        foreach (FileSystemAccessRule r in ds.GetAccessRules(true, false, typeof(SecurityIdentifier))) if (r.IdentityReference.Equals(who)) has = true;
        if (!has) { ds.AddAccessRule(new FileSystemAccessRule(who, FileSystemRights.Modify, InheritanceFlags.ContainerInherit | InheritanceFlags.ObjectInherit, PropagationFlags.None, AccessControlType.Allow)); d.SetAccessControl(ds); }
        IntPtr net; Must(ConvertStringSidToSid("S-1-15-3-1", out net), "capability"); Cap c = new Cap { Sid = net, Attributes = 4 }; IntPtr cp = Marshal.AllocHGlobal(Marshal.SizeOf(typeof(Cap))); Marshal.StructureToPtr(c, cp, false);
        Caps cs = new Caps { Container = sid, List = cp, Count = 1 }; IntPtr csp = Marshal.AllocHGlobal(Marshal.SizeOf(typeof(Caps))); Marshal.StructureToPtr(cs, csp, false);
        Sec s = new Sec { inherit = 1 }; s.n = Marshal.SizeOf(typeof(Sec)); IntPtr f = CreateFile(log, 0x40000000, 3, ref s, 2, 0x80, IntPtr.Zero); Must(f != new IntPtr(-1), "output"); IntPtr nul = CreateFile("NUL", 0x80000000, 3, ref s, 3, 0, IntPtr.Zero);
        IntPtr size = IntPtr.Zero; InitializeProcThreadAttributeList(IntPtr.Zero, 2, 0, ref size); IntPtr list = Marshal.AllocHGlobal(size); Must(InitializeProcThreadAttributeList(list, 2, 0, ref size), "list");
        Must(UpdateProcThreadAttribute(list, 0, new IntPtr(0x20009), csp, new IntPtr(Marshal.SizeOf(typeof(Caps))), IntPtr.Zero, IntPtr.Zero), "container");
        IntPtr hs = Marshal.AllocHGlobal(IntPtr.Size * 2); Marshal.WriteIntPtr(hs, f); Marshal.WriteIntPtr(hs, IntPtr.Size, nul); Must(UpdateProcThreadAttribute(list, 0, new IntPtr(0x20002), hs, new IntPtr(IntPtr.Size * 2), IntPtr.Zero, IntPtr.Zero), "handles");
        string root = Environment.GetEnvironmentVariable("SystemRoot"), py = Path.Combine(dir, "python"); string[] env = { "ComSpec=" + root + "\\System32\\cmd.exe", "APPDATA=" + dir + "\\temp", "LOCALAPPDATA=" + Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData) /* Windows wants it here, and puts the room's own folder in its place */, "HOME=" + dir, "PATH=" + dir + "\\bin;" + py + ";" + py + "\\Scripts;" + root + "\\System32;" + root + ";" + root + "\\System32\\WindowsPowerShell\\v1.0", "PATHEXT=.COM;.EXE;.BAT;.CMD", "PIP_CACHE_DIR=" + dir + "\\temp\\pip", "PIP_DISABLE_PIP_VERSION_CHECK=1", "PYTHONIOENCODING=utf-8", "PYTHONUTF8=1", "SystemDrive=" + root.Substring(0, 2), "SystemRoot=" + root, "TEMP=" + dir + "\\temp", "TMP=" + dir + "\\temp", "USERPROFILE=" + dir, "windir=" + root };
        Array.Sort(env, StringComparer.OrdinalIgnoreCase); IntPtr ep = Marshal.StringToHGlobalUni(string.Join("\0", env) + "\0\0");
        StartEx x = new StartEx(); x.s.cb = Marshal.SizeOf(typeof(StartEx)); x.s.flags = 0x100; x.s.input = nul; x.s.output = f; x.s.error = f; x.list = list; Proc p;
        Must(CreateProcess(root + "\\System32\\cmd.exe", new StringBuilder("cmd.exe /d /s /c \"chcp 65001>temp\\null.txt & " + command + "\""), IntPtr.Zero, IntPtr.Zero, true, 0x80000 | 0x4 | 0x08000000 | 0x400 | 0x4000, ep, dir, ref x, out p), "start");
        IntPtr job = CreateJobObject(IntPtr.Zero, null); Limits l = new Limits(); l.b.flags = 0x2000 | 0x8 | 0x200; l.b.count = 40; l.job = new UIntPtr(3000000000UL);
        if (job == IntPtr.Zero || !SetInformationJobObject(job, 9, ref l, Marshal.SizeOf(typeof(Limits))) || !AssignProcessToJobObject(job, p.process)) { TerminateProcess(p.process, 1); throw new Exception("no limits"); }
        ResumeThread(p.thread); uint code; if (WaitForSingleObject(p.process, (uint)seconds * 1000) != 0) { TerminateJobObject(job, 1460); WaitForSingleObject(p.process, 3000); return 1460; }
        GetExitCodeProcess(p.process, out code); TerminateJobObject(job, 0); return unchecked((int)code);
    }
}
