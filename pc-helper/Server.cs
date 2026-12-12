// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// Loopback WebSocket server (127.0.0.1:8767/ctl). Only the relay's share page may connect; one page at a time.
using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;

namespace DeviceAgent.PcHelper
{
    public sealed class Server
    {
        readonly string[] origins;
        readonly Input input = new Input();
        readonly JavaScriptSerializer json = new JavaScriptSerializer();
        TcpListener listener;
        TcpClient current;
        readonly object gate = new object();

        public volatile bool Paused;
        public bool Control { get; private set; }
        public string Controller { get; private set; } = "";
        public bool Connected { get; private set; }
        public string ControllerColor { get; private set; } = "";
        /// <summary>Raised on the server thread whenever Connected/Control changes.</summary>
        public event Action Changed;
        /// <summary>Helper pointer to draw (server thread): point, name, colour, true = draw the arrow (pointing) / false = name only (control).</summary>
        public event Action<Point, string, string, bool> Pointer;
        public event Action PointerGone;
        /// <summary>Clipboard access (Win32, see Clip.cs).</summary>
        public Func<string> ClipGet;
        /// <summary>Permanent access settings for the hidden share page (null = off).</summary>
        public Func<UnattendedConfig> UnattendedCfg;
        public event Action UnattendedStopped, UnattendedExpired;
        /// <summary>A file a controlling helper sent, saved in Downloads\Device Agent (path).</summary>
        public event Action<string> FileSaved;
        readonly Dictionary<string, Tuple<FileStream, string>> files = new Dictionary<string, Tuple<FileStream, string>>();
        long fileBytes;
        public Action<string> ClipSet;

        public Server(string[] origins) { this.origins = origins; }

        public void Start()
        {
            listener = new TcpListener(IPAddress.Loopback, Core.Port);
            listener.Start();
            new Thread(AcceptLoop) { IsBackground = true, Name = "accept" }.Start();
        }

        public void StopControl()
        {
            input.Release();
            Control = false;
            Send(new { t = "ctl", on = false });
            Changed?.Invoke();
        }

        public void Disconnect() { lock (gate) { try { current?.Close(); } catch { } } }

        void AcceptLoop()
        {
            for (;;)
            {
                TcpClient c;
                try { c = listener.AcceptTcpClient(); } catch { return; }
                new Thread(() => Serve(c)) { IsBackground = true, Name = "client" }.Start();
            }
        }

