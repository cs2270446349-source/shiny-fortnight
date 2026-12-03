# Ninebot BLE Reader

Android BLE scanner and JSON credential viewer.

## Build

The GitHub Actions workflow in `.github/workflows/android.yml` builds a debug APK. Open the Actions tab, select the workflow, and download the `NinebotBleReader-debug-apk` artifact after a successful run.

## Scope

This app scans nearby BLE advertisements and displays imported JSON fields. It does not extract credentials from another app's private storage or implement Ninebot authenticated commands.
