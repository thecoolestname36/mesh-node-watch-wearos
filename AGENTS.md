# AGENTS.md

Guidance for coding agents that work in this repository. [README.md](README.md) is for people.

## What this is

Mesh Node is a Wear OS app: a watch interface for a Meshtastic radio, reached over Bluetooth without a phone, a server or an
account. Several radios can be added, and one is in use at a time. It shows the nodes on a map, lists nodes and channels, and reads
and writes messages. Kotlin, Jetpack Compose for
Wear OS, one Gradle module, no dependency injection, no database, no background service.

**Keep it as simple as possible.** Where the official Android app has solved something, do what it does.

**Spend as little computing as possible.** A watch has a small battery and two slow cores, each about a tenth as fast as one of a PC.
- No animations, and no visual flair that costs computing. Show a state with an icon, a colour or a word that stays still, also where the
  official app lets something turn or move. What Wear OS brings by itself, such as the scroll bar, may stay. Anything
  else that moves needs the maintainer's word. Three things have it: the timer that flashes when it is done, which the maintainer wants to
  keep, and, for now, the clock menu that comes down from the clock and the chat that scrolls to a new message.
- Draw again, and work out again, only when something that shows has changed. An open app that nobody touches does next to nothing.
- Read and decode only what is needed now: a picture when it comes onto the screen, not at the start.
- Keep files and pictures off the main thread, above all before the first picture of the app.
- Do not wake the app for each of many: take the nodes of a list together, and write a file now and then, not with every change.
- Measure before and after, in a release build, and say both. Count work (instructions, pictures a second), because the seconds of a
  simulator are not those of a watch. Leave out what does not pay for its code.

## Layout

Package `io.github.thecoolestname36.meshnode` in `app/src/main/kotlin`:

| Folder | What is in it |
| --- | --- |
| (root) | `MainActivity`: creates everything and decides when the radio is connected |
| `radio/` | `Radio` (the connection, and the only place that sends), `Mesh` (what the radio told, changed by pure functions), `Messages` (the texts of one radio and their file), `Thread` (which message a reply or a reaction belongs to), `Waypoints` (those of one radio and their file), `Nodes` (the file with the nodes of the last time), `Kept` (files written whole or not at all), `Shown` (which nodes the channel switches and the age filter show, and which share a dot), `Bluetooth`, `Pairing`, `AndroidBond` |
| `map/` | `World` and `Placement` (where things lie), `Viewport` (what the screen shows), `MapView` (how the user moves it), `KmlReader` and `KmlModel`, `MapFile`, `FieldMap` (the built-in picture), `TopoSheet` and `SavedMaps` (saved topographic maps), `Groups` (dots that would cover each other) |
| `settings/` | `Settings`: the radios that were added, the one in use, whether the user disconnected it, what belongs to each (name, channel switches, last place), how old a position may be, and whether maps download by themselves, in SharedPreferences |
| `time/` | `Clocks`: the stopwatch and the timer, as the moment when they were started, so nothing has to run |
| `ui/` | One file for each screen, `MeshNodeApp` with the navigation and `Talk` (all that the app has of one radio), `Menu` (the button over every page, the pages, the list that each page is, and the overlay that both menus use), `ClockLabel` and `ClockMenu` (the clock, the stopwatch and the timer), `Confirm` (the yes of every question), `Format` for text, `Look` for every colour |

- `app/src/debug`: `NetworkActivity`, the same app over TCP instead of Bluetooth, for the simulator. Nothing else belongs there.
- `app/src/test`: automatic tests that run without a device.
- `maps/sample.kmz`: a made-up map. `maps/private/` and `local.properties` are ignored by Git.

The radio is reached through the Meshtastic SDK (`org.meshtastic:sdk-*`). `radio/` must not know about the screens: later the
watch may share its own GPS from the background.

## Rules that must hold

**The mesh**
- Nothing goes onto the mesh unless the user pressed send for exactly that text, an emoji on the page of exactly that message, or
  "Request user info" for exactly that node, or send or "Delete for everyone" for exactly that waypoint. Only `Radio.send`,
  `Radio.requestUserInfo`, `Radio.sendWaypoint` and `Radio.deleteWaypoint` may do it. No repeats, no automatic answers, no own position, no other request to another node. The request is what the official app does, and no more: no lock, no reminder, nothing
  by itself. Asking the radio itself for its node list is fine: that stays between the app and the radio.
