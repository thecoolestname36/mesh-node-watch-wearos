# Mesh Node

**See your mesh on your wrist.** Mesh Node is a Wear OS app that works with Meshtastic® nodes. Your watch connects straight to
your radio over Bluetooth and shows where everybody is, on a map that works offline. You can read and write messages too. No
phone, server or account is needed.

> **Early version.** Everything described here works in the Wear OS simulator: with Meshtastic's own firmware running on a
> computer, including pairing over simulated Bluetooth, and with real radios reached over Wi-Fi. On an Android phone it has also been
> paired with a real radio over Bluetooth. It has not run on a real watch yet, so expect rough edges.

## What you can do with it

- **See everybody on the map**, with north up and your own radio in the middle. Each node shows its short name and how old its
  position is. One that has not reported for six minutes fades.
- **See which way people are moving**, by a small arrow on their dot.
- **Keep a busy map readable.** Nodes that would cover each other become one bubble with a number. A circle around a node
  shows how roughly it shares its place. Old positions are left out: at first, those older than a day.
- **Download topographic maps** of where you are, or of where you are going, and use them without internet.
- **Put your own map on top**, for example the plan of a playing field.
- **Look up a node**: distance and direction, battery, signal, hops, and when it was last heard.
- **Read and write messages** in your channels and in private, by typing or by speaking. React to one with an emoji, or reply to it.
- **Choose which channels** show up on the map, and how old a position may be.
- **Share waypoints**: a meeting point, water, a danger. They show on the map with an icon and a name.
- **Use several radios**, one at a time. Each keeps its own messages.
- **Time a game** with a stopwatch and a timer that show on every page.

If you know the official Meshtastic app, you know your way around: the pages have the same names, icons and order.

## What you need

- **A watch** with Wear OS 4 or newer. It is made for the Galaxy Watch6 Classic and the Galaxy Watch5 (44 mm). A new Watch5 comes
  with Wear OS 3 and has to be updated first.
- **A radio** with Meshtastic firmware 2.7.24 or newer and Bluetooth switched on. A radio with GPS is best, because your own place
  on the map comes from the radio, not from the watch. The app is made for the Heltec V4 with GPS and the Seeed Wio Tracker L1, and
  other radios that run Meshtastic should work the same way. None has been tried with a real watch yet.
- **A computer** to build and install the app. It is not in a store.

## Installing

