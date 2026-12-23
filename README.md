# Axiom for Android

<picture><source media="(prefers-color-scheme: dark)" srcset="brand/name-night.svg"><img src="brand/name-paper.svg" alt="Axiom" height="56"></picture>

A native Android app for people who run their own Axiom, a personal trading bot: the account, its line beside only
Bitcoin, the positions with their charts, bots, pots, money, how each thing works, and notifications. Until it is connected it shows made-up numbers.

- One app for everybody. It knows no server, no account and no person: it is connected to one's own Axiom by a one-time code from there.
- It never holds an exchange key and cannot withdraw. Every action shows a card first; the owner's finger signs exactly that card, with a key that never
  leaves the phone, and one's own server checks it and does it. Without a fingerprint the yes comes in Telegram.
- Built here by GitHub from this code (`.github/workflows/app.yml`), unsigned. It is signed elsewhere; the key is not on GitHub. Finished files are on the
  branch `releases`, with their checksums.

Kotlin and Jetpack Compose, Android 9 or newer. Typeface: Geist (SIL Open Font License, `app/android/app/src/main/assets/geist-OFL.txt`).

Not financial advice, no warranty.