- A direct message goes out with `sendDirectMessageEncrypted`, or as an answer or a waypoint with the private `RadioClient.send` in `Radio.kt`, which makes the same packet. Both
  mark it as private, so that a radio without the receiver's key refuses it.
- Every text passes the dialog that shows it once more, also spoken ones. On a channel with a public key it says that
  everybody can read it. Only an emoji goes out at once, as in the official app, and the same one is not sent twice to a message.
- Replies and reactions are those of the official app, on the air and on the screen (`Thread.kt`): a reaction is no message of its own, a
  reply shows what it answers, and what belongs to a message that is not here, or to two with the same number, is not guessed.
- Waypoints are those of the official app, with two differences, both because they tell a place: the user chooses the channel, and one with
  a private key is offered first, where the official app takes the first channel without asking. And a waypoint belongs to its chat
  (`Pin.key`), so that nobody on a public channel can move or delete one that friends share, nor push it out of the 100 that are kept.
  A change keeps what the app does not show.
- "Delete for everyone" hides a waypoint at once, but takes it away only when the radio has sent that (`Pin.end`). Else it comes back,
  with a message: the others still have it.
- "Delivered to recipient" needs the receiver's own confirmation. A repeated packet proves only "Delivered to mesh" on a channel, and
  "Relayed, not confirmed by recipient" for a direct message: the official app's words. "Sent" needs the radio's own
  receipt. "Not sent" is only for what surely did not go out: when in doubt it is "Not confirmed".

**Privacy**
- Never show, log or store a channel's key. Never log names, texts, places, the PIN or the address of the radio.
- The internet is used by `SavedMaps` only: after the user asked for a map, or for the area on the screen when the user chose automatic
  downloads (`Settings.automaticMaps`, which is null until then). Nothing else may switch them on.
- No location permission and no microphone permission. The own place comes from the radio's GPS. Its last one is kept for each radio, and
  goes when the radio is removed, like its messages.
- The nodes of each radio are kept too, with names and places, as the official app does, and go when it is removed. They show until the radio
  has told its own, which then replace them all. Only the place of a node stays when the radio tells it without one, as in the official
  app: firmware 2.8 tells the places later. The channels are kept with them, without their keys, for the switches of the map.
  `Mesh.isFromBefore` marks all this; what is marked is never written back, nor is the name of the radio taken from it. Never as if they were news: the age of each place shows, and the button is orange.
  After "Disconnect" the map and the node list show only the own one, much as there, but the file stays, and so do the names in the chats.
- The repository is public: no real node names, positions, addresses, keys or private maps, not in tests or commit
  messages either. Look at the whole diff for them before a commit.

**Connection**
- Connected only while the app can be seen, or while the input of the watch covers it (three minutes at most).
- Never connected after the user pressed "Disconnect", also after a new start, until the user presses "Connect" or picks a radio: a phone
  may be using the radio.
- The menu button tells on every page whether there is a connection, by colour and by shape. `LinkIcon` draws that, there, in the menu and on
  "Connect", so that they cannot differ. It does not move: a ring that turns drew 60 pictures a second for as long as no
  radio was near. It is at the foot, where the time is not.
  Only what asks for something may cover it: a question, the page of a message, and adding a radio with the pad for its PIN.
- Connecting shows the steps of the official app, in its words (`Link`), on "Connect" and on the page of the radio. The map shows only the
  two in which the radio tells its settings and its nodes: a line that stays while no radio is near would be in the way. There is no
  percentage, because the SDK only ever says 0 or 50.
- Each radio has its own messages, channel switches and mesh (`Talk`). Nothing of one shows with another, and nothing is sent by another.

**Name and licence**
- GPL-3.0-or-later. New files start with `// SPDX-License-Identifier: GPL-3.0-or-later`.
- Files copied from Meshtastic-Android keep their copyright header, say in it what was changed, and are listed in
  [NOTICE.md](NOTICE.md).
- "Meshtastic" may not be part of the app's name or icon. The trademark notice in README.md and NOTICE.md stays.

## Commands

```bash
./gradlew testDebugUnitTest assembleDebug lintDebug --console=plain -q
./gradlew testDebugUnitTest --tests '*RadioTest*' --console=plain -q
```

Run all three before a commit. `assembleRelease` makes the shrunk build for a watch, signed with the debug key of the computer. The one
lint warning that is accepted is `DataExtractionRules`; `NewerVersionAvailable` is a hint. JDK 21, not a runtime only: a missing compiler shows as "does not provide the required capabilities". `local.properties`
needs `sdk.dir`; `map.file` and `radio.host` are optional, see README.md.