1. Build the app, see [Building](#building).
2. On the watch, switch on the developer options, and in them "ADB debugging" and "Wireless debugging". The watch and the computer
   have to be on the same Wi-Fi. Google explains it step by step in
   [Debug Wear OS over Wi-Fi](https://developer.android.com/training/wearables/get-started/debug-wifi).
3. Under "Wireless debugging", choose "Pair new device". The watch shows a code and an address for pairing. Then go back one screen for
   the address to connect to: its last number is a different one.

   ```bash
   adb pair <address for pairing>         # only the first time; asks for the code
   adb connect <address to connect to>
   adb install app/build/outputs/apk/release/app-release.apk
   ```

## Getting started

1. **Disconnect your phone from the radio.** A radio talks to one device at a time.
2. **Open Mesh Node** and allow it to use Bluetooth.
3. **Pick your radio** and type the PIN that its screen shows. A radio without a screen has a fixed PIN, 123456 unless you changed
   it. You do this only once.
4. **Download a map** with the green button that shows in the middle of the map where there is none yet. That needs internet: Wi-Fi, or
   your phone nearby.

**Before you go somewhere without signal**, download its map at home: zoom out, drag to
the place, zoom in and tap the green button next to "Download map". The first time, the app asks whether it should download maps
automatically from then on, or just this one.

**Set your radio's GPS update interval to 10 seconds or less** if you want your own dot to follow you. The default is two minutes.

## Using it

| To do this | Do that |
| --- | --- |
| Get to another page | The button at the bottom opens the menu, with the same pages as the official app. The X closes it again |
| See whether your radio is connected | The same button, on every page: green with the Bluetooth sign is connected, orange with arrows is connecting, red with a crossed-out radio is not connected |
| See why connecting takes a while | The map says what the radio is sending: "Loading radio config", then "Loading node list". "Connect" shows every step |
| See the nodes before the radio has told them | The app shows those of the last time at once, with the age of each place, and brings them up to date once it is connected. After "Disconnect" they are hidden until you connect again |
| Start a stopwatch or a timer | Tap the clock. Tap it again to pause, reset or remove them. On the map their times show beside the clock, along the round edge, and on other pages and in menus a circle with an icon says that they are there. They go on while the app is closed |
| Know when a timer is done | It flashes orange at the clock. There is no sound or vibration, and nothing outside the app |
| Zoom | Turn the bezel, or pinch |
| Look around | Drag the map |
| Let maps download by themselves, or stop that | "Settings", "Download maps automatically". The map of a new area then comes once you stop moving the map for two seconds |
| See how much was downloaded, and delete it | "Settings", "Delete downloaded maps" shows how many files there are and how much room they take. A tap on it asks whether to delete them all |
| See whether a map is downloading | A green ring around the download symbol, at the left edge, fills up. It goes when the map is there |
| Get the offer to download a map out of the way | The red X next to "Download map" folds it up into one green button, wherever you look. A tap on it unfolds the offer again, and so does opening the app anew |
| Go back to yourself | Tap an empty spot on the map |
| See where somebody is heading | The white arrow on a dot, while that node moves. North is up |
| Read about a node | Tap its dot, or pick it under "Nodes" |
| Write in a channel | "Messages", pick the channel, "Write" |
| React to a message, or reply to it | Tap it, then an emoji or "Reply". An emoji goes out at once, and cannot be taken back |
| See who reacted | Tap the message: the names are below "Reply" |
| Write to one person | Open the node, "Direct messages", "Write" |
| Share a waypoint | Press the map for long where it should be. Give it a name, an icon and a channel, then "Send" |
| Change or delete a waypoint | Tap it on the map, then "Edit" or "Delete". One that is locked can be changed by its owner only |
| Hide waypoints | "Settings", "Show waypoints" |
| See who is behind a bubble with a number | Tap it: the map moves closer |
| See who else is at one spot | A number next to a name counts the nodes within about 16 ft. Tap the dot for all of them |
| See how exact a place is | A circle means that the node shares only roughly where it is: somewhere inside |
| Choose how old positions may be | "Settings", "Positions from". At first it is the last day |
| Hide a channel from the map | "Settings", "Channels on map" |
| Let your phone use the radio | "Connect", your radio, "Disconnect". The watch leaves the radio alone until you press "Connect" there. Disconnect the phone first |
| Add a radio | "Connect", "Add radio" |
| Change to another radio | "Connect", that radio, "Connect". Each radio keeps its own messages |
| Go back one screen | Swipe to the right |
| Leave the app | Press the watch's button. A swipe on the map moves the map and never closes the app |

You always see a message once more before it is sent. Afterwards it says what became of it:

| It says | It means |
| --- | --- |
| Sending | It is on its way to your radio |
| Sent | Your radio has it |
| Delivered to mesh | Another node was heard repeating it (channels) |
| Relayed, not confirmed by recipient | Another node was heard repeating it, but the person you wrote to has not confirmed it (direct messages) |
| Delivered to recipient | The person you wrote to has received it (direct messages only) |
| Not delivered | It reached the radio of the person you wrote to, but could not be read there, mostly because that radio does not know your key yet. Yours then tells its key, so try again after a minute |
| Not confirmed | It may have gone out, but nobody was heard repeating it |
| Not sent | It did not go out |

Tap one of the last three to send it again. The app never does that by itself.

## Good to know

- **Your radio tells the app where you are.** While it has no GPS signal, for example indoors, the map shows where it was last.
- **Messages reach only one app.** What your watch receives does not show up on your phone, and the other way around.
- **What you type on the radio itself** shows on the watch too, when you write to a channel. Direct messages do not: the radio
  hands them over encrypted.
- **There are no alerts while the app is closed.** It is connected only while it is open.
- **Direct messages are private.** They are encrypted for the person you write to. When your radio does not know that person's key
  yet, the app tells you and does not send anything.
- **Switching a channel off can hide more nodes than you expect.** The app learns on which channel a node reports when it first
  hears it. Until then, it hides that node.
- **A waypoint tells a place.** The app offers a channel with a private key first, if your radio has one, and warns you when everybody can
  read the channel. Changes go to those who have the waypoint already.
- **A radio sends one waypoint in ten seconds.** When you are faster, it says "Not sent", and you can send it again. The same goes for deleting one.
- **The age filter is for the map only.** "Nodes" lists everybody, so that you can still write to them.
- **A node without a name** shows the last four characters of its number, like "9e68". Your radio learns names from the mesh
  bit by bit. "Request user info" on the page of a node asks it for its name and key and tells it yours. Not every node answers, and
  asking again soon makes an answer less likely.
- **Topographic maps cover the United States only**, and a little beyond its borders. Elsewhere the app says "No map to download".
- **Downloaded maps take up to 500 MB.** When there are more, those that you have not looked at for the longest time are deleted.
- The watch keeps the last 200 messages of each radio.

## When something does not work

| Problem | Try this |
| --- | --- |
| Your radio is not in the list | Check that its Bluetooth is on, and that no phone or other app is connected to it. Some radios switch Bluetooth off when they use Wi-Fi. |
| Pairing fails | The PIN has to be typed within 30 seconds. Try again: many radios show a new PIN each time. |
| The menu button stays orange | The app is still connecting. Open "Connect" to see the step. "Loading node list" takes the longest when your radio knows many nodes. If it stays at "Connecting to the radio" for more than 20 seconds, check that the radio is on and near, and that no phone is connected to it. A radio that was reset has forgotten your watch: remove it in the watch's own Bluetooth settings, then add it again under "Connect", "Add radio", and type the PIN. |
| The menu button is red | There is no connection. Look under "Connect" whether you disconnected the radio there. |
| Your own dot is missing, and the map says "No GPS position" | The radio has no GPS signal yet, or no GPS. Without a signal the map shows where the radio was last, with the age of that place, as soon as the app has seen it once. |
| Your own dot stays behind | Shorten the radio's GPS update interval, see above. |
| Somebody is missing from the map | Their last position may be older than the map shows, or not say how old it is: choose "Any time" under "Settings", "Positions from". Or their channel is switched off there. |
| The map is blurred | You are looking at a rougher map from close up. Tap the green download button, and once more next to "Download map" if it was folded up. |
| "No map to download" | The map server has nothing there: you are outside the United States. |
| "Download failed" | The watch has no internet at the moment. An automatic download is not repeated for the same area: tap the green button, or open the app again. |

## Privacy

Everything stays between your watch and your radio. The app puts nothing onto the mesh but the messages that you write, the emojis
that you give, the waypoints that you share, change or delete, and your name and key when you press "Request user info". The watch keeps the messages, the waypoints, the
last place of your radio, and the nodes that it knows with their names and places,
and the names of its channels, until you remove that radio under "Connect". It uses the internet for one thing: when you download a map, the server of the U.S.
Geological Survey learns roughly which area you asked for. With automatic downloads that is each new area that you look at, and where you
are, as long as the map follows you. They are off until you switch them on. The app does not ask for your location or your microphone.

## Your own map

You can build one picture of your own into the app. It is drawn on top of the topographic map.

1. Make a KMZ file with one picture laid over the ground. In Google Earth: Add > Image Overlay, then save the overlay as KMZ. Its
   place and rotation are used; anything else in the file is ignored.
2. Put it in `maps/private/`, which Git ignores.
3. Name it in `local.properties`, and build the app again:

   ```properties
   map.file=maps/private/my-field.kmz
   ```

Without a map of your own you get [maps/sample.kmz](maps/sample.kmz), a made-up field in the middle of the Atlantic Ocean.

## Building

You need JDK 21 and the Android SDK with `platforms;android-37.0` and `build-tools;37.0.0`. Tell Gradle where the SDK is, in a file
named `local.properties`:

```properties
sdk.dir=/home/you/Android/Sdk
```

```bash
./gradlew assembleRelease     # makes app/build/outputs/apk/release/app-release.apk, for your watch
./gradlew assembleDebug       # the same for the simulator: slower, but it can reach a radio over Wi-Fi
./gradlew testDebugUnitTest   # runs the automatic tests
```

**On an Android phone** you can try the app too, with a real radio over Bluetooth. Install it in the same way. It is made for a small
round screen, so it looks odd there, and "Write" and "Reply" do nothing, because they open the text input of a watch. Disconnect the
radio in the official app first: on one phone both apps would share the connection, and each would miss what the other one gets.

**In the Wear OS simulator** you cannot reach a real radio over Bluetooth. For that the debug build has a second entry in the app
list, "Mesh Node (network)", which reaches a radio over Wi-Fi. Name the radio in `local.properties`:

```properties
radio.host=192.0.2.10
```

Messages that you send from the simulator are real. How the code is organised, and the rules for changing it, are in
[AGENTS.md](AGENTS.md).

## Credits and licence

Mesh Node is free software under the GNU General Public License, version 3 or later: see [LICENSE](LICENSE). Some files come from the
Meshtastic Android app: see [NOTICE.md](NOTICE.md). The topographic maps are "USGS Topo" from
[The National Map](https://www.usgs.gov/programs/national-geospatial-program/national-map) of the U.S. Geological Survey and are in the
public domain.

Meshtastic® is a registered trademark of Meshtastic LLC. Meshtastic software components are released under various licenses, see GitHub
for details. No warranty is provided - use at your own risk.

This project is not affiliated with or endorsed by the Meshtastic project.
