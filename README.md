# Self Control K

Self Control K is an on-device Android keyboard with English and Amharic layouts, configurable focus-word filtering, and vibration-only alerts. No accessibility service, audio assets, or external database is used.

## Build

Use JDK 17 and Android SDK Platform 35:

```sh
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions builds and publishes the debug APK as an artifact.

## Setup

Install the app, enable **Self Control K** in Android's input-method settings, then select it as the active keyboard. Activation is performed once using a transaction reference and requires an internet connection during verification. The keyboard's preferences and reference-use history are stored locally.

The current receipt verifier accepts only structured JSON responses from the configured HTTPS host paths containing an exact receiver, amount, and recent timestamp. The supplied host/path patterns are not documented receipt APIs; verification therefore fails closed unless the provider actually returns that data. Do not treat screenshot OCR as proof of payment.

## Privacy and permissions

The app uses network access only when verifying an activation reference, vibration for alerts, and a user-selected image for on-device ML Kit text recognition. Focus words, activation state, and used references stay on the device.
