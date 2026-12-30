package com.crabaret.app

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
}