        void Serve(TcpClient c)
        {
            using (c)
            {
                c.NoDelay = true;
                var s = c.GetStream();
                s.ReadTimeout = 10000;
                string head = ReadHead(s);
                var h = head == null ? null : Core.ParseUpgrade(head);
                if (!Core.Allowed(h, origins))
                {
                    Write(s, "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
                    return;
                }
                Write(s, "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + Core.AcceptKey(h["Sec-WebSocket-Key"]) + "\r\n\r\n");
                s.ReadTimeout = Timeout.Infinite;
                lock (gate) { try { current?.Close(); } catch { } current = c; }
                input.Release(); Control = false; Connected = true; Changed?.Invoke();
                var text = new MemoryStream();
                try
                {
                    for (;;)
                    {
                        var f = Core.ReadFrame(s);
                        if (f == null || f.Item1 == 8) break;
                        if (f.Item1 == 9) { var pong = Core.Frame(10, f.Item2); lock (gate) s.Write(pong, 0, pong.Length); continue; }
                        if (f.Item1 == 1 || f.Item1 == 0) text.Write(f.Item2, 0, f.Item2.Length);
                        if (f.Item1 == 2) continue;
                        if (text.Length > 0) { var msg = Encoding.UTF8.GetString(text.ToArray()); text.SetLength(0); OnText(msg); }
                    }
                }
                catch { }
                finally
                {
                    lock (gate) { if (current == c) { current = null; Connected = false; } }
                    if (!Connected) { input.Release(); Control = false; PointerGone?.Invoke(); Changed?.Invoke(); }
                }
            }
        }

        void OnText(string msg)
        {
            Dictionary<string, object> m;
            try { m = json.Deserialize<Dictionary<string, object>>(msg); } catch { return; }
            if (m == null) return;
            string t = m.TryGetValue("t", out var tv) ? tv as string : null;
            if (t == "hello")
            {
                var u = UnattendedCfg?.Invoke();
                bool wantsU = m.TryGetValue("unattended", out var uv) && uv is bool ub && ub && m.TryGetValue("code", out var cv) && u != null && u.Enabled && (cv as string) == u.Code;
                if (wantsU) Send(new { t = "ready", v = Program.Version, paused = Paused, unattended = new { salt = u.Salt, hash = u.Hash, iter = u.Iter, control = u.Control } });
                else Send(new { t = "ready", v = Program.Version, paused = Paused });
                return;
            }
            if (t == "unattended-stopped") { UnattendedStopped?.Invoke(); return; }
            if (t == "unattended-expired") { UnattendedExpired?.Invoke(); return; }
            if (t == "filestart" || t == "filechunk" || t == "filedone") { if (Control && !Paused) OnFile(t, m); return; }
            if (t == "screen") { input.SetScreen(ToInt(m, "w"), ToInt(m, "h")); return; }
            if (t == "ctl")
            {
                bool on = m.TryGetValue("on", out var o) && o is bool b && b;
                if (!on) input.Release();
                Control = on; Controller = m.TryGetValue("name", out var n) ? (n as string ?? "") : "";
                ControllerColor = m.TryGetValue("color", out var cc) ? (cc as string ?? "") : "";
                if (!on) PointerGone?.Invoke();
                Changed?.Invoke();
                return;
            }
            if (t == "clipset" || t == "clipget")
            {
                if (!Control || Paused) return; // only for the helper the owner allowed to control
                if (t == "clipset" && m.TryGetValue("text", out var tx) && tx is string text) { try { ClipSet?.Invoke(text.Length > 100000 ? text.Substring(0, 100000) : text); } catch { } }
                if (t == "clipget") { string c = ""; try { c = ClipGet?.Invoke() ?? ""; } catch { } if (c.Length == 0 && Clip.LastError.Length > 0) Send(new { t = "clip", text = "", err = Clip.LastError }); else Send(new { t = "clip", text = c.Length > 100000 ? c.Substring(0, 100000) : c }); }
                return;
            }
            if (t == "ptr")
            {
                // pointing only draws on the screen, it never moves the mouse: allowed for any helper the owner let watch
                if (Paused || Control) return;
                if (m.TryGetValue("hide", out var hv) && hv is bool hb && hb) { PointerGone?.Invoke(); return; }
                Pointer?.Invoke(input.Map(Dbl(m, "x"), Dbl(m, "y")), m.TryGetValue("name", out var pn) ? pn as string : "", m.TryGetValue("color", out var pc) ? pc as string : null, true);
                return;
            }
            if (t == null && m.ContainsKey("k"))
            {
                if (!Control || Paused) return; // the owner allowed control on the page and has not paused it in the tray
                try { input.Handle(m); } catch { }
                if (m.ContainsKey("x") && m.ContainsKey("y")) Pointer?.Invoke(input.Map(Dbl(m, "x"), Dbl(m, "y")), Controller, ControllerColor, false);
            }
        }

        public void Send(object o)
        {
            var b = Encoding.UTF8.GetBytes(json.Serialize(o));
            lock (gate) { try { if (current != null) { var f = Core.Frame(1, b); current.GetStream().Write(f, 0, f.Length); } } catch { } }
        }

        void OnFile(string t, Dictionary<string, object> m)
        {
            string id = m.TryGetValue("id", out var iv) ? iv as string ?? "" : "";
            try
            {
                if (t == "filestart")
                {
                    var dir = Unattended.Downloads();
                    var name = Core.SafeName(m.TryGetValue("name", out var nv) ? nv as string : "file");
                    var path = Path.Combine(dir, name);
                    for (int i = 2; File.Exists(path); i++) path = Path.Combine(dir, Path.GetFileNameWithoutExtension(name) + " (" + i + ")" + Path.GetExtension(name));
                    files[id] = Tuple.Create(new FileStream(path, FileMode.CreateNew, FileAccess.Write), path);
                    fileBytes = 0;
                }
                else if (files.TryGetValue(id, out var f))
                {
                    if (t == "filechunk")
                    {
                        var b = Convert.FromBase64String(m.TryGetValue("d", out var dv) ? dv as string ?? "" : "");
                        fileBytes += b.Length;
                        if (fileBytes > 500L * 1024 * 1024) { f.Item1.Dispose(); File.Delete(f.Item2); files.Remove(id); return; }
                        f.Item1.Write(b, 0, b.Length);
                    }
                    else { f.Item1.Dispose(); files.Remove(id); FileSaved?.Invoke(f.Item2); }
                }
            }
            catch { if (files.TryGetValue(id, out var f2)) { try { f2.Item1.Dispose(); } catch { } files.Remove(id); } }
        }

        static double Dbl(Dictionary<string, object> m, string k) { try { return m.TryGetValue(k, out var v) ? Convert.ToDouble(v, System.Globalization.CultureInfo.InvariantCulture) : 0; } catch { return 0; } }
        static int ToInt(Dictionary<string, object> m, string k) { try { return m.TryGetValue(k, out var v) ? Convert.ToInt32(v) : 0; } catch { return 0; } }

        static string ReadHead(Stream s)
        {
            var sb = new StringBuilder();
            var buf = new byte[1];
            try
            {
                while (sb.Length < 8192)
                {
                    if (s.Read(buf, 0, 1) <= 0) return null;
                    sb.Append((char)buf[0]);
                    if (sb.Length >= 4 && sb.ToString(sb.Length - 4, 4) == "\r\n\r\n") return sb.ToString();
                }
            }
            catch { }
            return null;
        }

        static void Write(Stream s, string text) { var b = Encoding.ASCII.GetBytes(text); s.Write(b, 0, b.Length); }
    }
}
