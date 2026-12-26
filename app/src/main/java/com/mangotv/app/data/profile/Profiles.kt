package com.mangotv.app.data.profile

import androidx.annotation.DrawableRes
import com.mangotv.app.R
import kotlinx.serialization.Serializable

/**
 * ArcTV Plus profiles: up to [PROFILE_LIMIT] per account in any adult / kids mix, each with its own library (My List, Continue
 * Watching, history, settings, addons, Like / Not for me) and an optional 4-digit PIN. Plus only. The web app was first; its
 * docs/PROFILES.md is the shared contract, and the backend (`/user/profiles`, the `X-ArcTV-Profile` header) is in server/.
 */
@Serializable
data class Profile(
    val id: String,
    val name: String,
    /** One of [AVATARS]' ids (the web app and this one draw the same ids their own way). */
    val avatar: String,
    /** "adult" or "kids". */
    val kind: String = KIND_ADULT,
    /** The PIN itself never leaves the server; this only says one is needed to open, change or remove the profile. */
    val hasPin: Boolean = false,
    /** The account's own profile: always there, never removed, never a kids profile. */
    val isDefault: Boolean = false
) {
    val isKids: Boolean get() = kind == KIND_KIDS
}

const val KIND_ADULT = "adult"
const val KIND_KIDS = "kids"

/** An account can have this many profiles. (The backend enforces it too.) */
const val PROFILE_LIMIT = 5
const val PROFILE_NAME_MAX = 24
const val PIN_LENGTH = 4

fun isValidPin(pin: String): Boolean = pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }

/** A preset avatar: an illustrated picture ([res], app/src/main/res/drawable-nodpi/avatar_<id>.webp) and the colour behind the figure in it ([tone], 0xAARRGGBB). The ids are what is stored and what the web app also uses. */
data class Avatar(val id: String, val label: String, @DrawableRes val res: Int, val tone: Long)

val AVATARS: List<Avatar> = listOf(
    Avatar("fox", "Fox", R.drawable.avatar_fox, 0xFF055CDC),
    Avatar("cat", "Cat", R.drawable.avatar_cat, 0xFF6B31C5),
    Avatar("dog", "Dog", R.drawable.avatar_dog, 0xFFFBB607),
    Avatar("panda", "Panda", R.drawable.avatar_panda, 0xFF8D3FE8),
    Avatar("frog", "Frog", R.drawable.avatar_frog, 0xFFFEBC04),
    Avatar("owl", "Owl", R.drawable.avatar_owl, 0xFF5118A4),
    Avatar("ghost", "Ghost", R.drawable.avatar_ghost, 0xFF681DD6),
    Avatar("robot", "Robot", R.drawable.avatar_robot, 0xFFFEC412),
    Avatar("alien", "Alien", R.drawable.avatar_alien, 0xFFFA8223),
    Avatar("astronaut", "Astronaut", R.drawable.avatar_astronaut, 0xFF5C1AEC),
    Avatar("raccoon", "Raccoon", R.drawable.avatar_raccoon, 0xFF7725F6),
    Avatar("penguin", "Penguin", R.drawable.avatar_penguin, 0xFF1873F4),
    Avatar("octopus", "Octopus", R.drawable.avatar_octopus, 0xFF08BDC2),
    Avatar("dragon", "Dragon", R.drawable.avatar_dragon, 0xFF6924EE),
    Avatar("retro-tv", "Retro TV", R.drawable.avatar_retro_tv, 0xFF711CFC),
    Avatar("lion", "Lion", R.drawable.avatar_lion, 0xFF0D59D3)
)

/** Ids from the old colour-tile set that profiles may still carry, drawn as the nearest new picture. */
private val LEGACY_AVATARS = mapOf(
    "astro" to "astronaut", "monster" to "alien", "sunrise" to "fox", "ocean" to "octopus", "forest" to "frog",
    "violet" to "ghost", "ember" to "dragon", "mint" to "owl", "wave" to "penguin", "bolt" to "robot"
)

fun avatarById(id: String): Avatar = AVATARS.firstOrNull { it.id == (LEGACY_AVATARS[id] ?: id) } ?: AVATARS.first()

/**
 * Genres a kids profile never shows (Home, Movies, TV Shows, Search, Genres, "You may also like"), on top of whatever the profile
 * blocks itself. It works on the genres an addon reports: a title that comes with no genres can't be matched (same limit as
 * Blocked Genres).
 */
val KIDS_BLOCKED_GENRES: List<String> = listOf("Horror", "Thriller", "Crime", "War", "Mystery", "Film-Noir", "Adult")

/**
 * Does this launch start at "Who's watching?": every signed-in account (with Plus or without) is asked which profile to use, as long as profiles are
 * supported and there is one to pick, and none has been picked yet since the app started. Without Plus the only profile is the account's own, and the
 * screen also offers Add profile.
 */
fun needsProfilePicker(supported: Boolean, profileCount: Int, chosen: Boolean): Boolean =
    supported && profileCount >= 1 && !chosen

/** What the profile list should show: everything with Plus, only the account's own profile without it (nothing is deleted when Plus lapses). */
fun visibleProfiles(all: List<Profile>, plus: Boolean): List<Profile> = if (plus) all else all.filter { it.isDefault }

/** How a profile's PIN changes in an edit: left as it is, removed, or set to a new one. */
sealed interface PinChange {
    data object Keep : PinChange
    data object Remove : PinChange
    data class Set(val pin: String) : PinChange
}
