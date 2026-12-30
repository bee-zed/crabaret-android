package com.crabaret.app

// ---- what kinds of titles and libraries there are, and what the app does with each

/** Where opening a title leads. [NOTHING]: the app has no page for it. */
enum class Target { LIBRARY, SEASON, DETAILS, NOTHING }
fun target(type: String) = when (type) {
    "CollectionFolder", "UserView", "Folder" -> Target.LIBRARY
    "Season" -> Target.SEASON
    "Movie", "Series", "Episode", "Video", "MusicVideo", "Trailer" -> Target.DETAILS
    else -> Target.NOTHING
}
