# Contributing to JX Connect

[Roadmap](future.md) · [Development guide](AGENTS.md) · [Tested releases](history.md)

<div dir="rtl">

برای گزارش باگ، نسخهٔ برنامه و سیستم‌عامل، مسیر تکرار خطا، نتیجهٔ مورد انتظار و نتیجهٔ واقعی را بنویس. شماره، نام مخاطب، متن پیام، تصویر QR، لینک خصوصی یا فایل امضا را ارسال نکن. برای رابط فارسی حرکت برگشت از چپ به راست است.

</div>

## Choose a change

1. Read the [license](LICENSE) and [current handoff](docs/HANDOFF.md). Pick one reproducible issue or one roadmap item.
2. Fork the repository and create a branch. Keep the fork clearly attributed to JX Connect. Preserve third-party notices.
3. Add a test with synthetic data. For interface changes, check 375 × 667, light and dark appearance, English and Persian, and the rightward swipe.
4. Run the relevant [checks](AGENTS.md#verification). Open a pull request describing the behavior, devices tested, permissions affected and remaining uncertainties.

By submitting an original contribution, you agree to license that contribution under the [JX Connect License 1.0](LICENSE). Identify any external code and its license before including it.

## Report a problem

A useful report includes the Lite version, web version, operating systems, connection type, exact steps, expected behavior and observed behavior. For example, “After I return from Android Settings the checkbox stays blank, but the paired phone can use the feature.”

Keep logs and screenshots free of personal data, tokens, private addresses and QR codes. Use GitHub private vulnerability reporting if enabled for the repository. Do not post sensitive details in a public issue.
