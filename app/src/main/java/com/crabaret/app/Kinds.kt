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

/** The libraries this app can show; one without a kind holds films and series */
fun libraries(all: List<Item>) = all.filter { it.collection in listOf("movies", "tvshows", "homevideos", "musicvideos", "") }
/** A home videos or music videos library */
val Item.ofVideos get() = collection == "homevideos" || collection == "musicvideos"
/** Its page goes level by level, with folders and videos: such a library, and every folder */
val Item.levels get() = type == "Folder" || ofVideos
/** The titles a library holds, as the server is asked for them: also for its rows on Home, so never folders */
fun kinds(view: Item) = when (view.collection) { "movies" -> "Movie"; "tvshows" -> "Series"; "homevideos" -> "Video"; "musicvideos" -> "MusicVideo"; else -> "Movie,Series,Video" }

/** The newest title whose picture can stand for a library that has none. Home and music videos have no scenery; their own pictures are wide. */
fun scene(view: Item) = "parentId=${view.id}&recursive=true&includeItemTypes=${if (view.ofVideos) kinds(view) else "Movie,Series,Video"}&imageTypes=${if (view.ofVideos) "Primary" else "Backdrop"}&sortBy=DateCreated&sortOrder=Descending&limit=1"

/** The new titles of a library. A Jellyfin server would add the photos of a home videos library. */
fun latest(view: Item) = "parentId=${view.id}&limit=16" + if (view.ofVideos) "&includeItemTypes=${kinds(view)}" else ""

/** The groups of what a search found, in the order they are shown */
enum class SearchGroup(val wide: Boolean) { FILMS(false), SERIES(false), EPISODES(true), VIDEOS(true), MUSIC_VIDEOS(true) }
fun grouped(found: List<Item>): List<Pair<SearchGroup, List<Item>>> {
    val of = found.groupBy { when (it.type) { "Series" -> SearchGroup.SERIES; "Episode" -> SearchGroup.EPISODES; "Video" -> SearchGroup.VIDEOS; "MusicVideo" -> SearchGroup.MUSIC_VIDEOS; else -> SearchGroup.FILMS } }
    return SearchGroup.values().mapNotNull { g -> of[g]?.let { g to it } }
}
const val SEARCHED = "Movie,Series,Episode,Video,MusicVideo"

/** What a Crabaret server's kind of library is called; null: a kind this app does not know. The server names a mixed library "mixed". */
fun kindName(kind: String): Int? = when (kind) { "movies" -> R.string.kind_movies; "tvshows" -> R.string.kind_shows; "homevideos" -> R.string.kind_homevideos; "musicvideos" -> R.string.kind_musicvideos; "mixed" -> R.string.kind_mixed; else -> null }

/** The kinds a folder can be added as. An older server refuses the new ones, or would take them for movies. */
fun offered(server: Kind?) = listOf("movies", "tvshows") + if (newKinds(server)) listOf("homevideos", "musicvideos", "mixed") else emptyList()
private fun newKinds(server: Kind?) = server != null && server.ours && server.api >= KINDS_API
/** What a folder probably holds, to begin with. Only its own name says whether it is videos: every path of a Linux computer may begin with "home". */
fun guess(path: String, server: Kind?): String {
    val name = path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')
    fun has(what: String, where: String) = Regex(what, RegexOption.IGNORE_CASE).containsMatchIn(where)
    return when {
        newKinds(server) && has("music.?videos?", name) -> "musicvideos"
        newKinds(server) && has("home.?(videos?|movies)", name) -> "homevideos"
        has("tv|show|serie", path) -> "tvshows"
        else -> "movies"
    }
}

/** An order of a list: by what, and which way round */
class Sort(val name: String, val by: String, val order: String)
val sorts = listOf(Sort("Name", "SortName", "Ascending"), Sort("Newest first", "DateCreated,SortName", "Descending"), Sort("Year", "PremiereDate,ProductionYear,SortName", "Descending"), Sort("Rating", "CommunityRating,SortName", "Descending"))

/** What the page of a library or a folder lists, as the query of /Items. A level holds what lies directly in it, folders first;
 *  everything else lists all titles of the library, however deep they lie. So does a library of videos when [flat] is asked for. */
fun listing(view: Item, sort: Int, unwatched: Boolean, flat: Boolean = false): String {
    val s = sorts[sort]
    // A folder does not say which kind of library it is in. Photos, which a Jellyfin server may hold beside the videos, are not asked for.
    val what = if (!view.levels || flat) "recursive=true&includeItemTypes=${kinds(view)}&sortBy=${s.by}&sortOrder=${s.order}"
    // The server takes one order for each key, so that the folders stay first also when the rest goes backwards
    else "includeItemTypes=Folder,${if (view.type == "Folder") "Video,MusicVideo" else kinds(view)}&sortBy=IsFolder,${s.by}&sortOrder=Ascending,${s.order}"
    return "parentId=${view.id}&$what" + if (unwatched) "&filters=IsUnplayed" else ""
}
