package app.kanata.home

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import app.kanata.R
import app.kanata.loadImage
import app.kanata.media.Media
import app.kanata.media.MediaDetailsActivity
import app.kanata.media.MediaListDialogSmallFragment
import app.kanata.setSafeOnClickListener
import java.io.Serializable

/** How a Home section shows its titles. Each style is its own card layout */
enum class CardStyle(val layout: Int, val vertical: Boolean = false) {
    POSTER(R.layout.item_home_poster),
    CONTINUE(R.layout.item_home_continue),
    SPOTLIGHT(R.layout.item_home_spotlight),
    RANKED(R.layout.item_home_ranked),
    ROW(R.layout.item_home_row, vertical = true),
}

/** Cards of one Home section. View types are the styles, so rows of the same style can share a view pool */
class HomeRowAdapter(
    private val style: CardStyle,
    private val items: List<Media>,
    private val activity: FragmentActivity,
) : RecyclerView.Adapter<HomeRowAdapter.Holder>() {

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.itemImage)
        val title: TextView = view.findViewById(R.id.itemTitle)
        val meta: TextView = view.findViewById(R.id.itemMeta)
        val badge: TextView? = view.findViewById(R.id.itemBadge)
        val rank: TextView? = view.findViewById(R.id.itemRank)
        val progress: ProgressBar? = view.findViewById(R.id.itemProgress)

        init {
            view.setSafeOnClickListener {
                items.getOrNull(bindingAdapterPosition)?.let { open(activity, it, resume = style == CardStyle.CONTINUE) }
            }
            view.setOnLongClickListener {
                items.getOrNull(bindingAdapterPosition)?.let { edit(activity, it) } ?: false
            }
        }
    }

    override fun getItemViewType(position: Int) = style.ordinal

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(style.layout, parent, false))

    // The editorial list shows a short top five; rows scroll as far as their content goes
    override fun getItemCount() = if (style.vertical) minOf(items.size, 5) else items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val media = items[position]
        val context = holder.itemView.context
        holder.title.text = media.userPreferredName
        holder.itemView.contentDescription = media.userPreferredName
        holder.rank?.text = (position + 1).toString()
        when (style) {
            CardStyle.CONTINUE  -> {
                holder.image.loadImage(media.banner ?: media.cover)
                holder.meta.text = progressText(context, media)
                holder.progress?.apply {
                    val fraction = progressFraction(media)
                    visibility = if (fraction == null) View.INVISIBLE else View.VISIBLE
                    progress = ((fraction ?: 0f) * 100).toInt()
                }
            }
            CardStyle.SPOTLIGHT -> {
                holder.image.loadImage(media.cover)
                holder.badge?.text = listOfNotNull(score(media), format(media)).joinToString("  ·  ")
                holder.meta.text = media.genres.take(3).joinToString("  ·  ")
            }
            else                -> {
                holder.image.loadImage(media.cover)
                holder.badge?.apply {
                    val s = score(media)
                    text = s
                    visibility = if (s == null) View.GONE else View.VISIBLE
                }
                holder.meta.text = when {
                    style == CardStyle.ROW                            -> metaLine(context, media, genres = 2)
                    media.userProgress != null && media.userProgress != 0 -> progressText(context, media)
                    else                                              -> media.genres.firstOrNull() ?: format(media) ?: ""
                }
            }
        }
    }

    companion object {
        fun open(context: Context, media: Media, resume: Boolean) {
            // cameFromContinue makes the details screen open on its Watch or Read tab
            context.startActivity(
                Intent(context, MediaDetailsActivity::class.java)
                    .putExtra("media", media.copy(cameFromContinue = resume) as Serializable)
            )
        }

        fun edit(activity: FragmentActivity, media: Media): Boolean {
            if (activity.supportFragmentManager.findFragmentByTag("list") != null) return false
            MediaListDialogSmallFragment.newInstance(media).show(activity.supportFragmentManager, "list")
            return true
        }

        fun score(media: Media): String? {
            val value = if (media.userScore != 0) media.userScore else media.meanScore ?: 0
            return if (value == 0) null else "★ " + (value / 10.0).toString()
        }

        fun format(media: Media): String? = when (val f = media.format) {
            null, "null"       -> null
            "TV", "OVA", "ONA" -> f
            "TV_SHORT"         -> "TV Short"
            "ONE_SHOT"         -> "One-shot"
            else               -> f.lowercase().replaceFirstChar { it.uppercase() }
        }

        private fun total(media: Media): Int? = media.anime?.totalEpisodes ?: media.manga?.totalChapters

        /** "Episode 5 of 12": the user's place in a title */
        fun progressText(context: Context, media: Media): String {
            val done = media.userProgress ?: 0
            val total = total(media)
            if (done == 0) return context.getString(R.string.home_not_started)
            // Someone who has finished five is on the sixth, unless that was the last
            val current = if (total != null && done >= total) total else done + 1
            val anime = media.anime != null
            return if (total != null) context.getString(if (anime) R.string.home_episode_of else R.string.home_chapter_of, current.toString(), total.toString())
            else context.getString(if (anime) R.string.home_episode else R.string.home_chapter, current.toString())
        }

        /** How far through a title the user is, or null when its length isn't known */
        fun progressFraction(media: Media): Float? {
            val total = total(media) ?: media.anime?.nextAiringEpisode ?: return null
            if (total <= 0) return null
            return ((media.userProgress ?: 0).toFloat() / total).coerceIn(0f, 1f)
        }

        /** "TV · 28 episodes · Adventure, Drama · ★ 9.1" */
        fun metaLine(context: Context, media: Media, genres: Int = 2): String = listOfNotNull(
            format(media),
            media.anime?.totalEpisodes?.let { context.getString(R.string.home_episodes_count, it.toString()) },
            media.manga?.totalChapters?.let { context.getString(R.string.home_chapters_count, it.toString()) },
            media.genres.take(genres).joinToString(", ").ifEmpty { null },
            score(media),
        ).joinToString("  ·  ")
    }
}
