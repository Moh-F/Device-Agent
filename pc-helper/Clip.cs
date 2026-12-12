using System;
using System.Runtime.InteropServices;
using System.Threading;

namespace DeviceAgent.PcHelper
{
    /// <summary>Plain Win32 clipboard (CF_UNICODETEXT) with retries: works from any thread and survives another
    /// program holding the clipboard for a moment, unlike WinForms Clipboard which needs an STA/OLE thread.</summary>
    static class Clip
    {
        const uint CF_UNICODETEXT = 13, GMEM_MOVEABLE = 0x0002;
        [DllImport("user32.dll", SetLastError = true)] static extern bool OpenClipboard(IntPtr owner);
        [DllImport("user32.dll", SetLastError = true)] static extern bool CloseClipboard();
        [DllImport("user32.dll", SetLastError = true)] static extern bool EmptyClipboard();
        [DllImport("user32.dll", SetLastError = true)] static extern IntPtr SetClipboardData(uint fmt, IntPtr mem);
        [DllImport("user32.dll", SetLastError = true)] static extern IntPtr GetClipboardData(uint fmt);
        [DllImport("user32.dll")] static extern bool IsClipboardFormatAvailable(uint fmt);
        [DllImport("kernel32.dll", SetLastError = true)] static extern IntPtr GlobalAlloc(uint flags, UIntPtr bytes);
        [DllImport("kernel32.dll", SetLastError = true)] static extern IntPtr GlobalLock(IntPtr mem);
        [DllImport("kernel32.dll", SetLastError = true)] static extern bool GlobalUnlock(IntPtr mem);
        [DllImport("kernel32.dll", SetLastError = true)] static extern IntPtr GlobalFree(IntPtr mem);

        /// <summary>Last failure, for the log / CI output.</summary>
        public static string LastError = "";

        static bool Open()
        {
            for (int i = 0; i < 20; i++)
            {
                if (OpenClipboard(IntPtr.Zero)) return true;
                Thread.Sleep(50);
            }
            LastError = "OpenClipboard " + Marshal.GetLastWin32Error();
            return false;
        }

        public static bool Set(string text)
        {
            if (text == null) text = "";
            if (!Open()) return false;
            try
            {
                if (!EmptyClipboard()) { LastError = "EmptyClipboard " + Marshal.GetLastWin32Error(); return false; }
                int bytes = (text.Length + 1) * 2;
                IntPtr h = GlobalAlloc(GMEM_MOVEABLE, (UIntPtr)bytes);
                if (h == IntPtr.Zero) { LastError = "GlobalAlloc"; return false; }
                IntPtr p = GlobalLock(h);
                if (p == IntPtr.Zero) { GlobalFree(h); LastError = "GlobalLock"; return false; }
                char[] chars = (text + "\0").ToCharArray();
                Marshal.Copy(chars, 0, p, chars.Length);
                GlobalUnlock(h);
                if (SetClipboardData(CF_UNICODETEXT, h) == IntPtr.Zero)
                {
                    LastError = "SetClipboardData " + Marshal.GetLastWin32Error();
                    GlobalFree(h);
                    return false;
                }
                return true; // the system owns h now
            }
            finally { CloseClipboard(); }
        }

        public static string Get()
        {
            if (!IsClipboardFormatAvailable(CF_UNICODETEXT)) return "";
            if (!Open()) return "";
            try
            {
                IntPtr h = GetClipboardData(CF_UNICODETEXT);
                if (h == IntPtr.Zero) { LastError = "GetClipboardData " + Marshal.GetLastWin32Error(); return ""; }
                IntPtr p = GlobalLock(h);
                if (p == IntPtr.Zero) return "";
                try { return Marshal.PtrToStringUni(p) ?? ""; }
                finally { GlobalUnlock(h); }
            }
            finally { CloseClipboard(); }
        }
    }
}
