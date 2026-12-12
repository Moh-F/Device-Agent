// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// Pure logic of the PC helper (no Windows APIs), checked by --selftest in CI.
using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Text;

namespace DeviceAgent.PcHelper
{
    public static class Core
    {
        public const int Port = 8767;
        public const string DefaultOrigin = "https://device-agent-relay.moh-online83.workers.dev";

        /// <summary>Sec-WebSocket-Accept for a client key (RFC 6455).</summary>
        public static string AcceptKey(string key)
        {
            using (var sha = SHA1.Create())
                return Convert.ToBase64String(sha.ComputeHash(Encoding.ASCII.GetBytes(key.Trim() + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11")));
        }

        /// <summary>Parses the HTTP upgrade request. Returns null for anything that is not a WebSocket upgrade to /ctl.</summary>
        public static Dictionary<string, string> ParseUpgrade(string head)
        {
            var lines = head.Split(new[] { "\r\n" }, StringSplitOptions.None);
            if (lines.Length < 2 || !lines[0].StartsWith("GET /ctl ", StringComparison.Ordinal)) return null;
            var h = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            foreach (var l in lines.Skip(1))
            {
                int i = l.IndexOf(':');
                if (i > 0) h[l.Substring(0, i).Trim()] = l.Substring(i + 1).Trim();
            }
            if (!h.TryGetValue("Upgrade", out var up) || !up.Equals("websocket", StringComparison.OrdinalIgnoreCase)) return null;
            if (!h.ContainsKey("Sec-WebSocket-Key")) return null;
            return h;
        }

        /// <summary>Only the relay's own page may connect (the browser sets Origin, a web page cannot fake it),
        /// and only through a loopback Host name (blocks DNS rebinding).</summary>
        public static bool Allowed(Dictionary<string, string> h, IEnumerable<string> origins)
        {
            if (h == null) return false;
            if (!h.TryGetValue("Origin", out var o) || !origins.Any(x => string.Equals(x.TrimEnd('/'), o, StringComparison.OrdinalIgnoreCase))) return false;
            if (!h.TryGetValue("Host", out var host)) return false;
            return host == "127.0.0.1:" + Port || host == "localhost:" + Port;
        }

        /// <summary>Reads one client frame (always masked). Returns opcode and payload, or null at end of stream.</summary>
        public static Tuple<int, byte[]> ReadFrame(Stream s, int max = 65536)
        {
            var hdr = ReadN(s, 2);
            if (hdr == null) return null;
            int op = hdr[0] & 0x0F;
            bool masked = (hdr[1] & 0x80) != 0;
            long len = hdr[1] & 0x7F;
            if (len == 126) { var b = ReadN(s, 2); if (b == null) return null; len = (b[0] << 8) | b[1]; }
            else if (len == 127) { var b = ReadN(s, 8); if (b == null) return null; len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | b[i]; }
            if (len > max || !masked) throw new InvalidDataException("bad frame");
            var mask = ReadN(s, 4);
            var data = len == 0 ? new byte[0] : ReadN(s, (int)len);
            if (mask == null || data == null) return null;
            for (int i = 0; i < data.Length; i++) data[i] ^= mask[i & 3];
            return Tuple.Create(op, data);
        }

        /// <summary>Server frame (never masked).</summary>
        public static byte[] Frame(int op, byte[] data)
        {
            var ms = new MemoryStream();
            ms.WriteByte((byte)(0x80 | op));
            if (data.Length < 126) ms.WriteByte((byte)data.Length);
            else if (data.Length < 65536) { ms.WriteByte(126); ms.WriteByte((byte)(data.Length >> 8)); ms.WriteByte((byte)data.Length); }
            else { ms.WriteByte(127); for (int i = 7; i >= 0; i--) ms.WriteByte((byte)((long)data.Length >> (8 * i))); }
            ms.Write(data, 0, data.Length);
            return ms.ToArray();
        }

        static byte[] ReadN(Stream s, int n)
        {
            var b = new byte[n];
            int got = 0;
            while (got < n) { int r = s.Read(b, got, n - got); if (r <= 0) return null; got += r; }
            return b;
        }

        /// <summary>PBKDF2-HMAC-SHA256, 32 bytes (same as WebCrypto deriveBits 256 on the share page).</summary>
        public static byte[] Pbkdf2(string pw, byte[] salt, int iter)
        {
            using (var k = new Rfc2898DeriveBytes(Encoding.UTF8.GetBytes(pw), salt, iter, HashAlgorithmName.SHA256)) return k.GetBytes(32);
        }

        /// <summary>A file name from a helper that is safe to create in the downloads folder.</summary>
        public static string SafeName(string name)
        {
            name = name ?? "";
            name = name.Substring(name.LastIndexOfAny(new[] { '/', '\\' }) + 1); // drop any folder part
            foreach (var c in Path.GetInvalidFileNameChars()) name = name.Replace(c, '_');
            name = name.Trim().TrimEnd('.');
            if (name.Length == 0 || name.StartsWith(".")) name = "file" + name;
            return name.Length > 120 ? name.Substring(0, 120) : name;
        }

        /// <summary>Normalized (0..1) point on the shared screen to a pixel of that monitor.</summary>
        public static Point ToPixel(double nx, double ny, Rectangle mon)
        {
            nx = Math.Max(0, Math.Min(1, nx)); ny = Math.Max(0, Math.Min(1, ny));
            return new Point(mon.Left + (int)Math.Round(nx * (mon.Width - 1)), mon.Top + (int)Math.Round(ny * (mon.Height - 1)));
        }

        /// <summary>The shared monitor: exact pixel size first, then the same shape (primary first; the browser may scale), else the primary.</summary>
        public static Rectangle PickMonitor(IList<Rectangle> mons, int primary, int w, int h)
        {
            if (mons.Count == 0) return new Rectangle(0, 0, Math.Max(w, 1), Math.Max(h, 1));
            foreach (var m in mons) if (m.Width == w && m.Height == h) return m; // exact pixel size
            if (primary >= 0 && primary < mons.Count && Fits(mons[primary], w, h)) return mons[primary];
            foreach (var m in mons) if (Fits(m, w, h)) return m;
            return mons[primary >= 0 && primary < mons.Count ? primary : 0];
        }
        static bool Fits(Rectangle m, int w, int h) => w > 0 && h > 0 && Math.Abs(m.Width * h - m.Height * w) <= m.Height * 2 && Math.Abs(m.Width - w) <= m.Width / 2 + 2;

        /// <summary>KeyboardEvent.code -> set-1 scan code (high bit 0x100 = extended key). 0 = unknown.</summary>
        public static int ScanCode(string code)
        {
            if (code == null) return 0;
            if (code.Length == 4 && code.StartsWith("Key")) { int i = "QWERTYUIOP".IndexOf(code[3]); if (i >= 0) return 0x10 + i; i = "ASDFGHJKL".IndexOf(code[3]); if (i >= 0) return 0x1E + i; i = "ZXCVBNM".IndexOf(code[3]); if (i >= 0) return 0x2C + i; }
            if (code.Length == 6 && code.StartsWith("Digit")) { int d = code[5] - '0'; if (d >= 1 && d <= 9) return 0x01 + d; if (d == 0) return 0x0B; }
            if (code.StartsWith("F") && int.TryParse(code.Substring(1), out var f)) { if (f >= 1 && f <= 10) return 0x3A + f; if (f == 11) return 0x57; if (f == 12) return 0x58; }
            return Keys.TryGetValue(code, out var v) ? v : 0;
        }
        const int E = 0x100;
        static readonly Dictionary<string, int> Keys = new Dictionary<string, int>
        {
            ["Escape"] = 0x01, ["Minus"] = 0x0C, ["Equal"] = 0x0D, ["Backspace"] = 0x0E, ["Tab"] = 0x0F, ["BracketLeft"] = 0x1A, ["BracketRight"] = 0x1B,
            ["Enter"] = 0x1C, ["ControlLeft"] = 0x1D, ["Semicolon"] = 0x27, ["Quote"] = 0x28, ["Backquote"] = 0x29, ["ShiftLeft"] = 0x2A, ["Backslash"] = 0x2B,
            ["Comma"] = 0x33, ["Period"] = 0x34, ["Slash"] = 0x35, ["ShiftRight"] = 0x36, ["NumpadMultiply"] = 0x37, ["AltLeft"] = 0x38, ["Space"] = 0x39,
            ["CapsLock"] = 0x3A, ["NumLock"] = 0x45, ["ScrollLock"] = 0x46, ["Numpad7"] = 0x47, ["Numpad8"] = 0x48, ["Numpad9"] = 0x49, ["NumpadSubtract"] = 0x4A,
            ["Numpad4"] = 0x4B, ["Numpad5"] = 0x4C, ["Numpad6"] = 0x4D, ["NumpadAdd"] = 0x4E, ["Numpad1"] = 0x4F, ["Numpad2"] = 0x50, ["Numpad3"] = 0x51,
            ["Numpad0"] = 0x52, ["NumpadDecimal"] = 0x53, ["IntlBackslash"] = 0x56,
            ["Home"] = E | 0x47, ["ArrowUp"] = E | 0x48, ["PageUp"] = E | 0x49, ["ArrowLeft"] = E | 0x4B, ["ArrowRight"] = E | 0x4D, ["End"] = E | 0x4F,
            ["ArrowDown"] = E | 0x50, ["PageDown"] = E | 0x51, ["Insert"] = E | 0x52, ["Delete"] = E | 0x53, ["ControlRight"] = E | 0x1D, ["AltRight"] = E | 0x38,
            ["MetaLeft"] = E | 0x5B, ["MetaRight"] = E | 0x5C, ["ContextMenu"] = E | 0x5D, ["NumpadEnter"] = E | 0x1C, ["NumpadDivide"] = E | 0x35, ["PrintScreen"] = E | 0x37,
        };

        /// <summary>Keys sent as virtual keys (no portable scan code).</summary>
        public static int VirtualKey(string code)
        {
            switch (code)
            {
                case "AudioVolumeMute": return 0xAD;
                case "AudioVolumeDown": return 0xAE;
                case "AudioVolumeUp": return 0xAF;
                case "MediaTrackNext": return 0xB0;
                case "MediaTrackPrevious": return 0xB1;
                case "MediaPlayPause": return 0xB3;
                default: return 0;
            }
        }
    }
}
