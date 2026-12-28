package com.routune.app.maps

/** Quiet maps, so the route is the brightest thing on them. Places of interest and most labels are hidden. */
internal val DarkMapStyle = mapStyle(
    ground = "#0f1222", label = "#7d83a3", halo = "#0f1222", road = "#1f2540", highway = "#2b3258", water = "#0a1a33",
    park = "#121a2a",
)

internal val LightMapStyle = mapStyle(
    ground = "#eeedf5", label = "#6d7088", halo = "#ffffff", road = "#ffffff", highway = "#dcdaf0", water = "#cfe0f5",
    park = "#dfeadf",
)

private fun mapStyle(
    ground: String,
    label: String,
    halo: String,
    road: String,
    highway: String,
    water: String,
    park: String,
) = """
[
  {"elementType":"geometry","stylers":[{"color":"$ground"}]},
  {"elementType":"labels.text.fill","stylers":[{"color":"$label"}]},
  {"elementType":"labels.text.stroke","stylers":[{"color":"$halo"}]},
  {"elementType":"labels.icon","stylers":[{"visibility":"off"}]},
  {"featureType":"poi","stylers":[{"visibility":"off"}]},
  {"featureType":"poi.park","elementType":"geometry","stylers":[{"visibility":"on"},{"color":"$park"}]},
  {"featureType":"transit","stylers":[{"visibility":"off"}]},
  {"featureType":"administrative.land_parcel","stylers":[{"visibility":"off"}]},
  {"featureType":"road","elementType":"geometry","stylers":[{"color":"$road"}]},
  {"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"$highway"}]},
  {"featureType":"road.local","elementType":"labels","stylers":[{"visibility":"off"}]},
  {"featureType":"water","elementType":"geometry","stylers":[{"color":"$water"}]}
]
"""
