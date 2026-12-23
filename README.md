# Axiom for Android

A native Android app for people who run their own Axiom, a personal trading bot. Early test version: one screen with made-up numbers, and a list
that shows whether connecting, notifications, the fingerprint and updates work on a phone.

- One app for everybody. It knows no server, no account and no person: it is connected to one's own Axiom by a one-time code from there.
- It never holds an exchange key. What moves money is confirmed in Telegram.
- Built here by GitHub from this code (`.github/workflows/app.yml`), unsigned. It is signed elsewhere; the key is not on GitHub. Finished files are on the
  branch `releases`, with their checksums.

Kotlin and Jetpack Compose, Android 9 or newer. Typeface: Geist (SIL Open Font License, `app/android/app/src/main/assets/geist-OFL.txt`).

Not financial advice, no warranty.
