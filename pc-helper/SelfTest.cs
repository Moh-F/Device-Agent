// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// DeviceAgent-PcHelper.exe --selftest : checks the pure logic (runs in CI on Windows). Exit code 0 = all passed.
using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Text;

namespace DeviceAgent.PcHelper
{
    static class SelfTest
    {
        static int failed;
        static void Ok(bool c, string what) { Console.WriteLine((c ? "ok - " : "FAILED - ") + what); if (!c) failed++; }

        public static int Run()
        {
            AttachConsole(-1);
            Ok(Core.AcceptKey("dGhlIHNhbXBsZSBub25jZQ==") == "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", "RFC 6455 accept key");
            var f = Core.ReadFrame(new MemoryStream(new byte[] { 0x81, 0x85, 0x37, 0xfa, 0x21, 0x3d, 0x7f, 0x9f, 0x4d, 0x51, 0x58 }));
            Ok(f.Item1 == 1 && Encoding.UTF8.GetString(f.Item2) == "Hello", "RFC 6455 masked frame");
            bool threw = false; try { Core.ReadFrame(new MemoryStream(new byte[] { 0x81, 0x05, 1, 2, 3, 4, 5 })); } catch (InvalidDataException) { threw = true; }
            Ok(threw, "unmasked client frame refused");
            var big = Core.Frame(1, new byte[300]);
            Ok(big[1] == 126 && big[2] == 1 && big[3] == 44 && big.Length == 304, "server frame length 300");

            string Req(string origin, string host) => "GET /ctl HTTP/1.1\r\nHost: " + host + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: x\r\nOrigin: " + origin + "\r\n\r\n";
            var allowed = new[] { Core.DefaultOrigin };
            Ok(Core.Allowed(Core.ParseUpgrade(Req(Core.DefaultOrigin, "127.0.0.1:8767")), allowed), "relay page allowed");
            Ok(!Core.Allowed(Core.ParseUpgrade(Req("https://evil.example", "127.0.0.1:8767")), allowed), "other web sites refused");
            Ok(!Core.Allowed(Core.ParseUpgrade(Req(Core.DefaultOrigin, "evil.example:8767")), allowed), "DNS rebinding host refused");
            Ok(!Core.Allowed(Core.ParseUpgrade("GET /ctl HTTP/1.1\r\nHost: 127.0.0.1:8767\r\nUpgrade: websocket\r\nSec-WebSocket-Key: x\r\n\r\n"), allowed), "no Origin refused");
            Ok(Core.ParseUpgrade("GET / HTTP/1.1\r\nHost: 127.0.0.1:8767\r\n\r\n") == null, "plain HTTP refused");

            var right = new Rectangle(1920, 0, 2560, 1440);
            Ok(Core.ToPixel(0, 0, right) == new Point(1920, 0) && Core.ToPixel(1, 1, right) == new Point(4479, 1439), "corners map to the monitor");
            Ok(Core.ToPixel(2, -1, right) == new Point(4479, 0), "out of range clamps");
            var mons = new List<Rectangle> { new Rectangle(0, 0, 1920, 1080), right };
            Ok(Core.PickMonitor(mons, 0, 2560, 1440) == right, "picks the monitor with the captured size");
            Ok(Core.PickMonitor(mons, 0, 1920, 1080) == mons[0], "primary first");
            Ok(Core.PickMonitor(mons, 0, 1280, 720) == mons[0], "scaled capture still matches primary");

            Ok(Core.ScanCode("KeyA") == 0x1E && Core.ScanCode("KeyQ") == 0x10 && Core.ScanCode("KeyM") == 0x32, "letters");
            Ok(Core.ScanCode("Digit1") == 0x02 && Core.ScanCode("Digit0") == 0x0B, "digits");
            Ok(Core.ScanCode("F1") == 0x3B && Core.ScanCode("F10") == 0x44 && Core.ScanCode("F12") == 0x58, "function keys");
            Ok(Core.ScanCode("ArrowUp") == 0x148 && Core.ScanCode("Enter") == 0x1C && Core.ScanCode("NumpadEnter") == 0x11C, "extended keys");
            Ok(Core.ScanCode("Nope") == 0 && Core.VirtualKey("AudioVolumeUp") == 0xAF, "unknown and media keys");

            Ok(Overlay.ParseColor("#F472B6") == Color.FromArgb(0xF4, 0x72, 0xB6) && Overlay.ParseColor("bad") == Color.FromArgb(0x22, 0xd3, 0xee), "pointer colours");
            var dk = Unattended.Hex(Core.Pbkdf2("password", Encoding.ASCII.GetBytes("saltSALTsalt"), 4096));
            Ok(dk == "1464da9384d286a9bc9b18c2631112e1a14a47669d3dee1a693e25c645038784", "PBKDF2-SHA256 vector (same as WebCrypto on the share page; .NET needs a salt of 8+ bytes)");
            Ok(Core.SafeName("..\\..\\evil.exe") == "evil.exe" && Core.SafeName("a/b:c?.txt") == "b_c_.txt" && Core.SafeName("") == "file" && Core.SafeName(".hidden") == "file.hidden", "received file names are made safe");
            var a = Unattended.Args("https://x/pc#u=1.2");
            Ok(a.Contains("--use-fake-ui-for-media-stream") && a.Contains("--user-data-dir=") && a.Contains("LocalNetworkAccessChecks"), "hidden browser switches");
            Console.WriteLine(failed == 0 ? "ALL OK" : failed + " FAILED");
            return failed == 0 ? 0 : 1;
        }

        [System.Runtime.InteropServices.DllImport("kernel32.dll")] static extern bool AttachConsole(int pid);
    }
}
