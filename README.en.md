# Órdenes

**An assistant for Android that runs entirely on the phone.** You speak or type, in Spanish or English, and it does what you ask: sets an alarm, calls someone, reads your notifications, or operates another app by touching the screen for you.

The app **has no internet permission**: on its own it cannot send anything off the phone, not even to the people who make it. Speech is transcribed by the phone's own recogniser, which is asked to work offline.

[Versión en castellano](README.md)

> **Status: experimental.** It works, but it fails often and it has been tested on one phone only. We are publishing it early and unfinished on purpose, because we want to build it with other people. What works and what does not, plainly: [docs/ESTADO.md](docs/ESTADO.md) (in Spanish).

## What we are aiming for

A complete assistant that depends on no server: one that follows a conversation, can use any app and learns from its user, with models that fit in a phone. We are still far from it. This repository is the road.

## How it works

Two models run inside the app:

- **The small model** (FunctionGemma 270M, fine-tuned by us, 293 MB) turns an order into one of the 45 actions the app performs with its own code: alarms, timers, calls, messages, settings, music, notes.
- **The screen agent** (Gemma 4 E4B, 3.7 GB) handles everything else. It reads the screen through the accessibility service and operates other apps step by step: open, tap, type, scroll, read and answer.

Around them, ordinary code decides which one takes each order, keeps track of the conversation, tries to recognise anything delicate (paying, sending, deleting, calling) so it can ask first, and stores what it learns about each person, encrypted on the phone.

## A note on language

The project is written in Spanish: identifiers, comments, tests and documents. Issues and pull requests are welcome in Spanish or English. The [glossary](GLOSSARY.md) (in Spanish) gives the project's vocabulary.

## Trying it

There is no ready-to-install build yet: you have to compile it. You need Android Studio (or JDK 21 and the Android SDK), `bash`, `curl` and a phone with Android 9 or later. The screen agent needs a phone with a lot of memory; we have only tried it on one with 12 GB.

```bash
git clone https://github.com/TecniartGalicia/ordenes.git
cd ordenes
bash herramientas/descargas.sh        # speech library and models (about 370 MB)
cd app
./gradlew testDebugUnitTest           # the tests
./gradlew assembleDebug               # the app, in app/build/outputs/apk/debug/
```

That gives you the 45 actions. The screen agent also needs its model copied to the phone: see [docs/MODELOS.md](docs/MODELOS.md).

## Contributing

You do not need to write code. What helps most right now:

1. **Try it on your phone** and tell us what happened, good or bad.
2. **Tell us which orders fail**: what you said, what it did and what you expected.
3. **Code**: new actions, fixes, other languages, other phones.

How: [CONTRIBUTING.md](CONTRIBUTING.md). Where we are heading: [docs/HOJA-DE-RUTA.md](docs/HOJA-DE-RUTA.md).

## Security

An app that can operate the whole phone must be open to inspection; that is one of the reasons the code is public. Its protections have gaps we already know about, listed in [docs/ESTADO.md](docs/ESTADO.md#seguridad-lo-que-sabemos-que-no-está-bien) (in Spanish): read them before using it with your real accounts. If you find a security problem, report it privately: [SECURITY.md](SECURITY.md).

## Licence

The code is [Apache 2.0](LICENSE). The models have their own terms: [docs/MODELOS.md](docs/MODELOS.md) and [docs/legal/LICENCIAS.md](docs/legal/LICENCIAS.md).

Made with the help of AI.
