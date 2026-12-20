# ParkPay

Made with ❤️ (and mild frustration at surprise credit card bills) by **Thamizh**.

> Park your cash before the credit card bill lands — privately, offline, and stress-free.

<p align="left">
  <a href="https://github.com/thamizhcipher/ParkPay/releases/latest">
    <img src="https://img.shields.io/badge/Download_APK-Latest_Release-2EA043?style=for-the-badge&logo=android&logoColor=white" alt="Download Latest APK" />
  </a>
</p>

<sub>First time installing? See <a href="#how-to-install-takes-1-minute">How to Install</a> (includes the quick Play Protect tip).</sub>
---

## The Problem We All Know Too Well

Picture this:
- You swipe your card for coffee, groceries, Zomato, and that *"totally necessary"* online order.
- Everything feels free right now because the money hasn't actually left your bank account yet.
- Then the bill arrives on the 4th… and suddenly your salary disappears faster than it arrived.

Most apps that try to help either ask for your **bank login**, scan your **entire SMS inbox**, or upload your **spending alerts to someone else's cloud**. No thanks.

## The ParkPay Solution

ParkPay flips the script with one simple habit:

1. **You swipe your card** → ParkPay quietly catches the new bank alert right on your phone (or you add it manually in 2 seconds).
2. **You group spends by billing cycle** → No mental math, no mixing up last month's bill with this month's ongoing spends.
3. **You "set aside" the cash** → Move money into your savings / set-aside account at your own pace (all at once, or a little at a time — partial set-asides work too).
4. **Bill due day hits** → You smile, pay it in full, and tap **Mark paid**. Zero panic. Zero surprises.

And the best part? **Your data never leaves your phone.** Ever.

---

## Screenshots

<p align="center" style="margin: 1em">
  <img src="https://github.com/user-attachments/assets/5490704b-9982-4570-bda0-eca0e066877e" alt="ParkPay screenshot 1" width="200" />
  <img src="https://github.com/user-attachments/assets/1d89a7c2-4c77-4156-92bc-b63a5746d009" alt="ParkPay screenshot 2" width="200" />
  <img src="https://github.com/user-attachments/assets/89300864-f83c-411d-ab10-f632af686da8" alt="ParkPay screenshot 3" width="200" />
  <img src="https://github.com/user-attachments/assets/7ba7ea4c-365d-4b44-891e-675f99d6ef65" alt="ParkPay screenshot 4" width="200" />
</p>

<p align="center"><sub>Tap any screenshot to view full size.</sub></p>

---

## Why You Can Actually Trust It

- **Zero internet access (`NO INTERNET`):** Literally enforced by Android. ParkPay couldn't upload your data even if it wanted to.
- **No inbox snooping (`NO READ_SMS`):** It never reads your old messages or OTP history. It only listens for new credit-card alerts as they arrive, extracts just the amount/merchant/last-4 in memory, and throws the raw text away immediately.
- **Encrypted on-device:** Stored locally with SQLCipher-encrypted Room storage.
- **Your backups stay yours:** Export/restore a local `.json` backup whenever you switch phones.
- **Chill, useful reminders:**
  - Due-date nudges at **7 days before (11:00 AM)**, **3 days before (9:30 PM)**, **1 day before (11:00 AM)**, and **1 day overdue (9:30 PM)** — and only if cash is still left to set aside.
  - One-time heads-up if a new SMS couldn't match a card so you can assign it quickly.

---

## How to Install (Takes ~1 Minute)

Grab the latest pre-signed **`app-release.apk`** from the **Releases** page on GitHub — no coding, no setup, nothing to build.

### 1. Download the APK
Open this repo's **Releases** page on your Android phone and tap **`app-release.apk`**.

### 2. Allow installs from your browser / Files app
Tap the downloaded file. If Android asks, tap **Settings** → turn on **Allow from this source**, then head back.

### 3. Pause Google Play Protect for 10 seconds *(only if blocked)*
You might see *"App blocked to protect your device"* or an *"Unrecognized app"* pop-up. Don't worry — here's why:

> **Why does this happen? Is it safe?**
> Google Play Protect automatically warns or blocks **any** app downloaded outside the Play Store that asks for `RECEIVE_SMS` (even clean, open-source, properly signed ones). It's just a blanket anti-fraud rule.
> Because ParkPay has **zero internet permission** and **no `READ_SMS`**, it can't read your old messages or send anything off your phone. You can verify that yourself in **Android App Info → Permissions** — and all the code is right here in the open.

To get past it:
1. Open **Google Play Store** → tap your **profile icon** (top right) → **Play Protect**.
2. Tap the **Settings gear icon** (top right).
3. Temporarily toggle off **Scan apps with Play Protect**.
4. Install **`app-release.apk`**.
5. **Flip "Scan apps with Play Protect" right back ON.**

### 4. Allow SMS permission on Android 13+ *(if it looks greyed out)*
Android hides sensitive permissions for sideloaded apps by default:
1. Go to **Settings → Apps → ParkPay** (App info).
2. Tap **⋮** (top right) → **Allow restricted settings**.
3. Go to **Permissions → SMS → Allow**.
4. Jump back into ParkPay and toggle on **Incoming SMS capture**.

*(Not a fan of SMS permissions? Totally cool — manual entry works great on its own.)*

---

## Updating Later

Whenever a new version drops on **Releases**, just download the new `app-release.apk` and install it **right over** the existing app. **Don't uninstall first** — installing on top keeps all your cards, cycles, and set-asides safe.

---

## Spot a Bug or a Funky Bank SMS?

Every bank writes SMS alerts differently, so your feedback makes ParkPay better for everyone:

- **Right inside the app:** **Cards → Report a bug** opens your email app with basic app/Android version info pre-filled (no transaction or SMS data included).
- **Email me directly:** [thamizhbharathi22@gmail.com](mailto:thamizhbharathi22@gmail.com)
- **GitHub Issues:** Open an issue with what happened *(just mask any real card digits or personal info before pasting a sample SMS)*.

---

## For Curious Devs (Optional)

Normal users can skip straight past this — just download `app-release.apk` from Releases.

If you want to poke around the code or build it yourself (**JDK 21** + Android SDK API 36):

```powershell
# Run unit & integration tests
.\gradlew.bat :core-domain:test :app:testDebugUnitTest --no-daemon --no-build-cache --no-parallel

# Run release lint & build the APK
.\gradlew.bat :app:lintRelease :app:assembleRelease --no-daemon --no-build-cache --no-parallel
```

*(Official updates are signed with a private local `keystore.properties`, which stays safely out of Git via `.gitignore`.)*

---

Made with ❤️ (and mild frustration at surprise credit card bills) by **Thamizh**.
