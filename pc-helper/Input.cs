// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// Mouse and keyboard injection with SendInput. Remembers what is held down so "release" can always let go of everything.
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Linq;
using System.Runtime.InteropServices;
using System.Windows.Forms;

namespace DeviceAgent.PcHelper
{
    public sealed class Input
    {
        Rectangle mon = Screen.PrimaryScreen.Bounds;
        readonly HashSet<int> keys = new HashSet<int>();     // scan codes (with 0x100 for extended) or 0x10000|vk
        readonly HashSet<int> buttons = new HashSet<int>();

        public void SetScreen(int w, int h)
        {
            var all = Screen.AllScreens;
            mon = Core.PickMonitor(all.Select(s => s.Bounds).ToList(), Array.FindIndex(all, s => s.Primary), w, h);
        }

        /// <summary>Pixel of a normalized point on the shared monitor.</summary>
        public Point Map(double x, double y) => Core.ToPixel(x, y, mon);

        public void Handle(IDictionary<string, object> e)
        {
            string k = Str(e, "k");
            switch (k)
            {
                case "move": Move(e); break;
                case "down": Move(e); Button(Int(e, "b"), true); break;
                case "up": if (e.ContainsKey("x")) Move(e); Button(Int(e, "b"), false); break;
                case "wheel":
                    int dy = Int(e, "dy"), dx = Int(e, "dx");
                    if (dy != 0) Send(MouseIn(MOUSEEVENTF_WHEEL, -dy * 120));
                    if (dx != 0) Send(MouseIn(MOUSEEVENTF_HWHEEL, dx * 120));
                    break;
                case "kd": Key(Str(e, "code"), true); break;
                case "ku": Key(Str(e, "code"), false); break;
                case "release": Release(); break;
            }
        }

        public void Release()
        {
            foreach (var b in buttons.ToList()) Button(b, false);
            foreach (var c in keys.ToList()) KeyRaw(c, false);
        }

        void Move(IDictionary<string, object> e)
        {
            if (!e.ContainsKey("x") || !e.ContainsKey("y")) return;
            var p = Core.ToPixel(Dbl(e, "x"), Dbl(e, "y"), mon);
            SetCursorPos(p.X, p.Y);
        }

        void Button(int b, bool down)
        {
            if (b < 0 || b > 2) return;
            if (down) buttons.Add(b); else if (!buttons.Remove(b)) return;
            uint f = b == 0 ? (down ? MOUSEEVENTF_LEFTDOWN : MOUSEEVENTF_LEFTUP)
                   : b == 1 ? (down ? MOUSEEVENTF_MIDDLEDOWN : MOUSEEVENTF_MIDDLEUP)
                   : (down ? MOUSEEVENTF_RIGHTDOWN : MOUSEEVENTF_RIGHTUP);
            Send(MouseIn(f, 0));
        }

        void Key(string code, bool down)
        {
            int sc = Core.ScanCode(code);
            if (sc != 0) { KeyRaw(sc, down); return; }
            int vk = Core.VirtualKey(code);
            if (vk != 0) KeyRaw(0x10000 | vk, down);
        }

        void KeyRaw(int c, bool down)
        {
            if (down) keys.Add(c); else if (!keys.Remove(c)) return;
            var i = new INPUT { type = INPUT_KEYBOARD };
            if ((c & 0x10000) != 0) { i.u.ki.wVk = (ushort)(c & 0xFF); i.u.ki.dwFlags = down ? 0 : KEYEVENTF_KEYUP; }
            else
            {
                i.u.ki.wScan = (ushort)(c & 0xFF);
                i.u.ki.dwFlags = KEYEVENTF_SCANCODE | ((c & 0x100) != 0 ? KEYEVENTF_EXTENDEDKEY : 0) | (down ? 0 : KEYEVENTF_KEYUP);
            }
            Send(i);
        }

        static INPUT MouseIn(uint flags, int data)
        {
            var i = new INPUT { type = INPUT_MOUSE };
            i.u.mi.dwFlags = flags; i.u.mi.mouseData = data;
            return i;
        }
        static void Send(INPUT i) => SendInput(1, new[] { i }, Marshal.SizeOf(typeof(INPUT)));

        static string Str(IDictionary<string, object> e, string k) => e.TryGetValue(k, out var v) && v != null ? v.ToString() : "";
        static double Dbl(IDictionary<string, object> e, string k) { try { return e.TryGetValue(k, out var v) ? Convert.ToDouble(v, System.Globalization.CultureInfo.InvariantCulture) : 0; } catch { return 0; } }
        static int Int(IDictionary<string, object> e, string k) => (int)Math.Round(Dbl(e, k));

        const uint INPUT_MOUSE = 0, INPUT_KEYBOARD = 1;
        const uint MOUSEEVENTF_LEFTDOWN = 0x2, MOUSEEVENTF_LEFTUP = 0x4, MOUSEEVENTF_RIGHTDOWN = 0x8, MOUSEEVENTF_RIGHTUP = 0x10,
            MOUSEEVENTF_MIDDLEDOWN = 0x20, MOUSEEVENTF_MIDDLEUP = 0x40, MOUSEEVENTF_WHEEL = 0x800, MOUSEEVENTF_HWHEEL = 0x1000;
        const uint KEYEVENTF_EXTENDEDKEY = 0x1, KEYEVENTF_KEYUP = 0x2, KEYEVENTF_SCANCODE = 0x8;

        [StructLayout(LayoutKind.Sequential)] struct MOUSEINPUT { public int dx, dy; public int mouseData; public uint dwFlags, time; public IntPtr dwExtraInfo; }
        [StructLayout(LayoutKind.Sequential)] struct KEYBDINPUT { public ushort wVk, wScan; public uint dwFlags, time; public IntPtr dwExtraInfo; }
        [StructLayout(LayoutKind.Explicit)] struct InputUnion { [FieldOffset(0)] public MOUSEINPUT mi; [FieldOffset(0)] public KEYBDINPUT ki; }
        [StructLayout(LayoutKind.Sequential)] struct INPUT { public uint type; public InputUnion u; }
        [DllImport("user32.dll", SetLastError = true)] static extern uint SendInput(uint n, INPUT[] inputs, int size);
        [DllImport("user32.dll")] static extern bool SetCursorPos(int x, int y);
    }
}
