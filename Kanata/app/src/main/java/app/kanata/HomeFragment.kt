package app.kanata

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.kanata.anilist.Anilist
import app.kanata.anilist.AnilistHomeViewModel
import app.kanata.anilist.HomeData
import app.kanata.anilist.getUserId
import app.kanata.appearance.AmbientDrawable
import app.kanata.appearance.Appearance
import app.kanata.appearance.ArtworkColor
import app.kanata.appearance.HomeContent
import app.kanata.appearance.HomeLayout
import app.kanata.databinding.FragmentHomeBinding
import app.kanata.home.CardStyle
import app.kanata.home.HomeRowAdapter
import app.kanata.media.Media
import app.kanata.media.SearchActivity
import app.kanata.settings.SettingsDialogFragment
import app.kanata.settings.UserInterfaceSettings
import app.kanata.user.ListActivity
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Home. One screen for everyone: signed out it leads with what is trending and offers to sign in, signed in it
 * leads with the user's own titles.
 *
 * What it shows is fixed by the data; how it is arranged is a [HomeLayout] the appearance engine picks once per
 * session: which title is featured, which of three hero presentations it gets, and the order and card style of
 * the sections. The search and profile buttons, and every action inside the hero, never change place.
 */
class HomeFragment : Fragment() {
    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    val model: AnilistHomeViewModel by activityViewModels()

    private var composed: HomeLayout? = null
    private var hero: View? = null
    private var heroImage: ImageView? = null
    private var heroColor: Int? = null
    private var parallax = false
    private var ambient: AmbientDrawable? = null
    private var homeGeneration = Appearance.homeGeneration
    private val sections = HashMap<Section, View>()
    private val pool = RecyclerView.RecycledViewPool()

    private enum class Section { CONTINUE_WATCHING, CONTINUE_READING, FOR_YOU, TRENDING, TRENDING_READS, HIDDEN_GEMS, DIFFERENT, PLANNED_WATCH, PLANNED_READ, FAV_ANIME, FAV_MANGA, LIBRARY, SIGN_IN }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        hero = null
        heroImage = null
        ambient = null
        composed = null
        sections.clear()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.homeHeader.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.homeSpace.updateLayoutParams { height += navBarHeight }
        binding.homeRefresh.setProgressViewOffset(false, statusBarHeight, statusBarHeight + 72f.px)

        binding.homeSearch.setSafeOnClickListener {
            startActivity(Intent(requireContext(), SearchActivity::class.java).putExtra("type", "ANIME"))
        }
        binding.homeUserAvatarContainer.setSafeOnClickListener {
            SettingsDialogFragment().show(parentFragmentManager, "dialog")
        }

