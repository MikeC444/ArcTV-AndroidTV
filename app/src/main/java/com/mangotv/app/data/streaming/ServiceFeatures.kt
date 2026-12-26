package com.mangotv.app.data.streaming

import com.mangotv.app.data.model.ContentType

/**
 * One tile of a service's own row. [id] is the name of its group of titles on the web app's server, [art] the title (IMDb id) whose picture is behind it, with
 * its own logo rather than the name in letters when [logo], and [tint] the colour laid over the picture.
 */
data class FeatureTile(val id: String, val name: String, val art: String, val tint: Long, val logo: Boolean = false, val note: String? = null)

/** What each service's page has that no other page has, the way Netflix's has its Top 10 (the web app's `domain/serviceFeatures.ts`). */
sealed interface ServiceFeature {
    val title: String

    /** The kind of title it is about, or null for both. The row is not shown while the page is set to the other kind. */
    val kind: ContentType?

    enum class TileLook { BRANDS, UNIVERSES, CHANNELS, FEARS }
    class Tiles(override val title: String, val look: TileLook, override val kind: ContentType?, val tiles: List<FeatureTile>) : ServiceFeature

    enum class TitlesLook(val count: Int) { CARDS(3), SPOTLIGHT(4), CAROUSEL(8), BOX_SETS(10) }
    /** The first titles of [group]; [all] is the heading when every one of them is listed (null: there is no way to list them). */
    class Titles(override val title: String, val look: TitlesLook, val group: String, val all: String? = null, val tile: FeatureTile? = null) : ServiceFeature {
        override val kind = ContentType.TV_SHOW
    }

    /** New episodes: Monday to Sunday when [week], and otherwise those of the last few days. */
    class Episodes(override val title: String, val week: Boolean) : ServiceFeature {
        override val kind = ContentType.TV_SHOW
    }
}

private const val PARAMOUNT = 0x00103AL
private const val BLOOD = 0x240000L

val SERVICE_FEATURES: Map<String, ServiceFeature> = mapOf(
    "disney" to ServiceFeature.Tiles(
        "Explore the brands", ServiceFeature.TileLook.BRANDS, null, listOf(
            FeatureTile("disney", "Disney", "tt2294629", 0x06143C),
            FeatureTile("pixar", "Pixar", "tt0114709", 0x08223E),
            FeatureTile("marvel", "Marvel", "tt0848228", 0x140000),
            FeatureTile("starwars", "Star Wars", "tt0076759", 0x000000, logo = true),
            FeatureTile("natgeo", "National Geographic", "tt7775622", 0x140E00)
        )
    ),
    "max" to ServiceFeature.Titles("HBO Originals", ServiceFeature.TitlesLook.CARDS, "originals", "HBO Originals", FeatureTile("dc", "DC", "tt0468569", 0x042268, note = "Batman, Superman and more")),
    "paramount" to ServiceFeature.Tiles(
        "Universes", ServiceFeature.TileLook.UNIVERSES, null, listOf(
            FeatureTile("startrek", "Star Trek", "tt0796366", PARAMOUNT, logo = true, note = "Every film and series"),
            FeatureTile("yellowstone", "Yellowstone", "tt4236770", PARAMOUNT, logo = true, note = "The show and its spin-offs"),
            FeatureTile("missionimpossible", "Mission: Impossible", "tt0117060", PARAMOUNT, logo = true, note = "The films and the series"),
            FeatureTile("spongebob", "SpongeBob", "tt0206512", PARAMOUNT, logo = true, note = "The show and the films")
        )
    ),
    "crunchyroll" to ServiceFeature.Episodes("New episodes this week", week = true),
    "prime" to ServiceFeature.Titles("Amazon Originals", ServiceFeature.TitlesLook.SPOTLIGHT, "originals", "Amazon Originals"),
    "apple" to ServiceFeature.Titles("Apple Originals", ServiceFeature.TitlesLook.CAROUSEL, "originals", "Apple Originals"),
    "hulu" to ServiceFeature.Episodes("New episodes", week = false),
    "iplayer" to ServiceFeature.Tiles(
        "Channels", ServiceFeature.TileLook.CHANNELS, ContentType.TV_SHOW, listOf(
            FeatureTile("one", "BBC One", "tt0436992", 0xD6281E),
            FeatureTile("two", "BBC Two", "tt2442560", 0x00806E),
            FeatureTile("three", "BBC Three", "tt5687612", 0xD60074),
            FeatureTile("four", "BBC Four", "tt4082744", 0x6244D6)
        )
    ),
    "shudder" to ServiceFeature.Tiles(
        "Pick your fear", ServiceFeature.TileLook.FEARS, ContentType.MOVIE, listOf(
            FeatureTile("slashers", "Slashers", "tt0077651", BLOOD),
            FeatureTile("zombies", "Zombies", "tt5700672", BLOOD),
            FeatureTile("ghosts", "Ghosts", "tt7069210", BLOOD),
            FeatureTile("monsters", "Monsters", "tt0084787", BLOOD),
            FeatureTile("possession", "Possession", "tt0070047", BLOOD)
        )
    ),
    "peacock" to ServiceFeature.Titles("Comfort TV", ServiceFeature.TitlesLook.BOX_SETS, "comfort")
)

/** What a chosen group is called above its titles, or null when the service has no such group. */
fun groupHeading(service: String, serviceName: String, group: String?): String? {
    val feature = SERVICE_FEATURES[service] ?: return null
    if (feature is ServiceFeature.Titles && feature.group == group && feature.all != null) return feature.all
    val tiles = when (feature) {
        is ServiceFeature.Tiles -> feature.tiles
        is ServiceFeature.Titles -> listOfNotNull(feature.tile)
        is ServiceFeature.Episodes -> emptyList()
    }
    return tiles.firstOrNull { it.id == group }?.let { "${it.name} on $serviceName" }
}
