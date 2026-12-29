# Self Control K

Self Control K is an on-device Android keyboard with English and Amharic layouts, configurable focus-word filtering, and vibration-only alerts. It includes a first-run introduction, keyboard setup guide, and a three-tab payment/settings/turn-off workspace. No accessibility service, audio assets, or external database is used.

## Build

Use JDK 17 and Android SDK Platform 35:

```sh
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions builds and publishes the debug APK as an artifact.

## Setup

Install the app, accept the first-run introduction, enable **Self Control K** in Android's input-method settings, then select it as the active keyboard. Device Admin registration is optional and can be removed in Android settings. Activation is performed once using a CBE FT transaction reference for 150 ETB and requires an internet connection during verification. The keyboard's preferences and reference-use history are stored locally.

Receipt verification loads the CBE receipt in an offscreen JavaScript-enabled WebView, with an HTTPS fetch fallback, and checks the account/receiver, 150 ETB amount, and transaction time. Screenshots are only used for on-device reference OCR and are not proof of payment. The receipt host must return the actual receipt text for verification to succeed.

The Turn Off tab requires a locally checked access key before showing controls; it does not intercept Android Settings or prevent users from managing or uninstalling the app.

## Privacy and permissions

The app uses network access only when verifying an activation reference, vibration for alerts, and a user-selected image for on-device ML Kit text recognition. Focus words, activation state, and used references stay on the device.
