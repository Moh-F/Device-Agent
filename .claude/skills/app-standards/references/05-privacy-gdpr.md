# Privacy and GDPR (owner lives in Germany; EU law applies)

Default posture: privacy by design and by default. This is engineering guidance, not legal advice; have a lawyer review before commercial launch.

- Data minimization: collect nothing by default. No analytics, no ad SDKs, no fingerprinting, no advertising IDs. Update check sends no personal data.
- If a feature needs data: document purpose, legal basis (consent / contract), retention, and provide in-app export and delete.
- Consent: opt-in, granular, not pre-ticked, withdrawable at any time in settings. No dark patterns.
- Third-party SDKs: avoid; if used, EU-hosted and listed in the privacy policy. Prefer self-hosted.
- Storage: local only; encrypt sensitive data (flutter_secure_storage / Keystore). No secrets in repo or logs.
- Network: HTTPS only (cleartext only for LAN log viewer, documented). Certificate validation always on.
- Legal pages in-app and in store listings: Datenschutzerklaerung (privacy policy), Impressum (mandatory in Germany for commercial/public apps, with provider contact data), open-source licenses page (`showLicensePage`).
- Children: do not target under-16 without parental consent flow unless discussed.
- Store requirements: Play Data Safety form, Apple privacy nutrition labels, accurate to actual behavior.
- Accessibility law context: EU Accessibility Act applies to many consumer products from June 2025; follow 02-branding-ui accessibility rules.
- Provide `PRIVACY.md` template in each repo: what is collected (nothing), permissions and why.
