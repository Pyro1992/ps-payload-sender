# PS4/PS5 Payload Sender

Small Android app that sends a payload (`.elf`, `.bin`) to a PS4 or PS5 over the local network, like `nc <ip> <port> < file` or NetCat GUI on a PC.

[**Download the latest APK**](https://github.com/Pyro1992/ps-payload-sender/releases/latest) · Android 8.0 or newer · no root · English and German

<p align="center">
  <img src="docs/screenshot.png" width="300" alt="PS4/PS5 Payload Sender: IP address and port, selected payload, favourite slots and send buttons">
</p>

## Features

- Shows connection, transfer progress and a clear error if something fails
- Finds the console: searches the local network for the loader port
- Six slots for your favourite payloads, which can also be sent one after another with a pause
- Optional payload folder: all `.elf` and `.bin` files in it, including subfolders, are listed in the app
- Remembers IP address, port and the last payload
- Clears a slot by itself when its file has been deleted from the storage
- Works on Wi-Fi without internet access
- Shows text output that the payload sends back
- Built-in updater: checks the GitHub releases once a day and on request in the settings

## Usage

1. Install the APK (allow installation from unknown sources).
2. Start the payload/ELF loader on the console. The phone must be in the same network.
3. Enter the console's IP address and the loader's port. The default is `9021` (common for PS5 ELF loaders); PS4 loaders often use `9020`.
4. Choose a payload and tap **Send payload**.

Tap a slot to select its payload, long press to replace or clear it, or to delete the file from the storage. Long pressing a file in the folder list or the selected payload also deletes it, after a confirmation. The payload folder is set with the gear button. Android usually does not allow the Download folder itself, so use a subfolder such as `Download/Payloads`.

"Done" means that all data was sent. It does not confirm that the payload started. The app contains no payloads or exploits.

## Deutsch

Kleine Android-App, die Payloads (`.elf`, `.bin`) über das lokale Netz an eine PS4 oder PS5 sendet. APK installieren, Loader auf der Konsole starten, IP-Adresse und Port eintragen, Payload auswählen und senden. Sechs Plätze für Favoriten: tippen = auswählen, lange drücken = ändern oder die Datei ganz löschen. Über das Zahnrad lässt sich ein fester Payload-Ordner einstellen.

## Building

Plain Java, no Gradle: `ANDROID_BUILD=/path/to/jdk-and-sdk ./build.sh`. See the comments in `build.sh`.

## License

[MIT](LICENSE)