## Releasing

Testers get the app through Google Play, on the internal testing track of Wear OS (`wear:qa`). `scripts/release.sh` does it all, in the
manner of the maintainer's other projects: `scripts/release.sh --tag 0.2 --push`. `--help` has the rest, with what has to be set up once.
- Never run it without `--build-only` unless the maintainer asks for that release: it publishes, and `--push` makes the history public.
- The version is the tag `release/vX.Y`, and nothing else. A tag never moves; a fix is a new tag.
- The store build takes `maps/sample.kmz`, whatever `local.properties` names, because every tester can take the map out of the app.
- What testers read are the first lines of the commits since the last release: one more reason to say in them what the user gets.
- The upload key and the account of the script are named by the maintainer's shell profile. They never go into the repository.
- R8 can break what only the shrunk build does. Try `assembleRelease` over the simulator's Bluetooth before a release that brings a new
  version of a library: pairing, a text both ways, a direct message.

## Testing

Tests have names that say what must be true. These guard the rules above, so do not weaken them:
- `RadioTest`: `nothing is sent onto the mesh by itself`, `asking for the name of a node goes out once, to that node, and only when
  the user says so`, `without a connection a text is not sent, also not later`,
  `a direct message is private, and counts as delivered only when its receiver says so`,
  `replies and reactions say which message they are for, and those to one node are private`,
  `a direct message that its receiver could not read does not look as if it had arrived`, `sent means that the radio said so`,
  `a radio that forgets to tell its nodes is asked again, and what it passed on meanwhile is not lost`,
  `no message is equal to the one before it, because a radio drops such a one over Bluetooth`,
  `while it connects it says which step takes the time`
- `MessagesTest`: `what is known of a message is not taken back`, `a damaged file is an empty one`,
  `the messages of an earlier version, which knew no replies, are still there`
- `ThreadTest`: `when two messages have the same number nobody knows which one is meant`
- `WaypointsTest`: `a stranger on another channel cannot move or delete one of ours`, `a locked one can be changed or deleted by its owner only`,
  `what strangers send does not push out the waypoints of friends, nor does what is over`
- `NodesTest`: `a start without a connection does not lose them`, `closing the app while it is connected writes them`, in `ShownTest`
  `a channel that is switched off stays so for the nodes of the last time`, and in `RadioTest` `the nodes of the last time show until the radio has told
  its own, and not after that`
- `KeptTest`: `what is deleted while it is being written does not come back`
- `RadioTest`, for waypoints: `a waypoint goes out once, to those it is shared with only, and so does its end`,
  `a waypoint too soon after another does not go to the radio, which would drop it without a word`,
  `a refusal that comes late, behind a long list of nodes, brings the waypoint back`,
  `a deletion that the radio took counts, also when the app is closed right after it`
- `SavedMapsTest`: `what failed is remembered for every place, until it comes or the app is opened again`,
  `where the server has no map nothing is fetched or kept, and it says so`
- `SettingsTest`: `a radio that the user disconnected stays so after a new start, until the user connects`,
  `each radio keeps its own channels, and what is about the map is for all`
- `MenuTest`: `the pages are those of the official app, in its order`, `the steps of connecting have the words of the official app`
- `PlacementTest`, `TopoSheetTest`: positions are checked against the official app's formula and against the numbering of web
  map tiles, not against our own code

When you fix a fault, first write the test that shows it, and see it fail.

In the simulator:
- For what a radio does, use Meshtastic's real firmware: `meshtasticd`, the same code as a Linux program, from Meshtastic's package
  archive (`ppa:meshtastic/beta`). Two of them with a local MQTT broker between them make a mesh that no real radio hears.
  - Give it a file with `Lora:` / `  Module: sim` by `-c`. The option `-s` would turn off the encryption of direct messages.
  - `General:` / `  MaxMessageQueue: 32` is the queue of a real radio; without it, it is 100.
  - Set `mqtt.address` to 127.0.0.1 before or together with `mqtt.enabled`: without one it uses Meshtastic's public server.
  - It takes one app at a time, and does not tell the mesh its name and key in the first ten minutes after a start.
- Bluetooth works between simulated devices only. The maintainer has a bridge (Bumble) that puts `meshtasticd` on the simulator's
  Bluetooth, with the address types of the ESP32 and the nRF52. It is outside the repository, in `~/mesh-node-test`, with a README.
  Use these, not a real radio, for anything that sends. A radio that is made up shows only what we believe already: keep it for
  faults that cannot be brought about otherwise.
