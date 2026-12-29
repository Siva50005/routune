#!/usr/bin/env python3
"""Makes the two street-map styles in app/src/main/assets/map from OpenFreeMap's Liberty style.

    curl -fLO https://raw.githubusercontent.com/hyperknot/openfreemap-styles/main/styles/liberty/style.json
    python3 scripts/make-map-styles.py style.json

Only colours, relief and a few zoom levels change, so names, roads and icons stay Liberty's. Its licence is in
app/src/main/assets/map/LICENSE.txt.
"""
import copy
import json
import pathlib
import sys

HOST = "tiles.openfreemap.org"
OUT = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/map"

# The route is violet to blue, so nothing on the map comes close to those at full strength.
THEMES = {
    "light": dict(
        ground="#f1f0f7", built="#eae8f2", park="#d5e8d3", wood="#cfe3cd", grass="#dcebd8", sand="#f3ecd2",
        special="#e8e5f0", water="#b3d3f2", building="#e0ddea", minor="#ffffff", minor_edge="#d5d2e0",
        main="#ffffff", main_edge="#c9c4d9", motorway="#ffe3b0", motorway_edge="#e2b872", path="#ffffff", rail="#c0bccd",
        border="#a59fbb", text="#262a3d", street="#565b73", quiet="#6a6f87", water_text="#3f6799", halo="#ffffff",
    ),
    "dark": dict(
        ground="#12162a", built="#161b31", park="#1a3a35", wood="#18332f", grass="#1a3433", sand="#262637",
        special="#1a1f37", water="#123a63", building="#1e2440", minor="#293050", minor_edge="#12162a",
        main="#38416a", main_edge="#171c33", motorway="#565079", motorway_edge="#1b1f38", path="#262d4b", rail="#323a5c",
        border="#5d6690", text="#e6e8f7", street="#b2b8d6", quiet="#949bbd", water_text="#7fb0e4", halo="#0c1020",
    ),
}


def colour(layer_id, t):
    """The colour of a shape or line."""
    edge = layer_id.endswith("_casing")
    if "motorway" in layer_id:
        return t["motorway_edge" if edge else "motorway"]
    if any(k in layer_id for k in ("trunk", "secondary", "_link")):
        return t["main_edge" if edge else "main"]
    if "path" in layer_id:
        return t["minor_edge" if edge else "path"]
    if any(k in layer_id for k in ("street", "minor", "service")):
        return t["minor_edge" if edge else "minor"]
    if "rail" in layer_id:
        return t["rail"]
    if layer_id.startswith("boundary"):
        return t["border"]
    if layer_id.startswith("water"):
        return t["water"]
    if layer_id.startswith("aeroway"):
        return t["special"]
    return t[{
        "background": "ground", "park": "park", "park_outline": "park", "landuse_residential": "built",
        "landcover_wood": "wood", "landcover_grass": "grass", "landcover_ice": "special", "landcover_sand": "sand",
        "landuse_pitch": "grass", "landuse_track": "grass", "landuse_cemetery": "grass", "landuse_hospital": "special",
        "landuse_school": "special", "building": "building",
    }[layer_id]]


def text_colour(layer_id, t):
    if layer_id.startswith("water"):
        return t["water_text"]
    if layer_id.startswith("highway"):
        return t["street"]
    if layer_id.startswith(("poi", "airport", "label_other", "label_state")):
        return t["quiet"]
    return t["text"]


# Seen from above and at rest: no relief, no 3D buildings, no patterns that only suit a light map.
DROPPED = {"natural_earth", "building-3d", "landcover_wetland", "road_area_pattern", "poi_r20"}


def make(source, t):
    style = copy.deepcopy(source)
    style["sources"].pop("ne2_shaded")
    layers = []
    for layer in style["layers"]:
        name, kind = layer["id"], layer["type"]
        if name in DROPPED:
            continue
        paint = layer.setdefault("paint", {})
        if kind == "symbol":
            if "text-field" in layer.get("layout", {}) and "shield" not in name:
                paint["text-color"] = text_colour(name, t)
                paint["text-halo-color"] = t["halo"]
                width = paint.get("text-halo-width")
                paint["text-halo-width"] = max(1.2, width) if isinstance(width, (int, float)) else 1.2
        else:
            paint[f"{kind}-color"] = colour(name, t)
            if kind == "fill":
                paint.pop("fill-outline-color", None)
                if name.startswith(("park", "land")):
                    paint["fill-opacity"] = 1 if name == "park" else 0.7
        if name == "building":
            layer.pop("maxzoom", None)  # The flat building also stands in for the 3D one.
            layer["minzoom"] = 14  # Further out, whole blocks merge into one shape.
        if name == "boundary_3":
            layer["maxzoom"] = 9  # Closer in, a dotted district border looks like a route.
        if name == "highway-name-major":
            layer["minzoom"] = 11
        if name == "highway-name-minor":
            layer["minzoom"] = 14
        layers.append(layer)
    # Buildings go under the roads, so that they never hide a street.
    building = next(x for x in layers if x["id"] == "building")
    layers.remove(building)
    layers.insert(next(i for i, x in enumerate(layers) if x["id"].startswith(("tunnel", "road"))), building)
    style["layers"] = layers
    return json.loads(json.dumps(style).replace("__TILEJSON_DOMAIN__", HOST))


if __name__ == "__main__":
    liberty = json.loads(pathlib.Path(sys.argv[1]).read_text())
    for theme, colours in THEMES.items():
        path = OUT / f"streets-{theme}.json"
        path.write_text(json.dumps(make(liberty, colours), separators=(",", ":"), ensure_ascii=False) + "\n")
        print(path.name, path.stat().st_size, "bytes")
