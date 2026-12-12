// Copyright (c) 2026 Moh-F. All rights reserved. Proprietary source-available license, see LICENSE.
// Settings window for permanent access: code, password, control, on/off.
using System;
using System.Drawing;
using System.Globalization;
using System.Windows.Forms;

namespace DeviceAgent.PcHelper
{
    sealed class UnattendedForm : Form
    {
        readonly Label state = new Label { AutoSize = true, Font = new Font("Segoe UI", 10f) };
        readonly Label code = new Label { AutoSize = true, Font = new Font("Segoe UI", 26f, FontStyle.Bold), ForeColor = Color.FromArgb(0x0e, 0x74, 0x90) };
        readonly TextBox pw1 = new TextBox { UseSystemPasswordChar = true, Width = 260 }, pw2 = new TextBox { UseSystemPasswordChar = true, Width = 260 };
        readonly CheckBox ctl = new CheckBox { AutoSize = true };
        readonly Button on = new Button { AutoSize = true }, off = new Button { AutoSize = true }, renew = new Button { AutoSize = true }, close = new Button { AutoSize = true };
        readonly Action<UnattendedConfig> apply;
        UnattendedConfig cfg;

        public UnattendedForm(UnattendedConfig cfg, Action<UnattendedConfig> apply)
        {
            this.cfg = cfg; this.apply = apply;
            Text = "Device Agent · " + T.Get("uTitle");
            FormBorderStyle = FormBorderStyle.FixedDialog; MaximizeBox = MinimizeBox = false; StartPosition = FormStartPosition.CenterScreen;
            AutoSize = true; AutoSizeMode = AutoSizeMode.GrowAndShrink; Padding = new Padding(16);
            if (CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "ar") { RightToLeft = RightToLeft.Yes; RightToLeftLayout = true; }
            var f = new FlowLayoutPanel { FlowDirection = FlowDirection.TopDown, AutoSize = true, WrapContents = false };
            f.Controls.Add(new Label { Text = T.Get("uIntro"), MaximumSize = new Size(420, 0), AutoSize = true });
            f.Controls.Add(state);
            f.Controls.Add(code);
            f.Controls.Add(new Label { Text = T.Get("uPw"), AutoSize = true, Margin = new Padding(0, 10, 0, 0) });
            f.Controls.Add(pw1);
            f.Controls.Add(new Label { Text = T.Get("uPw2"), AutoSize = true });
            f.Controls.Add(pw2);
            ctl.Text = T.Get("uCtl"); ctl.Checked = cfg.Control; f.Controls.Add(ctl);
            var row = new FlowLayoutPanel { AutoSize = true, Margin = new Padding(0, 12, 0, 0) };
            on.Text = T.Get("uOn"); off.Text = T.Get("uOff"); renew.Text = T.Get("uNew"); close.Text = T.Get("uClose");
            row.Controls.AddRange(new Control[] { on, off, renew, close });
            f.Controls.Add(row);
            Controls.Add(f);
            on.Click += (s, e) => Enable();
            off.Click += (s, e) => { cfg.Enabled = false; apply(cfg); Refresh2(); };
            renew.Click += (s, e) => { try { Unattended.NewCode(cfg); apply(cfg); } catch (Exception ex) { MessageBox.Show(T.Get("uNet") + "\n" + ex.Message); } Refresh2(); };
            close.Click += (s, e) => Close();
            Refresh2();
        }

        void Enable()
        {
            bool hasPw = cfg.Hash.Length > 0;
            if (pw1.Text.Length > 0 || !hasPw)
            {
                if (pw1.Text.Length < 8) { MessageBox.Show(T.Get("uShort")); return; }
                if (pw1.Text != pw2.Text) { MessageBox.Show(T.Get("uMismatch")); return; }
                Unattended.SetPassword(cfg, pw1.Text);
            }
            cfg.Control = ctl.Checked;
            try { if (cfg.Code.Length == 0 || Unattended.Key(cfg).Length == 0) Unattended.NewCode(cfg); }
            catch (Exception ex) { MessageBox.Show(T.Get("uNet") + "\n" + ex.Message); return; }
            if (Unattended.FindBrowser() == null) { MessageBox.Show(T.Get("uNoBrowser")); return; }
            cfg.Enabled = true;
            apply(cfg);
            pw1.Text = pw2.Text = "";
            Refresh2();
        }

        void Refresh2()
        {
            state.Text = cfg.Enabled ? "● " + T.Get("uIsOn") : "○ " + T.Get("uIsOff");
            state.ForeColor = cfg.Enabled ? Color.FromArgb(0xb9, 0x1c, 0x1c) : Color.DimGray;
            code.Text = cfg.Code.Length == 9 ? cfg.Code.Substring(0, 3) + " " + cfg.Code.Substring(3, 3) + " " + cfg.Code.Substring(6) : "— — —";
            off.Enabled = cfg.Enabled;
            on.Text = cfg.Enabled ? T.Get("uSave") : T.Get("uOn");
        }
    }
}
