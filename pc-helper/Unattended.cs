// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// Permanent access: the helper keeps a 9-digit code (30 days, renewed while online) and runs the relay's share page in its
// own hidden Edge/Chrome profile, so the owner can reach this computer from anywhere with the code + a password.
// The session key is kept with DPAPI (only this Windows user can read it); the password only as a PBKDF2 hash.
using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Web.Script.Serialization;

namespace DeviceAgent.PcHelper
{
    public sealed class UnattendedConfig
    {
        public bool Enabled { get; set; }
        public bool Control { get; set; } = true;
        public string Code { get; set; } = "";
        public string KeyProt { get; set; } = "";   // DPAPI, base64
        public string Salt { get; set; } = "";      // hex
        public string Hash { get; set; } = "";      // hex, PBKDF2-SHA256
        public int Iter { get; set; } = 100000;
    }

    public static class Unattended
    {
        public static readonly string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "DeviceAgentPcHelper");
        static string FilePath => Path.Combine(Dir, "unattended.json");
        static readonly JavaScriptSerializer Json = new JavaScriptSerializer();
        public static string RelayBase = Core.DefaultOrigin;

        public static UnattendedConfig Load()
        {
            try { if (File.Exists(FilePath)) return Json.Deserialize<UnattendedConfig>(File.ReadAllText(FilePath)) ?? new UnattendedConfig(); } catch { }
            return new UnattendedConfig();
        }

        public static void Save(UnattendedConfig c)
        {
            Directory.CreateDirectory(Dir);
            File.WriteAllText(FilePath, Json.Serialize(c));
        }

        public static void SetPassword(UnattendedConfig c, string pw)
        {
            var salt = new byte[16];
            using (var r = RandomNumberGenerator.Create()) r.GetBytes(salt);
            c.Salt = Hex(salt);
            c.Hash = Hex(Core.Pbkdf2(pw, salt, c.Iter));
        }

        public static string Key(UnattendedConfig c)
        {
            try { return Encoding.UTF8.GetString(ProtectedData.Unprotect(Convert.FromBase64String(c.KeyProt), null, DataProtectionScope.CurrentUser)); } catch { return ""; }
        }

        /// <summary>Asks the relay for a new code + key.</summary>
        public static void NewCode(UnattendedConfig c)
        {
            ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12;
            var req = (HttpWebRequest)WebRequest.Create(RelayBase + "/v1/session");
            req.Method = "POST"; req.ContentLength = 0; req.Timeout = 20000; req.UserAgent = "DeviceAgent-PcHelper/" + Program.Version;
            using (var res = (HttpWebResponse)req.GetResponse())
            using (var rd = new StreamReader(res.GetResponseStream()))
            {
                var m = Json.Deserialize<System.Collections.Generic.Dictionary<string, object>>(rd.ReadToEnd());
                c.Code = (string)m["code"];
                c.KeyProt = Convert.ToBase64String(ProtectedData.Protect(Encoding.UTF8.GetBytes((string)m["key"]), null, DataProtectionScope.CurrentUser));
            }
        }

        public static string Hex(byte[] b) => string.Concat(b.Select(x => x.ToString("x2")));

        // ------------------------------------------------------------------------------------------------ hidden browser
        static Process browser;
        public static bool Running => browser != null && !browser.HasExited;

        public static string FindBrowser()
        {
            string pf86 = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86), pf = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),
                   local = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            var c = new[] {
                Path.Combine(pf86, @"Microsoft\Edge\Application\msedge.exe"), Path.Combine(pf, @"Microsoft\Edge\Application\msedge.exe"),
                Path.Combine(local, @"Microsoft\Edge\Application\msedge.exe"), Path.Combine(pf, @"Google\Chrome\Application\chrome.exe"),
                Path.Combine(pf86, @"Google\Chrome\Application\chrome.exe"), Path.Combine(local, @"Google\Chrome\Application\chrome.exe") };
            return c.FirstOrDefault(File.Exists);
        }

        /// <summary>Switches for the hidden share page: no screen picker (fake UI picks the main screen), may reach 127.0.0.1,
        /// keeps running in the background. Only in this separate profile, never in the user's own browser.</summary>
        public static string Args(string url) => string.Join(" ", new[] {
            "--user-data-dir=\"" + Path.Combine(Dir, "browser") + "\"", "--app=\"" + url + "\"", "--no-first-run", "--no-default-browser-check",
            "--use-fake-ui-for-media-stream", "--autoplay-policy=no-user-gesture-required",
            "--disable-features=LocalNetworkAccessChecks,LocalNetworkAccessChecksWebSockets,LocalNetworkAccessPermissionPrompt,CalculateNativeWinOcclusion",
            "--disable-background-timer-throttling", "--disable-renderer-backgrounding", "--disable-backgrounding-occluded-windows",
            "--window-position=-32000,-32000", "--window-size=800,600" });

        public static bool Start(UnattendedConfig c)
        {
            Stop();
            var exe = FindBrowser();
            var key = Key(c);
            if (exe == null || string.IsNullOrEmpty(c.Code) || key.Length == 0) return false;
            var psi = new ProcessStartInfo(exe, Args(RelayBase + "/pc#u=" + c.Code + "." + key)) { UseShellExecute = false, WindowStyle = ProcessWindowStyle.Minimized };
            browser = Process.Start(psi);
            return browser != null;
        }

        public static void Stop()
        {
            try { if (Running) { browser.CloseMainWindow(); if (!browser.WaitForExit(3000)) browser.Kill(); } } catch { }
            browser = null;
        }

        // ------------------------------------------------------------------------------------------------ received files
        public static string Downloads()
        {
            var d = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads", "Device Agent");
            Directory.CreateDirectory(d);
            return d;
        }
    }
}
