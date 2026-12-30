#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Makes a topographic map of a place in the United States, for the watch.

    tools/topo-map.py 41.3126 -74.0068
    tools/topo-map.py 41.3126 -74.0068 --miles 2 --out maps/private/bear-mountain.kmz

The map is "USGS Topo" from The National Map of the U.S. Geological Survey, which is in the public domain. The server is
told which area is wanted; nothing else is sent.
"""
import argparse
import math
import pathlib
import urllib.parse
import urllib.request
import zipfile

SERVER = "https://basemap.nationalmap.gov/arcgis/rest/services/USGSTopo/MapServer/export"
EARTH = 6378137.0  # metres, the radius that web maps use
FINEST = 2 * math.pi * EARTH / 256 / 2**16  # metres for each pixel at the equator: the server has no finer map
LARGEST = 4096  # pixels: the server draws no larger picture
METRES_PER_MILE = 1609.344


def to_web(lat, lng):
    return EARTH * math.radians(lng), EARTH * math.log(math.tan(math.pi / 4 + math.radians(lat) / 2))


def from_web(x, y):
    return math.degrees(2 * math.atan(math.exp(y / EARTH)) - math.pi / 2), math.degrees(x / EARTH)


def area(lat, lng, miles):
    """The square around a place, in the projection of web maps, and the size of its picture in pixels.

    It has to be that projection. For an area in degrees the server draws a taller one without saying so.
    """
    x, y = to_web(lat, lng)
    pixels = round(miles * METRES_PER_MILE / math.cos(math.radians(lat)) / FINEST)
    # Starts at a whole pixel of the server's own map, so that the picture is a sharp copy of it.
    west, south = (round(middle / FINEST - pixels / 2) * FINEST for middle in (x, y))
    return (west, south, west + pixels * FINEST, south + pixels * FINEST), pixels


def picture(box, pixels):
    query = urllib.parse.urlencode({
        "bbox": ",".join(map(str, box)), "bboxSR": 3857, "imageSR": 3857, "size": f"{pixels},{pixels}",
        "format": "png24", "f": "image",
    })
    request = urllib.request.Request(f"{SERVER}?{query}", headers={"User-Agent": "MeshNodeTopoMap/0.1"})
    with urllib.request.urlopen(request, timeout=60) as answer:
        data = answer.read()
    if not data.startswith(b"\x89PNG"):
        raise SystemExit("The map server did not answer with a picture. Try again later.")
    return data


def kml(box):
    south, west = from_web(box[0], box[1])
    north, east = from_web(box[2], box[3])
    return f"""<?xml version="1.0" encoding="UTF-8"?>
<kml xmlns="http://www.opengis.net/kml/2.2">
<GroundOverlay>
	<name>USGS Topo</name>
	<description>Map: USGS The National Map</description>
	<Icon><href>topo.png</href></Icon>
	<LatLonBox><north>{north:.8f}</north><south>{south:.8f}</south><east>{east:.8f}</east><west>{west:.8f}</west></LatLonBox>
</GroundOverlay>
</kml>
"""


def main():
    options = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    options.add_argument("latitude", type=float)
    options.add_argument("longitude", type=float)
    options.add_argument("--miles", type=float, default=1, help="how wide and high the map is (1)")
    options.add_argument("--out", type=pathlib.Path, default=pathlib.Path("maps/private/topo.kmz"))
    wanted = options.parse_args()

    box, pixels = area(wanted.latitude, wanted.longitude, wanted.miles)
    if not 0 < pixels <= LARGEST:
        raise SystemExit(f"The map can be at most {wanted.miles * LARGEST / pixels:.1f} miles here." if pixels > 0 else "Too small.")
    data = picture(box, pixels)
    wanted.out.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(wanted.out, "w", zipfile.ZIP_DEFLATED) as kmz:
        kmz.writestr("doc.kml", kml(box))
        kmz.writestr("topo.png", data)
    print(f"{wanted.out}: {pixels} x {pixels} pixels. To use it, put this in local.properties:\nmap.file={wanted.out}")


if __name__ == "__main__":
    main()
