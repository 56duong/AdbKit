# AdbKit

AdbKit is an Android app for managing and controlling other Android devices over wireless ADB, with no computer needed for everyday use.

## Preview

| Remote | System | Console | Apps |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/remote.png" width="200" alt="Remote screen"> | <img src="docs/screenshots/system.png" width="200" alt="System screen"> | <img src="docs/screenshots/console.png" width="200" alt="Console screen"> | <img src="docs/screenshots/apps.png" width="200" alt="Apps screen"> |

## Features

**Connection**
* Connect by IP, or IP:port (default port 5555)
* Save devices by name and connect with one tap
* Optional auto-connect when the app opens
* Lost connection detection

**Remote**
* D-pad, Home, Back, Recents, Power and media keys
* Send text to the focused field (unaccented English characters only)
* Send files to the device's `Download` folder
* Editable Quick Launch buttons for apps and shell commands

**System**
* Brightness, volume and auto-rotate
* Wi-Fi, Bluetooth and Airplane Mode
* Private DNS (Android 9+)
* Screenshot (saved on the connected device), reboot and developer options
* Device information

**Console**
* Shell with command history and quick commands
* Logcat with level, package, tag and text filters

**Apps**
* Search and filter installed apps
* Launch, stop, clear data, disable, enable and uninstall
* Add an app to Quick Launch
* Install APKs from a URL or a local file

Some actions depend on the device's Android version and manufacturer.

## Getting started

1. On the target device, turn on **Developer options** and **USB debugging**.
2. Connect it to a computer once and run `adb tcpip 5555`. You may need to repeat this after a reboot.
3. Put both devices on the same network.
4. Open AdbKit, enter the target's IP address and tap **Connect**.
5. Tap **Allow** on the target device when asked.

Pairing through Android 11+ **Wireless debugging** is not supported yet.

## Security

ADB over port 5555 is not encrypted. Use it only on networks you trust, and turn it off when you finish (run `adb usb` from a computer, or reboot the device).

## Privacy

AdbKit has no accounts, ads or analytics, and sends no data to the developer. See the [Privacy Policy](https://github.com/56duong/privacy-policy/blob/main/ADBKIT_PRIVACY_POLICY.md).

## Credits

ADB protocol implementation: [AdbLib](https://github.com/cgutman/AdbLib) by Cameron Gutman, under the BSD-3-Clause license.

## License

MIT License