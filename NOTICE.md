# Notices

Mesh Node is free software under the GNU General Public License, version 3 or (at your option) any later version. The
text is in [LICENSE](LICENSE).

## Code from other projects

These files are copied from [Meshtastic-Android](https://github.com/meshtastic/Meshtastic-Android) (commit
`3d9875c8c5`), Copyright (c) 2026 Meshtastic LLC, GPL-3.0-or-later. They keep their copyright header, which also says
what was changed.

| File here (`app/src/.../meshnode/`) | File there |
| --- | --- |
| `main`: `map/KmlReader.kt` | `feature/map/src/.../kml/KmlReader.kt` |
| `main`: `map/KmlModel.kt` | `feature/map/src/.../kml/KmlModel.kt` |
| `main`: `radio/Pairing.kt` | `core/ble/src@android/.../ble/BondCoordinator.kt` |
| `main`: `radio/AndroidBond.kt` | `core/ble/src@android/.../ble/AndroidBondPlatform.kt` |
| `test`: `map/GroundOverlayCorners.kt` | `feature/map/src/.../kml/GroundOverlayCorners.kt` |
| `test`: `map/MapFileTest.kt` | `feature/map/test/.../kml/KmlGroundOverlayTest.kt` |

The icons `ic_*.xml` in `app/src/main/res/drawable/`, all but `ic_menu.xml`, are [Material Symbols](https://github.com/google/material-design-icons)
by Google, Apache License 2.0, as they are in Meshtastic-Android.

## Trademark

Meshtastic® is a registered trademark of Meshtastic LLC. Meshtastic software components are released under various
licenses, see GitHub for details. No warranty is provided - use at your own risk.

This project is not affiliated with or endorsed by the Meshtastic project.
