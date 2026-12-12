// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// Tray app. It does nothing on its own: it only waits for the relay's "share this computer" page on 127.0.0.1, and
// moves the mouse / types only while the owner has pressed "Allow control" for a helper on that page.
using System;
using System.Diagnostics;
using System.Drawing;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

namespace DeviceAgent.PcHelper
{
    public static class Program
    {
        public static string Version => Assembly.GetExecutingAssembly().GetName().Version.ToString(3);

        [STAThread]
        static int Main(string[] args)
        {
            if (args.Contains("--selftest")) return SelfTest.Run();
            using (var single = new Mutex(true, "Local\\DeviceAgentPcHelper", out bool first))
            {
                if (!first) return 0;
                var relay = args.FirstOrDefault(a => a.StartsWith("--relay="));
                if (relay != null) Unattended.RelayBase = relay.Substring(8).TrimEnd('/');
                var origins = new[] { Core.DefaultOrigin, Unattended.RelayBase }
                    .Concat(args.Where(a => a.StartsWith("--origin=")).Select(a => a.Substring(9)))
                    .Distinct().ToArray();
                // CI / scripted setup: --unattended-on=<password> turns permanent access on without the window
                var uon = args.FirstOrDefault(a => a.StartsWith("--unattended-on="));
                if (uon != null)
                {
                    var c = Unattended.Load();
                    Unattended.SetPassword(c, uon.Substring(16));
                    c.Control = true;
                    try { Unattended.NewCode(c); } catch { }
                    c.Enabled = c.Code.Length == 9;
                    Unattended.Save(c);
                }
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                var server = new Server(origins);
                try { server.Start(); }
                catch (Exception e)
                {
                    MessageBox.Show(T.Get("portBusy") + "\n\n" + e.Message, "Device Agent PC Helper", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    return 1;
                }
                Application.Run(new Tray(server, args.Contains("--quiet")));
            }
            return 0;
        }
    }

    sealed class Tray : ApplicationContext
    {
        readonly Server server;
        readonly NotifyIcon icon = new NotifyIcon();
        readonly SynchronizationContext ui;
        readonly ToolStripMenuItem status = new ToolStripMenuItem { Enabled = false };
        readonly ToolStripMenuItem stop = new ToolStripMenuItem(T.Get("stopNow"));
        readonly ToolStripMenuItem pause = new ToolStripMenuItem(T.Get("pause")) { CheckOnClick = true };
        readonly ToolStripMenuItem auto = new ToolStripMenuItem(T.Get("autostart")) { CheckOnClick = true };
        readonly Icon idle = Dot(Color.FromArgb(0x8a, 0xa0, 0xc8)), connected = Dot(Color.FromArgb(0x22, 0xd3, 0xee)), controlled = Dot(Color.FromArgb(0xef, 0x44, 0x44));
        bool wasControl;
        UnattendedConfig cfg = Unattended.Load();
        readonly System.Windows.Forms.Timer watch = new System.Windows.Forms.Timer { Interval = 10000 }; // relaunch the hidden browser if it closes

        void ApplyCfg(UnattendedConfig c)
        {
            cfg = c;
            Unattended.Save(c);
            if (c.Enabled) Unattended.Start(c); else Unattended.Stop();
            Refresh();
        }

        public Tray(Server server, bool quiet)
        {
            this.server = server;
            ui = SynchronizationContext.Current ?? new WindowsFormsSynchronizationContext();
            var menu = new ContextMenuStrip();
            if (CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "ar") menu.RightToLeft = RightToLeft.Yes;
            stop.Click += (s, e) => { server.StopControl(); server.Disconnect(); };
            pause.Click += (s, e) => { server.Paused = pause.Checked; if (pause.Checked) server.StopControl(); Refresh(); };
            auto.Checked = Autostart;
            auto.Click += (s, e) => Autostart = auto.Checked;
            var perm = new ToolStripMenuItem(T.Get("uMenu"));
            perm.Click += (s, e) => { using (var f = new UnattendedForm(cfg, ApplyCfg)) f.ShowDialog(); };
            var open = new ToolStripMenuItem(T.Get("open"));
            open.Click += (s, e) => { try { Process.Start(Core.DefaultOrigin + "/pc"); } catch { } };
            var exit = new ToolStripMenuItem(T.Get("exit"));
            exit.Click += (s, e) => { server.StopControl(); Unattended.Stop(); icon.Visible = false; Application.Exit(); };
            menu.Items.AddRange(new ToolStripItem[] { status, new ToolStripSeparator(), stop, pause, perm, open, auto, new ToolStripSeparator(), exit });
            icon.ContextMenuStrip = menu;
            icon.DoubleClick += (s, e) => { try { Process.Start(Core.DefaultOrigin + "/pc"); } catch { } };
            icon.Visible = true;
            server.Changed += () => ui.Post(_ => Refresh(), null);
            var overlay = new Overlay();
            server.Pointer += (p, name, color, arrow) => ui.Post(_ => overlay.ShowAt(p, name, color, arrow, arrow), null);
            server.PointerGone += () => ui.Post(_ => overlay.HidePointer(), null);
            server.UnattendedCfg = () => cfg;
            server.UnattendedStopped += () => ui.Post(_ => { cfg.Enabled = false; ApplyCfg(cfg); icon.ShowBalloonTip(6000, T.Get("uTitle"), T.Get("uStopped"), ToolTipIcon.Info); }, null);
            server.UnattendedExpired += () => ui.Post(_ => { try { Unattended.NewCode(cfg); ApplyCfg(cfg); icon.ShowBalloonTip(8000, T.Get("uTitle"), T.Get("uExpired") + " " + cfg.Code, ToolTipIcon.Warning); } catch { } }, null);
            server.FileSaved += path => ui.Post(_ => icon.ShowBalloonTip(5000, "Device Agent", T.Get("fileSaved") + "\n" + path, ToolTipIcon.Info), null);
            watch.Tick += (s, e) => { if (cfg.Enabled && !Unattended.Running) Unattended.Start(cfg); };
            watch.Start();
            if (cfg.Enabled) Unattended.Start(cfg);
            server.ClipSet = text => { if (text.Length > 0) Clip.Set(text); };
            server.ClipGet = Clip.Get;
            Refresh();
            if (!quiet) icon.ShowBalloonTip(5000, "Device Agent PC Helper", T.Get("ready"), ToolTipIcon.Info);
        }

