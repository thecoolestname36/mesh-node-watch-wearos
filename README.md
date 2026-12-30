# Mesh Node

A Wear OS app that is a watch interface for a radio on a mesh network. It works with Meshtastic® nodes: the watch
connects straight to the radio and shows where the other nodes are, on a map picture of your own. No phone, internet
connection or server is needed.

This is an early version, and it is being built in steps. So far it can read a map file, and a debug build can read a
radio over the network and list its nodes and channels; the map screen and Bluetooth come next.

## What version 1 will do

- Pick a nearby radio and pair with it over Bluetooth.
- Show the nodes on the map, north up.
- List the nodes with their distance, and show what the radio knows about each.
- List the radio's channels, and choose which ones are shown on the map.

It sends nothing onto the mesh, and it is connected only while the app is open.

## Building

You need JDK 21 and the Android SDK with `platforms;android-37.0` and `build-tools;37.0.0`. Put the path of the SDK in
`local.properties`, which Git ignores:

```properties
sdk.dir=/home/you/Android/Sdk
```

```bash
./gradlew testDebugUnitTest   # the automatic tests
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

The app runs on Wear OS 4 and newer.

A debug build also installs "Mesh Node (network)", which reads a radio over the network instead of Bluetooth. That is for
the Wear OS simulator, which has no Bluetooth. Name the radio in `local.properties`:

```properties
radio.host=192.0.2.10
```

A radio talks to one app at a time over the network: connecting takes it over from any other.

## Setting up the radio

Your own dot comes from the radio's GPS. By default a radio takes a new position only every two minutes, so set its GPS
update interval to 10 seconds or less if you want the dot to follow you.

## Using your own map

A map is a KMZ file with one picture laid over the ground (in Google Earth: Add > Image Overlay, then save the overlay
as KMZ). Its place and rotation are used; anything else in the file is ignored. The map is built into the app. Without a
choice that is [maps/sample.kmz](maps/sample.kmz), a made-up field in the middle of the Atlantic Ocean.

Put your file in `maps/private/`, which Git ignores, and name it in `local.properties`:

```properties
map.file=maps/private/my-field.kmz
```

## Licence

GPL-3.0-or-later, see [LICENSE](LICENSE). Some files come from the Meshtastic Android app; see [NOTICE.md](NOTICE.md).

Meshtastic® is a registered trademark of Meshtastic LLC. Meshtastic software components are released under various
licenses, see GitHub for details. No warranty is provided - use at your own risk.

This project is not affiliated with or endorsed by the Meshtastic project.
