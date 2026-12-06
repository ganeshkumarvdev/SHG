# NammaSHG frontend review

These screenshots were captured from the built Angular application through the real disposable HTTPS Nginx/PostgreSQL stack. All visible groups, accounts, balances and payments are synthetic acceptance-test records. They are not production customer data.

- [Desktop dashboard](screenshots/dashboard-desktop.png)
- [Mobile payment records in Tamil/dark mode](screenshots/payments-mobile-tamil-dark.png)

Run/setup instructions: [frontend README](../../frontend/README.md).
Implementation and verification evidence: [frontend progress](../../planfinishfrontend.md).

The deployed stylesheet loader is CSP-safe. Runtime assertions check desktop grid/sidebar/icon sizing, mobile navigation and the actual dark background before screenshot acceptance. Financial role/scope/independence rules remain enforced by the backend.

Client UAT, real antivirus-engine acceptance, physical-device installation and production deployment approval remain release checks. These screenshots demonstrate the interface; they are not certification of every advanced financial workflow.
