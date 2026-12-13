package app.kanata.anime

import app.kanata.FileUrl
import app.kanata.parsers.VideoExtractor
import java.io.Serializable

data class Episode(
    val number: String,
    var link: String? = null,
    var title: String? = null,
    var desc: String? = null,
    var thumb: FileUrl? = null,
    var filler: Boolean = false,
    var selectedExtractor: String? = null,
    var selectedVideo: Int = 0,
    var selectedSubtitle: Int? = -1,
    var extractors: MutableList<VideoExtractor>?=null,
    @Transient var extractorCallback: ((VideoExtractor) -> Unit)?=null,
    var allStreams: Boolean = false,
    var watched: Long? = null,
    var maxLength: Long? = null,
    val extra: Any?=null,
    var linksLoadedAt: Long = 0,
    var ownLinks: MutableList<VideoExtractor> = mutableListOf(),

    ) : Serializable {

    /**
     * Stream links are signed and expire, so links extracted a while ago (preloaded, or left open)
     * are dropped to be extracted again rather than handed to the player dead.
     * Links the user pasted are kept in [ownLinks], so they come back with the new ones
     * **/
    fun dropExpiredLinks() {
        if (extractors != null && System.currentTimeMillis() - linksLoadedAt > LINK_LIFETIME) {
            extractors = null
            allStreams = false
        }
    }

    companion object {
        private const val LINK_LIFETIME = 30 * 60 * 1000L
    }
}
