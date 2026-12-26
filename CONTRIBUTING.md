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

## Send an idea or a patch

[Suggest a feature](https://github.com/Daronely/jx-connect/issues/new?template=idea.yml) or [report a bug](https://github.com/Daronely/jx-connect/issues/new?template=bug.yml) in English, Persian or Russian. Describe one task, which device initiates it and what the other device should show. A useful Windows proposal explains what still works when the computer sleeps.

For documentation updates keep [English](README.md), [Persian](README.fa.md) and [Russian](README.ru.md) aligned. Check the right-to-left layout, local links and images in GitHub's rendered view. Use synthetic data in every example. Label concept art and keep experimental work separate from the [download guide](docs/RELEASES.md).

## Test browser changes

Install Python, Node, Chromium on PATH and the Python packages `playwright` and `cryptography`. Install the Playwright WebKit runtime with `python -m playwright install webkit`. From the repository root run

```sh
node protocol/tests/inbox-web.cjs
node protocol/tests/relay.mjs
python protocol/tests/hosted.py
JX_BROWSER=webkit python protocol/tests/hosted.py
git diff --check
```

Use one primary release label per pull request. Choose `pairing`, `android`, `web-app`, `installer`, `bug`, `documentation` or `translation` for the [generated release notes](.github/release.yml). Keep the previous tag and asset hashes when publishing a web-only change.
