# Walking through the app picture by picture

The real app, exactly as it is built, runs on an emulator on a GitHub machine, in "Look around with made-up numbers". It has no server, no key and no network. The result stands on the branch `app-shots`:

- `REPORT.md`: first what was no success (a walk that ended early or broke off, a crash, a failed step: that run is red too), then what was found, by run. `trial` and `trial-17` go first; the others start only when `trial` worked. The phones with Android 17 look for themselves whether theirs stands, and end after a few minutes if not.
- `<run>/001-….jpg`: the pictures in the order they were reached. `<run>` is the size of the Fold, the look and the letters: `closed-dark`, `closed-light`, `closed-big`, `open-dark`, `open-light`, in parts (`-1`, `-2`, …, each at most 60 minutes); `first-dark`, `first-light`, `first-big`, `first-open`, `first-open-light` (the first setup and the guided start from one end to the other: every step, every thing in it; red when something does not stand there); `life` (folding, turning, away and back), `closed-17…` and `life-17` (the same on Android 17, the others run on 16) and `monkey-…` (random touches).
- What breaks in Android itself on the emulator is said apart from the app: "of Android" in the report, and `<run>/android-fell.txt`, the whole log around its first fall. The app is then started again and the walk goes on. When the walk itself goes back out of the app, that is counted apart.
- `<run>/report.json`: for each picture `path`, the touches that lead there from the start. That is how to walk along: read the path, look at the picture, touch the next one.

To see it: `git fetch origin app-shots`, then `git archive FETCH_HEAD | tar x -C SOME_FOLDER`.

Not in the pictures, because made-up numbers do not open them: the lock, the page to enter a key, and forms and cards that belong to a connected Axiom.

It starts by hand (Actions, "shots") or when something in this folder changes. Nothing here becomes part of the app.

The phones start by themselves only when something in `app/shots/` changes. After a change of the app alone, touch a file here (or start the workflow `shots` by hand).