        void Refresh()
        {
            string s = !server.Connected ? T.Get("waiting") : server.Control && !server.Paused ? T.Get("controlling").Replace("{0}", server.Controller) : T.Get("connected");
            if (server.Paused) s += " · " + T.Get("paused");
            if (cfg != null && cfg.Enabled) s += " · 🔓 " + cfg.Code;
            status.Text = s;
            stop.Enabled = server.Connected;
            icon.Text = ("Device Agent · " + s).Length > 63 ? ("Device Agent · " + s).Substring(0, 63) : "Device Agent · " + s;
            bool ctl = server.Connected && server.Control && !server.Paused;
            icon.Icon = ctl ? controlled : server.Connected ? connected : idle;
            if (ctl && !wasControl) icon.ShowBalloonTip(6000, T.Get("ctlTitle"), T.Get("controlling").Replace("{0}", server.Controller) + "\n" + T.Get("ctlHint"), ToolTipIcon.Warning);
            wasControl = ctl;
        }

        const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
        static bool Autostart
        {
            get { using (var k = Registry.CurrentUser.OpenSubKey(RunKey)) return k?.GetValue("DeviceAgentPcHelper") != null; }
            set
            {
                using (var k = Registry.CurrentUser.CreateSubKey(RunKey))
                    if (value) k.SetValue("DeviceAgentPcHelper", "\"" + Application.ExecutablePath + "\" --quiet"); else k.DeleteValue("DeviceAgentPcHelper", false);
            }
        }

        static Icon Dot(Color c)
        {
            using (var b = new Bitmap(32, 32))
            {
                using (var g = Graphics.FromImage(b))
                {
                    g.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
                    using (var br = new SolidBrush(c)) g.FillEllipse(br, 2, 2, 28, 28);
                    using (var br = new SolidBrush(Color.FromArgb(0x0b, 0x10, 0x20))) g.FillEllipse(br, 10, 10, 12, 12);
                }
                return Icon.FromHandle(b.GetHicon());
            }
        }
    }

