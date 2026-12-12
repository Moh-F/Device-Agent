// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// The helper's pointer on this computer's screen: the same coloured arrow + name as the control pages.
// Click-through, never takes focus, and (Windows 10 2004+) left out of the screen capture so the helper does not see it twice.
using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Runtime.InteropServices;
using System.Windows.Forms;

namespace DeviceAgent.PcHelper
{
    sealed class Overlay : Form
    {
        string label = "";
        Color color = Color.FromArgb(0x22, 0xd3, 0xee);
        bool arrow = true;
        readonly Timer hideT = new Timer { Interval = 4000 };
        static readonly Color Key = Color.FromArgb(1, 2, 3);

        public Overlay()
        {
            FormBorderStyle = FormBorderStyle.None;
            ShowInTaskbar = false;
            TopMost = true;
            StartPosition = FormStartPosition.Manual;
            BackColor = Key; TransparencyKey = Key;
            Size = new Size(260, 64);
            DoubleBuffered = true;
            hideT.Tick += (s, e) => { hideT.Stop(); Hide(); };
        }

        protected override bool ShowWithoutActivation => true;
        protected override CreateParams CreateParams
        {
            get
            {
                var cp = base.CreateParams;
                cp.ExStyle |= 0x80000 | 0x20 | 0x80 | 0x8000000 | 0x8; // LAYERED | TRANSPARENT | TOOLWINDOW | NOACTIVATE | TOPMOST
                return cp;
            }
        }

        protected override void OnHandleCreated(EventArgs e)
        {
            base.OnHandleCreated(e);
            try { SetWindowDisplayAffinity(Handle, 0x11); } catch { } // WDA_EXCLUDEFROMCAPTURE
        }

        /// <summary>Shows the pointer at p. arrow=false: the real cursor is moved by the helper, so only the name is drawn beside it.</summary>
        public void ShowAt(Point p, string name, string hex, bool withArrow, bool autoHide)
        {
            if (name != label || withArrow != arrow || hex != null && ParseColor(hex) != color)
            {
                label = name ?? ""; arrow = withArrow;
                if (hex != null) color = ParseColor(hex);
                Invalidate();
            }
            if (!Visible) Show();
            SetWindowPos(Handle, (IntPtr)(-1), p.X - 2, p.Y - 2, 0, 0, 0x0001 | 0x0010 | 0x0040); // NOSIZE | NOACTIVATE | SHOWWINDOW, HWND_TOPMOST
            hideT.Stop();
            if (autoHide) hideT.Start();
        }

        public void HidePointer() { hideT.Stop(); if (Visible) Hide(); }

        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics;
            g.SmoothingMode = SmoothingMode.None; // a colour key needs hard edges
            float s = DeviceDpi / 96f;
            using (var fill = new SolidBrush(color))
            using (var pen = new Pen(Color.Black, 2 * s) { LineJoin = LineJoin.Round })
            {
                if (arrow)
                {
                    var pts = new[] { P(1.5f, 1.5f, s), P(1.5f, 25.5f, s), P(8, 19.5f, s), P(12.8f, 29, s), P(16.6f, 27.1f, s), P(11.9f, 17.9f, s), P(20.5f, 17.9f, s) };
                    g.FillPolygon(fill, pts);
                    g.DrawPolygon(pen, pts);
                }
                if (label.Length > 0)
                {
                    using (var f = new Font("Segoe UI", 9f, FontStyle.Bold))
                    {
                        var sz = g.MeasureString(label, f);
                        var r = new RectangleF(16 * s, 24 * s, sz.Width + 12 * s, sz.Height + 4 * s);
                        using (var path = Round(r, r.Height / 2))
                        {
                            g.FillPath(fill, path);
                            using (var thin = new Pen(Color.Black, 1.5f * s)) g.DrawPath(thin, path);
                        }
                        using (var tb = new SolidBrush(Color.FromArgb(0x0b, 0x12, 0x20)))
                            g.DrawString(label, f, tb, r.X + 6 * s, r.Y + 2 * s);
                    }
                }
            }
        }

        static PointF P(float x, float y, float s) => new PointF(x * s, y * s);
        static GraphicsPath Round(RectangleF r, float rad)
        {
            var p = new GraphicsPath();
            float d = rad * 2;
            p.AddArc(r.X, r.Y, d, d, 90, 180);
            p.AddArc(r.Right - d, r.Y, d, d, 270, 180);
            p.CloseFigure();
            return p;
        }

        public static Color ParseColor(string hex)
        {
            try { if (hex != null && hex.Length == 7 && hex[0] == '#') return Color.FromArgb(Convert.ToInt32(hex.Substring(1), 16) | unchecked((int)0xFF000000)); } catch { }
            return Color.FromArgb(0x22, 0xd3, 0xee);
        }

        [DllImport("user32.dll")] static extern bool SetWindowDisplayAffinity(IntPtr hWnd, uint affinity);
        [DllImport("user32.dll")] static extern bool SetWindowPos(IntPtr hWnd, IntPtr after, int x, int y, int cx, int cy, uint flags);
    }
}