        // Parallax: the hero artwork moves at half the speed of the page. One translation per scroll frame,
        // on a view that is its own render node, so nothing is laid out or redrawn for it
        binding.homeScroll.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, y, _, _ ->
            if (parallax) heroImage?.translationY = y * 0.45f
        })

        binding.homeRefresh.setOnRefreshListener { Refresh.activity[1]!!.postValue(true) }

        updateUser()
        model.home?.let { compose(it, animate = false) }

        val live = Refresh.activity.getOrPut(1) { MutableLiveData(false) }
        live.observe(viewLifecycleOwner) {
            if (it) {
                load()
                live.postValue(false)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!model.loaded) Refresh.activity[1]!!.postValue(true)
        // A new Home layout chosen in the Appearance Studio
        if (homeGeneration != Appearance.homeGeneration) {
            homeGeneration = Appearance.homeGeneration
            model.home?.let { compose(it, animate = false) }
        }
    }

    private fun updateUser() {
        val b = _binding ?: return
        if (Anilist.avatar != null) b.homeUserAvatar.loadImage(Anilist.avatar)
        hero?.let { bindGreeting(it) }
    }

    // ─── Loading ───

    private var loading = false

    private fun load() {
        if (loading) return
        loading = true
        val scope = viewLifecycleOwner.lifecycleScope
        scope.launch {
            val show = (loadData<UserInterfaceSettings>("ui_settings") ?: UserInterfaceSettings()).homeLayoutShow
            val data = HomeData()
            try {
                // First what decides the composition: the user's own titles, what is trending, something different
                withContext(Dispatchers.IO) {
                    getUserId { scope.launch(Dispatchers.Main) { updateUser() } }
                    model.loaded = true
                    data.signedIn = Anilist.userid != null
                    if (data.signedIn) {
                        if (show[0]) data.continueWatching = Anilist.query.continueMedia("ANIME")
                        if (show[3]) data.continueReading = Anilist.query.continueMedia("MANGA")
                        if (show[6]) data.forYou = Anilist.query.recommendations()
                    }
                    data.trending = Anilist.query.search("ANIME", perPage = 12, sort = "Trending", hd = true)?.results
                    data.differentGenre = HomeData.genreOfTheDay()
                    data.different = Anilist.query.search(
                        "ANIME", perPage = 12, sort = "Popular", genres = mutableListOf(data.differentGenre!!),
                        onList = if (data.signedIn) false else null, hd = true
                    )?.results
                }
                model.home = data
                compose(data, animate = true)

                // Then the rest, each section appearing in its place as it arrives
                suspend fun <T> then(section: Section, fetch: suspend () -> T, store: (T) -> Unit) {
                    val result = withContext(Dispatchers.IO) { fetch() }
                    store(result)
                    fill(section, data, animate = true)
                }
                then(Section.HIDDEN_GEMS, { Anilist.query.search("ANIME", page = HomeData.gemsPage(), perPage = 14, sort = "Score", hd = true)?.results }) { data.hiddenGems = it }
                then(Section.TRENDING_READS, { Anilist.query.search("MANGA", perPage = 12, sort = "Trending", hd = true)?.results }) { data.trendingReads = it }
                if (data.signedIn) {
                    then(Section.LIBRARY, { Anilist.query.getBannerImages() }) { data.listImages = it }
                    if (show[2]) then(Section.PLANNED_WATCH, { Anilist.query.continueMedia("ANIME", true) }) { data.plannedWatch = it }
                    if (show[5]) then(Section.PLANNED_READ, { Anilist.query.continueMedia("MANGA", true) }) { data.plannedRead = it }
                    if (show[1]) then(Section.FAV_ANIME, { Anilist.query.favMedia(true) }) { data.favAnime = it }
                    if (show[4]) then(Section.FAV_MANGA, { Anilist.query.favMedia(false) }) { data.favManga = it }
                }
            } finally {
                loading = false
                _binding?.homeRefresh?.isRefreshing = false
                _binding?.homeProgress?.visibility = View.GONE
            }
        }
    }

    // ─── Composition ───

    private fun order(layout: HomeLayout): List<Pair<Section, CardStyle>> {
        val s = Section.values()
        fun with(vararg lead: Pair<Section, CardStyle>): List<Pair<Section, CardStyle>> {
            // Whatever a composition doesn't place itself follows in the standard order, as posters
            val rest = s.filter { section -> lead.none { it.first == section } }.map { it to CardStyle.POSTER }
            return lead.toList() + rest
        }
        return when (layout) {
            HomeLayout.CINEMATIC -> with(
                Section.CONTINUE_WATCHING to CardStyle.CONTINUE, Section.SIGN_IN to CardStyle.POSTER, Section.TRENDING to CardStyle.RANKED,
                Section.CONTINUE_READING to CardStyle.CONTINUE, Section.LIBRARY to CardStyle.POSTER, Section.FOR_YOU to CardStyle.POSTER,
                Section.HIDDEN_GEMS to CardStyle.SPOTLIGHT,
            )
            HomeLayout.EDITORIAL -> with(
                Section.TRENDING to CardStyle.ROW, Section.SIGN_IN to CardStyle.POSTER, Section.CONTINUE_WATCHING to CardStyle.CONTINUE,
                Section.CONTINUE_READING to CardStyle.CONTINUE, Section.HIDDEN_GEMS to CardStyle.SPOTLIGHT, Section.FOR_YOU to CardStyle.POSTER,
                Section.LIBRARY to CardStyle.POSTER,
            )
            HomeLayout.ARTWORK   -> with(
                Section.CONTINUE_WATCHING to CardStyle.POSTER, Section.CONTINUE_READING to CardStyle.POSTER, Section.TRENDING to CardStyle.POSTER,
                Section.SIGN_IN to CardStyle.POSTER, Section.HIDDEN_GEMS to CardStyle.SPOTLIGHT, Section.FOR_YOU to CardStyle.POSTER,
                Section.TRENDING_READS to CardStyle.RANKED,
            )
            HomeLayout.CONTINUE  -> with(
                Section.CONTINUE_WATCHING to CardStyle.CONTINUE, Section.CONTINUE_READING to CardStyle.CONTINUE, Section.LIBRARY to CardStyle.POSTER,
                Section.PLANNED_WATCH to CardStyle.POSTER, Section.FOR_YOU to CardStyle.POSTER, Section.TRENDING to CardStyle.RANKED,
            )
            HomeLayout.DISCOVERY -> with(
                Section.DIFFERENT to CardStyle.SPOTLIGHT, Section.SIGN_IN to CardStyle.POSTER, Section.HIDDEN_GEMS to CardStyle.POSTER,
                Section.TRENDING to CardStyle.RANKED, Section.TRENDING_READS to CardStyle.POSTER, Section.FOR_YOU to CardStyle.POSTER,
            )
            HomeLayout.FOR_YOU   -> with(
                Section.FOR_YOU to CardStyle.SPOTLIGHT, Section.CONTINUE_WATCHING to CardStyle.CONTINUE, Section.TRENDING to CardStyle.POSTER,
                Section.HIDDEN_GEMS to CardStyle.POSTER, Section.CONTINUE_READING to CardStyle.CONTINUE, Section.TRENDING_READS to CardStyle.RANKED,
            )
        }
    }

    private var styles: Map<Section, CardStyle> = emptyMap()

    private fun compose(data: HomeData, animate: Boolean) {
        val b = _binding ?: return
        val layout = Appearance.homeLayout(
            HomeContent(
                hasContinue = !data.continueWatching.isNullOrEmpty() || !data.continueReading.isNullOrEmpty(),
                hasRecommendations = !data.forYou.isNullOrEmpty(),
                hasDiscovery = !data.different.isNullOrEmpty(),
            )
        )
        if (layout != composed) {
            composed = layout
            // A different composition: new hero, and empty shells for every section in this composition's order
            b.homeHero.removeAllViews()
            b.homeSections.removeAllViews()
            sections.clear()
            val heroLayout = when (layout) {
                HomeLayout.CINEMATIC, HomeLayout.CONTINUE -> R.layout.home_hero_cinematic
                HomeLayout.EDITORIAL, HomeLayout.FOR_YOU  -> R.layout.home_hero_editorial
                HomeLayout.ARTWORK, HomeLayout.DISCOVERY  -> R.layout.home_hero_artwork
            }
            val cinematic = heroLayout == R.layout.home_hero_cinematic
            hero = layoutInflater.inflate(heroLayout, b.homeHero, false).also { h ->
                b.homeHero.addView(h)
                heroImage = h.findViewById(R.id.heroImage)
                // Full-bleed artwork runs under the status bar; the other heroes start below it
                if (cinematic) {
                    h.updateLayoutParams { height += statusBarHeight }
                    h.findViewById<View>(R.id.heroGreetingBlock).updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
                } else h.updatePadding(top = h.paddingTop + statusBarHeight)
            }
            parallax = cinematic && Appearance.motionEnabled(requireContext())
            // Home has its own ambient light so the featured artwork can tint it; under a full-bleed hero it is
            // lit from below only, because the artwork melts into the plain background colour
            ambient = AmbientDrawable.from(requireContext()).also {
                it.topLight = !cinematic
                heroColor?.let { color -> it.tintTo(color, false) }
                b.homeRoot.background = it
            }
            val placed = order(layout)
            styles = placed.toMap()
            placed.forEach { (section, _) ->
                val shell = when (section) {
                    Section.SIGN_IN -> signIn(b.homeSections)
                    Section.LIBRARY -> library(b.homeSections)
                    else            -> layoutInflater.inflate(R.layout.home_section, b.homeSections, false)
                }
                shell.visibility = View.GONE
                b.homeSections.addView(shell)
                sections[section] = shell
            }
        }
        b.homeProgress.visibility = View.GONE
        bindHero(layout, data)
        Section.values().forEach { fill(it, data, animate) }
    }

    // ─── Hero ───

    private fun bindGreeting(h: View) {
        val now = Calendar.getInstance()
        val greeting = getString(
            when (now.get(Calendar.HOUR_OF_DAY)) {
                in 5..11  -> R.string.greeting_morning
                in 12..16 -> R.string.greeting_afternoon
                in 17..22 -> R.string.greeting_evening
                else      -> R.string.greeting_night
            }
        )
        h.findViewById<TextView>(R.id.heroDate).text = SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date())
        val name = Anilist.username
        h.findViewById<TextView>(R.id.heroGreeting).text = when {
            name == null                        -> greeting
            // The editorial hero has room for the name on a line of its own
            composed == HomeLayout.EDITORIAL || composed == HomeLayout.FOR_YOU -> "$greeting,\n$name"
            else                                -> "$greeting, $name"
        }
    }

    private fun featured(layout: HomeLayout, data: HomeData): Pair<Media, Int>? {
        val day = (System.currentTimeMillis() / 86_400_000L).toInt()
        fun List<Media>?.pick(offset: Int = 0): Media? = if (isNullOrEmpty()) null else this[(day + offset) % minOf(size, 5)]
        val pick = when (layout) {
            HomeLayout.CONTINUE  -> (data.continueWatching?.firstOrNull() ?: data.continueReading?.firstOrNull())?.let { it to R.string.home_pick_up }
            HomeLayout.FOR_YOU   -> data.forYou.pick()?.let { it to R.string.home_for_you }
            HomeLayout.DISCOVERY -> data.different.pick()?.let { it to R.string.home_different }
            HomeLayout.CINEMATIC -> data.trending.pick()?.let { it to R.string.home_trending }
            HomeLayout.EDITORIAL -> data.trending.pick(2)?.let { it to R.string.home_featured }
            HomeLayout.ARTWORK   -> data.trending.pick(1)?.let { it to R.string.home_trending }
        }
        return pick ?: listOf(data.trending, data.different, data.continueWatching, data.forYou).firstNotNullOfOrNull { it?.firstOrNull() }?.let { it to R.string.home_featured }
    }

    private fun bindHero(layout: HomeLayout, data: HomeData) {
        val h = hero ?: return
        bindGreeting(h)
        val content = h.findViewById<View>(R.id.heroContent)
        val actions = h.findViewById<View>(R.id.heroActions)
        val (media, overline) = featured(layout, data) ?: run {
            content.visibility = View.INVISIBLE
            actions.visibility = View.INVISIBLE
            return
        }
        content.visibility = View.VISIBLE
        actions.visibility = View.VISIBLE
        val context = requireContext()
        // Always the cover: AniList banners are wide strips that turn soft when cropped to a tall hero
        heroImage?.loadImage(media.cover)
        h.findViewById<TextView>(R.id.heroOverline).setText(overline)
        h.findViewById<TextView>(R.id.heroTitle).text = media.userPreferredName
        val started = (media.userProgress ?: 0) > 0
        h.findViewById<TextView>(R.id.heroMeta).text =
            if (started) HomeRowAdapter.progressText(context, media) else HomeRowAdapter.metaLine(context, media)
        h.findViewById<ProgressBar>(R.id.heroProgress).apply {
            val fraction = if (started) HomeRowAdapter.progressFraction(media) else null
            visibility = if (fraction == null) View.GONE else View.VISIBLE
            progress = ((fraction ?: 0f) * 100).toInt()
        }
        h.findViewById<MaterialButton>(R.id.heroPrimary).apply {
            setText(if (started) R.string.home_resume else if (media.anime != null) R.string.home_watch else R.string.home_read)
            setIconResource(if (media.anime != null) R.drawable.ic_round_play_arrow_24 else R.drawable.ic_round_import_contacts_24)
            setSafeOnClickListener { HomeRowAdapter.open(context, media, resume = true) }
        }
        h.findViewById<View>(R.id.heroInfo).setSafeOnClickListener { HomeRowAdapter.open(context, media, resume = false) }
        h.findViewById<View>(R.id.heroAdd).setSafeOnClickListener { HomeRowAdapter.edit(requireActivity(), media) }
        heroImage?.let { image ->
            ArtworkColor.load(image, media.cover) { color ->
                heroColor = color
                ambient?.tintTo(color, isResumed && Appearance.motionEnabled(context))
            }
        }
    }

    // ─── Sections ───

    private fun signIn(parent: ViewGroup): View = layoutInflater.inflate(R.layout.home_sign_in, parent, false).apply {
        findViewById<View>(R.id.loginButton).setOnClickListener { Anilist.loginIntent(requireActivity()) }
        findViewById<View>(R.id.loginDiscord).setOnClickListener { openLinkInBrowser(getString(R.string.discord)) }
        findViewById<View>(R.id.loginTelegram).setOnClickListener { openLinkInBrowser(getString(R.string.telegram)) }
        findViewById<View>(R.id.loginGithub).setOnClickListener { openLinkInBrowser(getString(R.string.github)) }
    }

    private fun openList(anime: Boolean) = startActivity(
        Intent(requireActivity(), ListActivity::class.java)
            .putExtra("anime", anime).putExtra("userId", Anilist.userid).putExtra("username", Anilist.username)
    )

    private fun library(parent: ViewGroup): View = layoutInflater.inflate(R.layout.home_library, parent, false).apply {
        findViewById<View>(R.id.homeAnimeList).setSafeOnClickListener { openList(true) }
        findViewById<View>(R.id.homeMangaList).setSafeOnClickListener { openList(false) }
    }

    private fun browse(type: String, sort: String? = null, genre: String? = null): () -> Unit = {
        startActivity(
            Intent(requireContext(), SearchActivity::class.java).putExtra("type", type).putExtra("search", true)
                .apply { sort?.let { putExtra("sortBy", it) }; genre?.let { putExtra("genre", it) } }
        )
    }

    private fun fill(section: Section, data: HomeData, animate: Boolean) {
        if (_binding == null) return
        val view = sections[section] ?: return
        var subtitle: String? = null
        var more: (() -> Unit)? = null
        val (title, items) = when (section) {
            Section.SIGN_IN           -> return reveal(view, !data.signedIn, animate)
            Section.LIBRARY           -> {
                data.listImages?.let {
                    view.findViewById<ImageView>(R.id.homeAnimeListImage).loadImage(it.getOrNull(0) ?: "https://bit.ly/31bsIHq")
                    view.findViewById<ImageView>(R.id.homeMangaListImage).loadImage(it.getOrNull(1) ?: "https://bit.ly/2ZGfcuG")
                }
                return reveal(view, data.signedIn && data.listImages != null, animate)
            }
            Section.CONTINUE_WATCHING -> { more = { openList(true) }; R.string.home_pick_up to data.continueWatching }
            Section.CONTINUE_READING  -> { more = { openList(false) }; R.string.home_keep_reading to data.continueReading }
            Section.FOR_YOU           -> R.string.home_for_you to data.forYou
            Section.TRENDING          -> { more = browse("ANIME", "Trending"); R.string.home_trending to data.trending }
            Section.TRENDING_READS    -> { more = browse("MANGA", "Trending"); R.string.home_trending_manga to data.trendingReads }
            Section.HIDDEN_GEMS       -> { more = browse("ANIME", "Score"); R.string.home_hidden_gems to data.hiddenGems }
            Section.DIFFERENT         -> { subtitle = data.differentGenre; more = browse("ANIME", genre = data.differentGenre); R.string.home_different to data.different }
            Section.PLANNED_WATCH     -> { more = { openList(true) }; R.string.home_planned_watch to data.plannedWatch }
            Section.PLANNED_READ      -> { more = { openList(false) }; R.string.home_planned_read to data.plannedRead }
            Section.FAV_ANIME         -> R.string.home_favourites_anime to data.favAnime
            Section.FAV_MANGA         -> R.string.home_favourites_manga to data.favManga
        }
        if (items.isNullOrEmpty()) return reveal(view, false, animate)
        val style = styles[section] ?: CardStyle.POSTER
        view.findViewById<TextView>(R.id.sectionTitle).setText(title)
        view.findViewById<TextView>(R.id.sectionSubtitle).apply {
            text = subtitle
            visibility = if (subtitle == null) View.GONE else View.VISIBLE
        }
        view.findViewById<View>(R.id.sectionMore).apply {
            visibility = if (more == null) View.GONE else View.VISIBLE
            setOnClickListener { more?.invoke() }
        }
        view.findViewById<RecyclerView>(R.id.sectionList).apply {
            if (style.vertical) {
                layoutManager = LinearLayoutManager(context)
                setBackgroundResource(R.drawable.bg_surface_card)
                val gutter = resources.getDimensionPixelSize(R.dimen.space_xl)
                val pad = resources.getDimensionPixelSize(R.dimen.space_sm)
                updateLayoutParams<ViewGroup.MarginLayoutParams> { marginStart = gutter; marginEnd = gutter }
                setPadding(pad, pad, pad, pad)
            } else {
                layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false).apply { initialPrefetchItemCount = 4 }
                setRecycledViewPool(pool)
                setHasFixedSize(true)
            }
            adapter = HomeRowAdapter(style, items, requireActivity())
        }
        reveal(view, true, animate)
    }

    /** Shows or hides a section. One that appears for the first time rises into place, once */
    private fun reveal(view: View, show: Boolean, animate: Boolean) {
        val wasVisible = view.visibility == View.VISIBLE
        view.visibility = if (show) View.VISIBLE else View.GONE
        if (!show || wasVisible || !animate || !Appearance.motionEnabled(view.context)) return
        view.alpha = 0f
        view.translationY = 20f.px.toFloat()
        view.animate().alpha(1f).translationY(0f)
            .setDuration(resources.getInteger(R.integer.motion_long).toLong())
            .setInterpolator(FastOutSlowInInterpolator()).start()
    }
}