- Real radios are only for a live smoke test, and only when the maintainer asks for one. Never change their settings.
- With a real radio print counts and the app's own words only, and take no pictures of the screen.
- After a start the watch shows its welcome screen or watch face over the app: `adb shell settings put global
  device_provisioned 1`, `adb shell settings put secure user_setup_complete 1`.
- "Recents" reopens an activity with its old extras. Start with `-f 0x10008000` to get rid of them.
- Check a changed screen at 450 x 450 and 480 x 480 pixels, on Wear OS 4 and on the newest version. They handle swiping back
  differently.
- One simulator is enough for most checks. Two watches, each with its own `meshtasticd`, show both ends of a chat; they need
  about 8 GB of free memory, so stop Gradle's daemons first (`./gradlew --stop`). Ask before starting a simulated phone.
- Look at a changed screen with made-up nodes, and let the maintainer choose from a picture. Never take one of a real mesh.

On an Android phone the release build runs too, which is the only way to try a real radio over Bluetooth without a watch:
- A phone lacks the text input of Wear OS, so "Write" does nothing. `~/mesh-node-test/phone-input` is a small app that stands in for it.
- Two apps on one phone share one Bluetooth link to the radio, and each packet reaches only one of them. Disconnect the official app first.
- The layout is for a round watch. Only keep it clear of the bars of the phone, and do nothing else for phones.

Say what was tested where: automatic test, simulator, phone, real radio or real watch. No version has run on a real watch yet. On a phone,
pairing with a real radio over Bluetooth and the map of a real mesh have worked.

## Traps

**Radio and SDK**
- A radio without a GPS signal says nothing about its own place, or 0,0. `Mesh.ownFix` is therefore kept over a new start.
- A radio tells an app about its own GPS only when it also tells the mesh. `Radio` therefore asks for the node list every ten
  seconds; the list starts with the radio's own latest position.
- When 32 packets wait in a radio (firmware 2.7.26 over TCP, after some 17 minutes without an app), it sends its settings and
  those packets, and then no longer listens. The SDK takes any packet for progress and waits ten minutes.
  `Radio.awaitStall` starts over after ten seconds. Packets are read from `fromRadio`, because the SDK holds them back until the
  connection is complete and drops them when it never is. `meshtasticd` with the same queue does not do it, so the fault is
  probably in the Wi-Fi code of the hardware; whether it happens over Bluetooth is not known.
- After the node list the SDK asks the radio one more question that can take ten seconds. That is no stall.
- `RadioClient.connect()` can end by being cancelled, without an error. Whichever way it ends, the loop has to go on.
- A radio hands the app a copy of what is typed on the radio itself (canned messages, `ccToPhone` in the firmware), after encrypting
  it. It can decrypt a channel's again, but not a direct message, which therefore never shows.
- A radio takes one text in two seconds from an app, and refuses what comes sooner with `RATE_LIMIT_EXCEEDED`. Reactions are texts too.
  Of waypoints it takes one in ten seconds. Firmware before 2.8.3 drops the next one without a refusal, and its `queue_status` says 0, as
  for one that it took. So `Radio` keeps the time itself. The firmware forgets the time when the connection ends.
- `queue_status` for the same packet comes again with each repeat on the air, until somebody confirms it. Only the first one says when the radio had it.
- `SendState.Sent` comes as soon as the SDK has written a message. Whether the radio took it says `queue_status` in `fromRadio`.
- After a repeated packet the SDK is done with a direct message and no longer tells that its receiver refused it. That, too, comes
  as a `MeshEvent.RoutingReport`.
- The SDK gives up on a confirmation after 30 seconds by itself. The official app gives it five minutes, and so does `Radio`.
- `fromRadio` drops the oldest of 256 without a word when a collector is slow. `RadioClient.everythingButNodes` takes them at once.
- A list of nodes is asked for every few seconds, and each of its hundreds of nodes comes through `fromRadio`. Whatever collects that
  on the app's thread wakes it for each of them, so they are left out before. What is new in a list comes with the session.
- While the radio tells its nodes it passes on no messages, and firmware 2.8 tells the places of the others only after the list, from
  the start each time. `Radio.restAfter` therefore waits three times as long as the last list took.
