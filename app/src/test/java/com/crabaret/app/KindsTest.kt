package com.crabaret.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class KindsTest {
    @Test fun `each type of title leads to its page, and an unknown one nowhere`() {
        for (t in listOf("CollectionFolder", "UserView", "Folder")) assertEquals(t, Target.LIBRARY, target(t))
        assertEquals(Target.SEASON, target("Season"))
        // A folder never opens as a film
        for (t in listOf("Movie", "Series", "Episode", "Video", "MusicVideo", "Trailer")) assertEquals(t, Target.DETAILS, target(t))
        for (t in listOf("Photo", "PhotoAlbum", "BoxSet", "Audio", "")) assertEquals(t, Target.NOTHING, target(t))
    }
    private fun view(collection: String, type: String = "CollectionFolder") = item(JSONObject().put("Id", "x").put("Type", type).put("CollectionType", collection))

    @Test fun `libraries of all five kinds are shown, and no others`() {
        val all = listOf("movies", "tvshows", "homevideos", "musicvideos", "", "music", "books", "boxsets").map { view(it) }
        assertEquals(listOf("movies", "tvshows", "homevideos", "musicvideos", ""), libraries(all).map { it.collection })
    }
    @Test fun `each kind of library asks for its own titles`() {
        assertEquals(listOf("Movie", "Series", "Video", "MusicVideo", "Movie,Series,Video"), listOf("movies", "tvshows", "homevideos", "musicvideos", "").map { kinds(view(it)) })
    }
    @Test fun `the rows of home and music video libraries are wide, and ask for videos only`() {
        assertEquals("parentId=x&limit=16&includeItemTypes=Video", latest(view("homevideos")))
        assertEquals("parentId=x&limit=16", latest(view("movies")))
        val one = listOf(item(JSONObject().put("Id", "t").put("Type", "Video")))
        for ((kind, wide) in listOf("homevideos" to true, "musicvideos" to true, "movies" to false, "" to false))
            assertEquals(kind, listOf(wide), mainShelves(HomeParts(listOf(view(kind)), emptyList(), emptyList(), emptyList(), mapOf("x" to one), emptyMap(), emptyList())).map { it.wide })
    }
    @Test fun `what was found stands in its group, videos after the rest`() {
        val found = listOf("MusicVideo", "Video", "Episode", "Series", "Movie").map { item(JSONObject().put("Id", it).put("Type", it)) }
        assertEquals(listOf(SearchGroup.FILMS, SearchGroup.SERIES, SearchGroup.EPISODES, SearchGroup.VIDEOS, SearchGroup.MUSIC_VIDEOS), grouped(found).map { it.first })
        assertEquals(listOf("Movie", "Series", "Episode", "Video", "MusicVideo"), grouped(found).map { it.second.single().id })
        assertEquals("Movie,Series,Episode,Video,MusicVideo", SEARCHED)
    }
    @Test fun `every kind has its name, and an unknown one none`() {
        assertEquals(listOf(R.string.kind_movies, R.string.kind_shows, R.string.kind_homevideos, R.string.kind_musicvideos, R.string.kind_mixed), listOf("movies", "tvshows", "homevideos", "musicvideos", "mixed").map { kindName(it) })
        for (k in listOf("books", "music", "")) assertEquals(k, null, kindName(k))
    }
    @Test fun `the new kinds are offered to a server that takes them`() {
        val old = listOf("movies", "tvshows")
        for (s in listOf(null, Kind("Jellyfin", "10.11", 9), Kind("", ""), Kind(CRABARET, "0.5.4", 2, 1), Kind(CRABARET, "", 1, 1))) assertEquals("$s", old, offered(s))
        for (api in listOf(3, 4)) assertEquals(old + listOf("homevideos", "musicvideos", "mixed"), offered(Kind(CRABARET, "0.6.0", api, 1)))
    }
    @Test fun `a server from before the new kinds is behind this app, and still works`() {
        assertEquals(Fit.BEHIND, Kind(CRABARET, "0.5.4", 2, 1).fit); assertEquals(Fit.FINE, Kind(CRABARET, "0.6.0", 3, 1).fit)
        assertEquals(Fit.FINE, Kind(CRABARET, "0.7.0", 4, 1).fit); assertEquals(Fit.OTHER, Kind("Jellyfin", "10.11", 9).fit)
    }
    @Test fun `what a new folder holds is guessed from its name`() {
        val new = Kind(CRABARET, "0.6.0", 3, 1); val old = Kind(CRABARET, "0.5.4", 2, 1)
        for ((path, kind) in listOf("/srv/Music Videos" to "musicvideos", "/srv/home-videos/" to "homevideos", "D:\\Media\\Home Movies" to "homevideos", "/home/me/TV" to "tvshows", "/srv/Films" to "movies", "/home/videos/Films" to "movies"))
            assertEquals(path, kind, guess(path, new))
        assertEquals("movies", guess("/srv/Music Videos", old)); assertEquals("tvshows", guess("/srv/Shows", old))
    }
    @Test fun `films and series are listed all at once, as before`() {
        assertEquals("parentId=x&recursive=true&includeItemTypes=Movie&sortBy=SortName&sortOrder=Ascending", listing(view("movies"), 0, false))
        assertEquals("parentId=x&recursive=true&includeItemTypes=Movie,Series,Video&sortBy=DateCreated,SortName&sortOrder=Descending&filters=IsUnplayed", listing(view(""), 1, true))
        assertEquals(false, view("").levels)
    }
    @Test fun `home and music videos are listed level by level, folders first whatever the order`() {
        assertEquals("parentId=x&includeItemTypes=Folder,Video&sortBy=IsFolder,SortName&sortOrder=Ascending,Ascending", listing(view("homevideos"), 0, false))
        assertEquals("parentId=x&includeItemTypes=Folder,MusicVideo&sortBy=IsFolder,DateCreated,SortName&sortOrder=Ascending,Descending", listing(view("musicvideos"), 1, false))
    }
    @Test fun `all videos of a library, without its folders`() {
        assertEquals("parentId=x&recursive=true&includeItemTypes=Video&sortBy=SortName&sortOrder=Ascending", listing(view("homevideos"), 0, false, true))
        assertEquals("parentId=x&recursive=true&includeItemTypes=MusicVideo&sortBy=SortName&sortOrder=Ascending&filters=IsUnplayed", listing(view("musicvideos"), 0, true, true))
    }
    @Test fun `a folder is not taken for a mixed library`() {
        val f = view("", "Folder")
        assertEquals(true, f.levels)
        assertEquals("parentId=x&includeItemTypes=Folder,Video,MusicVideo&sortBy=IsFolder,SortName&sortOrder=Ascending,Ascending&filters=IsUnplayed", listing(f, 0, true))
    }
}
