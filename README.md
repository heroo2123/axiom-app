<div align="center">

<picture><source media="(prefers-color-scheme: dark)" srcset="brand/name-night.svg"><img src="brand/name-paper.svg" alt="Axiom" height="64"></picture>

**The Android app for people who run their own Axiom, a personal trading program on their own server.**

[Install](#install) · [Connect](#connect) · [Start something, or not](#start-something-or-not) · [Look around first](#look-around-first) · [Security](#security) · [How it is built](#how-it-is-built)

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/pictures/app-hero-dark.webp"><img src="docs/pictures/app-hero-light.webp" width="100%" alt="The app's first page on an unfolded and on a folded phone, with made-up numbers: the whole account, its loans and what is left after them, its line beside only Bitcoin, open positions"></picture>

<sub>Every number in the pictures on this page is made up. They are photos and drawings of app 0.29.</sub>

</div>

## What it is

It shows everything you own with your loans, your positions, bots, pots and results, and you act from it. It is one app for everybody: it knows no server, no account and no person until you connect it to your own Axiom.
It does not trade by itself, and without an Axiom of your own it only shows made-up numbers. Axiom itself is not public.

## Every action shows a card first

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/pictures/app-act-dark.webp"><img src="docs/pictures/app-act-light.webp" width="100%" alt="Three screens: a position with its stop and target, a card that asks before anything happens, and the answer how it ended"></picture>

The card says what will happen. Your finger is the yes, and then you see how it ended.

## Install

**The usual way:** in Telegram send `/app` to your own Axiom. The first time it sends you the file: open it and tap *Install*. With a phone already connected `/app` shows a page instead; for another phone tap *New phone* there. An installed app updates itself: in the app *Settings*, *Update*.

**From here:**

1. Open the branch [releases](https://github.com/heroo2123/axiom-app/tree/releases) and take the newest `axiom-….apk`. You need Android 9 or newer.
2. Compare its checksum with `SHA256SUMS` beside it: `sha256sum axiom-….apk` on Linux, `shasum -a 256 axiom-….apk` on a Mac, `Get-FileHash axiom-….apk` on Windows.
3. Open the file on the phone. Android asks once whether your browser or Telegram **may install unknown apps**: allow it, install, and take the permission back afterwards if you like. Samsung's *Auto Blocker* must be off for the moment.

Every version is signed with one certificate. `apksigner verify --print-certs` must show this SHA-256:

```
6a91b4ee260f3df657fdbe8adf04b09122204b1f49df6541a85577093462c810
```

Take the app only from here or from your own Axiom, never from a shop or from somebody else.

## Connect

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/pictures/app-connect-dark.webp"><img src="docs/pictures/app-connect-light.webp" width="100%" alt="Three screens: connect the app, compare two words with the message in Telegram, and your account"></picture>

1. In Telegram send `/app` to your Axiom and tap **Connect this phone**. The button works once, for ten minutes.
2. The app shows two words. They must be the same as in the message: **Yes, the same words**. Other words: **No, disconnect**.
3. Your finger, and your account is there. If the button does not open the app: **Copy the code** in Telegram, then **Paste the code** in the app.

## Start something, or not

<picture><source media="(prefers-color-scheme: dark)" srcset="docs/pictures/app-setup-dark.webp"><img src="docs/pictures/app-setup-light.webp" width="100%" alt="Three screens: the first setup shows everything on the account and the loans, then Axiom is watching and nothing trades, and the guided start asks what you want"></picture>

A new Axiom begins with a setup of seven short steps. It shows your account and what Axiom can do, and starts nothing.
What Axiom shall do for you, you choose in the **Guided start**: right away, on any other day from the menu, or never.

## Look around first

Tap **Look around with made-up numbers** on the first page. Nothing is connected, and nothing can be bought or sold.

## Security

The app never holds an exchange key and cannot withdraw money. Your fingerprint signs exactly the card you see, with a key that never leaves the phone, and your own server checks it before it does anything; without a fingerprint the yes comes in Telegram.
A lost phone is removed in Telegram with `/app`, and from then on it can read nothing.

## How it is built

- Kotlin and Jetpack Compose. The code is in [`app/android`](app/android).
- GitHub builds it from this code ([app.yml](.github/workflows/app.yml)), unsigned. It is signed elsewhere; the signing key is not on GitHub.
- Finished files, their checksums and the commit each was built from are on the branch [releases](https://github.com/heroo2123/axiom-app/tree/releases).
- Typeface: Geist, SIL Open Font License ([text](app/android/app/src/main/assets/geist-OFL.txt)).

Trading can lose money. This is no financial advice, and there is no warranty.
