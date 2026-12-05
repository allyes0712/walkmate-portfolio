# Color Find Android library

`colorfind` is an Android AAR for recommending one color per local day and deciding
whether a photo contains its hue family. It has no Compose, Room, map, or app-screen
dependency. The host app owns its palette, UI, photo acquisition, selected accent
color, and database records.

Add `implementation(project(":colorfind"))` in a multi-module build. To use it in
another Android project, include this module as a Gradle project or build an AAR with
`./gradlew :colorfind:assembleRelease` and add that artifact as a dependency. Apps
with `minSdk < 26` should enable Java time desugaring for the daily/date APIs.

```kotlin
val palette = listOf(ColorFindColor("Blue", "#397FE7"), ColorFindColor("Red", "#F05A69"))
val daily = DailyColorRecommender(
    palette,
    SharedPreferencesColorRecommendationStore(context, "my_color_find")
)
val recommended = daily.recommend() // same result until the local date changes

val photoResult = PhotoColorAnalyzer().analyze(localPhotoFile, recommended.hex)
// Store recommended.hex and photoResult?.matched with your photo record.
// A user-selected accent or theme color is separate and may be any color.
val selectedAccentHex = "#8956CF"

val completed = TodayColorFindCompletion.wasFound(
    recommended.hex,
    myRecords.map { record ->
        ColorFindEvidence(record.timestampMillis, record.targetHex,
            record.matched, record.photoPath != null)
    }
)
```

`PhotoColorAnalyzer` samples bounded photo pixels in HSV. Defaults accept hue within
32°, saturation ≥ 0.16, value ≥ 0.12, and matching pixels covering at least 1% of
the sampled photo. Pass `ColorFamilyMatcher(ColorFamilyConfig(...))` to customize the
rule. An unreadable file or invalid target returns `null`. In the host app, remove or
invalidate photo evidence when the photo is deleted so completion reverts.

`DailyColorRecommender` filters palette entries below saturation 0.16 by default;
`minimumPaletteSaturation` can be changed when constructing it.