- `SendState.Acked` also comes when somebody only repeated a direct message. `MeshEvent.RoutingReport` tells who confirmed it.
- When the radio gives up on a message quickly, the SDK can report `Failed(MaxRetransmit)` without `Sent` before it. It has
  gone out all the same: "Not confirmed", never "Not sent".
- A radio knows the name of a node only after it heard that node tell it, which is rarer than a position: on a busy mesh more
  than half of the nodes on the map had none. They show the end of their number. Asking for
  a name sends onto the mesh, so it needs a press. The answer can fail to come: firmware does not answer a node that it heard ask
  in the last 12 hours, and each request starts those anew.
- Take the age of a position from its own `time`, not from `last_heard`. A position at 0,0 is none. One without a time shows "?"
  as its age, and is on the map only under "Any time", as the maintainer chose: a fixed node without a clock never tells a time.
- Most places on a public channel are rounded to a grid. Firmware 2.7 does not store how coarsely, so `Position.within` tells it
  from the pattern of the coordinates: checked against 111 real places, 99 of them rounded and none unclear.
- Only a live position packet carries a direction (`ground_track`); the radio does not keep it. It is in 0.00001 degree, not in
  1/100 as the protobuf says, and is where a node moves, not where it looks. Without speed a GPS makes it up.
- Only a live position packet says on which channel it came. Firmware 2.8 replays stored ones after connecting: received over
  LoRa, but without `rx_rssi`.
- Values that the navigation gets when it is built stay as they were. Screens must read state inside `composable { }`. That goes for
  `talk` above all: with an old one a text would go to the radio that was in use before.
- No row gets smaller near the round edge, in no list: the maintainer chose so. Wear OS does that by itself in an `AlertDialog`, so each
  gets `NoShrinking`, and the overload of it that takes a `transformationSpec`. Whatever scrolls has the scroll bar of Wear OS.
- The list of a page is `PageRows`, which fades its rows behind the clock and the menu button and lets no tap through there: a finger that
  just missed the button opened a row. It takes the start of a touch away from the rows, so that a drag still scrolls. Only the lists in a
  `Dialog`, which covers both buttons, go without it.
- A `CurvedLayout` is built again whenever what is passed into it changes, which draws the screen twice. What changes with each second is
  read only inside its composables, as `letters` in `ClockLabel` does, and so not given to the curved text of Wear OS.
- `MapView.viewport` changes with every step of a drag. Read it while drawing or in a `derivedStateOf` whose result seldom changes; one
  that others are derived from needs `structuralEqualityPolicy()`, or it passes on equal results too.
- The nodes and waypoints are drawn on a layer of their own, which a drag only moves (`OnLayer` in `MapScreen.kt`). Android can record such
  a layer again by itself, after the drawing that made it is over: nothing of that drawing may be used in it, or the app ends in a
  `StackOverflowError`. So it gets a `Density` of its own, and not the one that `DrawScope.record` takes by itself.
- `app/src/main/baseline-prof.txt` says which code the watch compiles when it installs the app. Compose brings its own
  list, but the Meshtastic SDK, its messages, coroutines and the XML reader do not, so they are in ours. A new library that runs while the
  app starts or connects belongs there too. Without it the watch interprets that code and loads its classes one by one.

**Android**
- Android cuts the network, but not Bluetooth, of an app that another screen covers. Over TCP the connection drops while writing.
- The window closes on a swipe to the right, and sometimes takes a drag of the map for one (8 of 60 on Wear OS 6). `claimTouches`
  therefore takes every touch from its start, for the map and for the menus. Do not turn `windowSwipeToDismiss` off instead: swiping back then fails everywhere.
- Pairing: the receiver for the PIN has to be registered before `createBond()`. A radio waits 30 seconds for the PIN.
- The watch can ask for the PIN with a dialog of its own: when the app connects to a radio that is no longer paired, and perhaps on
  Android 16, which no longer promises that our receiver comes first. It pairs just as well.
- Android goes on calling a radio paired that has forgotten the watch, and no public function lets go of it.
- A `BleTransport` stays in memory with its link until `shutdown()`, and its library starts every warning in the system log with the
  address of the radio unless it is given another name.

**Maps**
- The picture of the built-in map is read only once it can be on the screen (`FieldMap.load`). Before that, only its place and size are
  known. Read at each start it took most of the work of the first seconds, and 12 MB, also for somebody who is nowhere near.
