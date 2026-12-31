# Mesh Node

A Wear OS app that is a watch interface for a radio on a mesh network. It works with Meshtastic® nodes: the watch
connects straight to the radio and shows where the other nodes are, on a topographic map or on a map picture of your own.
No phone or server is needed, and the internet only once for each place, to save its map.

This is an early version, and it is being built in steps. Everything below works in the Wear OS simulator, also pairing
over Bluetooth with a simulated radio. It has not run on a real watch yet.

## What it does

- **Choose radio**: the app looks for radios nearby. Pick yours and type the PIN that it shows; you do that only once. To
  change to another radio later, press "Radio" in the list of nodes. A radio talks to one app at a time over Bluetooth, so
  disconnect the phone first.
- **Map**: your nodes on your own picture of the field, north up, with your radio in the middle. Turn the bezel or
  pinch to zoom, and drag to look around. Tap a node to read about it, or anywhere else to go back to yourself. Every node
  shows the age of its position, and one that has not reported for six minutes is drawn faintly.
- **Save map**: when there is no map of where you are, the app asks whether to save one. It fetches a detailed map of about
  two miles, and two rougher ones around it. To prepare for another place, zoom out, drag to it and press "Save map" there.
  Saved maps stay on the watch and work offline.
- **Chat**: the messages of each channel and direct messages, and a button to write one with the keyboard of the watch or by
  speaking, if your watch offers that. You see the text once more before it is sent. "Passed on" means that another node was
  heard repeating it, "Delivered" that the receiver of a direct message confirmed it. A direct message is always encrypted
  for its receiver. To write the first one, open the node. The watch keeps the last 200 messages.
- **Nodes**: every node, nearest first, with its distance, battery, signal and hops.
- **Channels**: whether each channel's key is private and whether your radio shares its location there, with a switch that
  says whether the map and the node list show it.

A radio does not remember on which channel a position came in. The app does, from the moment it first hears it. So when a
channel is switched off, nodes whose channel is not known yet are hidden as well.

It is connected only while the app is open, and it puts nothing onto the mesh but the messages that you write. A radio hands
each message to one app only: what the watch receives does not reach your phone, and the other way around.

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

The app runs on Wear OS 4 and newer. It is made for the Galaxy Watch6 Classic, and for the Galaxy Watch5 (44 mm), which has
to be updated first when it is new: it was sold with Wear OS 3.

A debug build also installs "Mesh Node (network)", which reads a radio over the network instead of Bluetooth. That is for
the Wear OS simulator, whose Bluetooth does not reach real radios. Name the radio in `local.properties`:

```properties
radio.host=192.0.2.10
```

A radio talks to one app at a time over the network: connecting takes it over from any other.

## Setting up the radio

Your own dot comes from the radio's GPS. By default a radio takes a new position only every two minutes, so set its GPS
update interval to 10 seconds or less if you want the dot to follow you.

## Maps

**Saved on the watch**: "USGS Topo" from
[The National Map](https://www.usgs.gov/programs/national-geospatial-program/national-map) of the U.S. Geological Survey,
with contours, trails, roads and water. It is in the public domain and covers the United States only. The app asks the
server only when you save a map, and the server then learns roughly which area you want.

**Built into the app**: one picture of your own, such as the plan of a playing field. It is drawn over the topographic map.
It is a KMZ file with one picture laid over the ground (in Google Earth: Add > Image Overlay, then save the overlay as KMZ).
Its place and rotation are used; anything else in the file is ignored. Without a choice that is
[maps/sample.kmz](maps/sample.kmz), a made-up field in the middle of the Atlantic Ocean. Put your file in `maps/private/`,
which Git ignores, and name it in `local.properties`:

```properties
map.file=maps/private/my-field.kmz
```

## Licence

GPL-3.0-or-later, see [LICENSE](LICENSE). Some files come from the Meshtastic Android app; see [NOTICE.md](NOTICE.md).

Meshtastic® is a registered trademark of Meshtastic LLC. Meshtastic software components are released under various
licenses, see GitHub for details. No warranty is provided - use at your own risk.

This project is not affiliated with or endorsed by the Meshtastic project.