    static class T
    {
        static readonly int L = new[] { "ar", "en", "de" }.Contains(CultureInfo.CurrentUICulture.TwoLetterISOLanguageName)
            ? Array.IndexOf(new[] { "ar", "en", "de" }, CultureInfo.CurrentUICulture.TwoLetterISOLanguageName) : 1;
        static readonly System.Collections.Generic.Dictionary<string, string[]> S = new System.Collections.Generic.Dictionary<string, string[]>
        {
            ["ready"] = new[] { "جاهز. افتح صفحة «مشاركة الشاشة» واضغط «السماح بالتحكم» لمن تريد.", "Ready. Open the \"Share screen\" page and press \"Allow control\" for a helper.", "Bereit. Öffne die Seite „Bildschirm teilen“ und drücke „Steuerung erlauben“." },
            ["waiting"] = new[] { "بانتظار صفحة المشاركة", "Waiting for the share page", "Warte auf die Freigabeseite" },
            ["connected"] = new[] { "صفحة المشاركة متصلة (عرض فقط)", "Share page connected (view only)", "Freigabeseite verbunden (nur Ansicht)" },
            ["controlling"] = new[] { "{0} يتحكم الآن بالماوس والكيبورد", "{0} is controlling mouse and keyboard", "{0} steuert Maus und Tastatur" },
            ["ctlTitle"] = new[] { "تحكم عن بعد", "Remote control", "Fernsteuerung" },
            ["ctlHint"] = new[] { "للإيقاف: «إيقاف التحكم» في الصفحة أو قائمة هذا الرمز.", "To stop: \"Stop control\" on the page or in this icon's menu.", "Beenden: „Steuerung beenden“ auf der Seite oder im Menü dieses Symbols." },
            ["stopNow"] = new[] { "⛔ إيقاف التحكم وقطع الاتصال", "⛔ Stop control and disconnect", "⛔ Steuerung beenden und trennen" },
            ["pause"] = new[] { "إيقاف التحكم مؤقتاً", "Pause control", "Steuerung pausieren" },
            ["paused"] = new[] { "التحكم موقوف", "control paused", "Steuerung pausiert" },
            ["autostart"] = new[] { "التشغيل مع Windows", "Start with Windows", "Mit Windows starten" },
            ["open"] = new[] { "فتح صفحة المشاركة", "Open the share page", "Freigabeseite öffnen" },
            ["exit"] = new[] { "خروج", "Exit", "Beenden" },
            ["uMenu"] = new[] { "🔓 الوصول الدائم…", "🔓 Permanent access…", "🔓 Daueranzugriff…" },
            ["uTitle"] = new[] { "الوصول الدائم", "Permanent access", "Daueranzugriff" },
            ["uIntro"] = new[] { "للوصول إلى هذا الكمبيوتر من أي مكان دون أن يجلس أحد أمامه: الرمز + كلمة السر في صفحة خادم الوصل. البرنامج يشغّل صفحة المشاركة في متصفح مخفي خاص به، ويعمل ما دام Windows مفتوحاً (فعّل «التشغيل مع Windows»).", "Reach this computer from anywhere with nobody in front of it: the code + the password on the relay page. The helper runs the share page in its own hidden browser while Windows is signed in (turn on "Start with Windows").", "Diesen Computer von überall erreichen, ohne dass jemand davor sitzt: Code + Passwort auf der Relay-Seite. Der Helfer startet die Freigabeseite in einem eigenen versteckten Browser, solange Windows angemeldet ist („Mit Windows starten“ einschalten)." },
            ["uPw"] = new[] { "كلمة السر (8 أحرف أو أكثر)", "Password (8 characters or more)", "Passwort (mindestens 8 Zeichen)" },
            ["uPw2"] = new[] { "أعد كتابة كلمة السر", "Repeat the password", "Passwort wiederholen" },
            ["uCtl"] = new[] { "السماح بالتحكم بالماوس والكيبورد", "Allow mouse and keyboard control", "Maus- und Tastatursteuerung erlauben" },
            ["uOn"] = new[] { "تفعيل", "Turn on", "Einschalten" },
            ["uSave"] = new[] { "حفظ", "Save", "Speichern" },
            ["uOff"] = new[] { "إيقاف", "Turn off", "Ausschalten" },
            ["uNew"] = new[] { "رمز جديد", "New code", "Neuer Code" },
            ["uClose"] = new[] { "إغلاق", "Close", "Schließen" },
            ["uIsOn"] = new[] { "الوصول الدائم مفعّل", "Permanent access is on", "Daueranzugriff ist an" },
            ["uIsOff"] = new[] { "الوصول الدائم مطفأ", "Permanent access is off", "Daueranzugriff ist aus" },
            ["uShort"] = new[] { "كلمة السر قصيرة (8 أحرف على الأقل).", "Password too short (at least 8 characters).", "Passwort zu kurz (mindestens 8 Zeichen)." },
            ["uMismatch"] = new[] { "كلمتا السر غير متطابقتين.", "The passwords do not match.", "Die Passwörter stimmen nicht überein." },
            ["uNet"] = new[] { "تعذّر الاتصال بخادم الوصل.", "Could not reach the relay.", "Relay nicht erreichbar." },
            ["uNoBrowser"] = new[] { "لم يُعثر على Microsoft Edge أو Google Chrome.", "Microsoft Edge or Google Chrome was not found.", "Microsoft Edge oder Google Chrome nicht gefunden." },
            ["uStopped"] = new[] { "أُوقف الوصول الدائم (أُوقفت المشاركة على هذا الكمبيوتر).", "Permanent access was turned off (sharing was stopped on this computer).", "Daueranzugriff ausgeschaltet (Freigabe wurde an diesem Computer beendet)." },
            ["uExpired"] = new[] { "انتهى الرمز القديم. الرمز الجديد:", "The old code expired. New code:", "Der alte Code ist abgelaufen. Neuer Code:" },
            ["fileSaved"] = new[] { "وصل ملف وحُفظ في:", "A file arrived and was saved in:", "Eine Datei wurde gespeichert in:" },
            ["portBusy"] = new[] { "المنفذ 8767 مستخدم (ربما البرنامج يعمل مسبقاً).", "Port 8767 is in use (maybe the helper is already running).", "Port 8767 ist belegt (läuft der Helfer schon?)." },
        };
        public static string Get(string k) => S[k][L];
    }
}