- Pictures are kept as `HARDWARE` bitmaps, or Android holds each of them twice: 12 MB for a map of 2321 x 1296, 7 MB for a sheet. Such a
  picture cannot be read or drawn into, only shown.
- Everything is placed in web mercator (EPSG:3857), in metres at the equator. Multiply by `groundScale` for metres on the ground.
- Ask the USGS server in that projection. For an area in degrees it draws a taller one without saying so. It reports its own
  errors as text with status 200.
- The tiles of openstreetmap.org may not be stored for offline use.
- The button to download shows only where a sheet is missing that would be drawn (`lacksMap`): from far away the roughest one is all
  there is to see, and a finer one alone is no map of it.
- An automatic download waits until the map has stayed in the same area for two seconds, or a drag would fetch all that it passes. What
  failed is not tried again by itself until the app is opened again or the user switches automatic downloads on: on a field without signal
  it would never end. `SavedMaps.failed` remembers all of it, and not the screen, which is gone with every visit to another page.
- Where the server has no map it answers with a good picture of a blurred colour. So it is first asked which tiles it has
  (`TopoSheet.coverage`): status 422 says none. That is not only so abroad: across the border there are rough maps, but no fine ones.
  Do not take a box around the country instead, which would hold Toronto.
- All sheets together take 500 MB at most. Those that were not looked at for the longest time go first: the date of a file is when it was read.
- The gestures of the map are on the box around everything that lies over it. A button there would else take the touch, and a swipe on
  it would close the app.
- The ring of a download has one step for each sheet (`Saving.Busy`), and does not turn. An automatic one that failed leaves the offer
  folded, because whoever chose that does not want to be asked; one that the user started leaves it open.

## Style

- Names and comments in plain words, for a reader who does not know the project. A comment says why, not what.
- British spelling in code (`centre`, `colour`). About 140 characters a line at most.
- Texts on the screen are short, in sentence case, and say what the user can do.
- Distances in feet, and in miles from one mile on.
- The clock is always in the middle at the top, also while a list scrolls (`PageScaffold`), a button like the one for the menu, with a
  stopwatch on its left and a timer on its right. The three lie along the round edge, each in an outline of its own, drawn with the curved
  layout of Wear OS and nothing of our own. Only the outlines take a tap, as the maintainer chose. The curved layout does not tell where
  they are, so `ClockLabel` marks their ends and reads where those land. On the map the outlines of the two hold their times. Where rows
  scroll behind the clock, which is on every other page and in both menus, each is only a circle with its icon. With one of them alone the
  clock stays in the middle: the maintainer found the pair centred as a whole badly balanced. The outlines do not change their width with
  each second. A timer that is done flashes there, and does nothing else: no sound, no vibration, no alert while the app is closed. The
  maintainer chose so.
- A menu opens with the current page in the middle, as far as the list allows, and fades where it goes on.
- Colours come from `Look` only. The maintainer chose them: woods, in greens, browns and black. Nodes are green; groups, rows
  of lists, messages of others and the buttons on the map are black with a green outline; main buttons and own messages are
  green; the own dot is blue. Tried and turned down: pink, yellow or gold, brown nodes, green groups, and a bar in two halves
  at the foot of the map.
- The pages, their names, order and icons are those of the official app, and so are orange and red for the connection: somebody who knows
  that app should feel at home. What a page holds follows that app too, as far as a watch needs it.
- No new dependency without a good reason. Versions are in `gradle/libs.versions.toml`; the Meshtastic SDK follows the version
  that the official Android app uses.
- Remove what a change leaves unused.

## Working here

- Commit each finished step. The message says what the user gets, and why when that is not obvious.
- Do not push, publish, or post anything anywhere without being asked, bug reports included. Before a push, search the whole
  history, not only the files as they are now, for coordinates, addresses, names and keys.
- Read the source of the firmware, the protobufs and the Android app before guessing how they behave. On the maintainer's machine
  they are in `~/git/meshtastic`.
- Ask when a decision is the user's: what the app does or shows, new permissions, anything that sends.

## Later

- The goal in the long run, as the maintainer said on 2026-12-31: everything that the official Android app does, on the watch. What is
  missing today is missing for now, not for good. Each part is still the maintainer's decision, above all what changes a rule above.
- First in line: the watch's own GPS as the position of the radio, the way the Android app shares the phone's.
- Not started, and not to be added on the side: alerts while the app is closed, changing settings of the radio, map tiles or a map library.
- Left out of waypoints: geofences and their alerts, any date for the end, and waypoints that only their maker sees.
