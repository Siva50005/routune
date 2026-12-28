# Spotify App Remote refers to Jackson, which it does not use when Gson is present.
-dontwarn com.fasterxml.jackson.**
# App Remote exchanges its protocol types as JSON through Gson, which reads fields by reflection.
-keep class com.spotify.protocol.types.** { *; }

# An annotation that Spotify's SDK was compiled with and doesn't ship.
-dontwarn com.spotify.base.annotations.**
