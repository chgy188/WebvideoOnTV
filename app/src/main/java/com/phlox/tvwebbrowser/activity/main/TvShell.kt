package com.phlox.tvwebbrowser.activity.main

import android.net.Uri
import com.phlox.tvwebbrowser.webengine.WebEngineFactory
import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.phlox.tvwebbrowser.utils.launchForResult
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.text.format.DateUtils
import android.widget.RelativeLayout
import android.view.KeyEvent
import android.os.SystemClock
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import android.view.animation.DecelerateInterpolator
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.phlox.tvwebbrowser.AppContext
import com.phlox.tvwebbrowser.browser.HomePageUrl
import com.phlox.tvwebbrowser.Config
import com.phlox.tvwebbrowser.TVBro
import com.phlox.tvwebbrowser.R
import com.phlox.tvwebbrowser.activity.PictureInPictureActivity
import com.phlox.tvwebbrowser.activity.main.dialogs.favorites.AddCardQrPanel
import com.phlox.tvwebbrowser.activity.main.dialogs.favorites.FavoriteEditorDialog
import com.phlox.tvwebbrowser.activity.main.view.ActionBar
import com.phlox.tvwebbrowser.activity.main.view.HomeCardsView
import com.phlox.tvwebbrowser.activity.main.view.PageLoadingView
import com.phlox.tvwebbrowser.activity.main.view.BookmarksPanelView
import com.phlox.tvwebbrowser.activity.main.view.ClearDownloadsDialog
import com.phlox.tvwebbrowser.activity.main.view.PopupMenuView
import com.phlox.tvwebbrowser.activity.main.view.SiteSettingsView
import com.phlox.tvwebbrowser.activity.main.view.TabMenuView
import com.phlox.tvwebbrowser.activity.main.view.TvFindBarView
import com.phlox.tvwebbrowser.activity.main.view.TvSendScreenView
import com.phlox.tvwebbrowser.activity.main.view.tabs.TabsAdapter.Listener
import com.phlox.tvwebbrowser.browser.BrowserUiEvent
import com.phlox.tvwebbrowser.browser.DownloadEvent
import com.phlox.tvwebbrowser.browser.DownloadsModel
import com.phlox.tvwebbrowser.browser.StreamDownloads
import com.phlox.tvwebbrowser.browser.search.SearchEngineSuggestions
import com.phlox.tvwebbrowser.browser.CurrentTabState
import com.phlox.tvwebbrowser.databinding.ActivityMainBinding
import com.phlox.tvwebbrowser.model.BrowserTab
import com.phlox.tvwebbrowser.model.Download
import com.phlox.tvwebbrowser.send.CloudInbox
import com.phlox.tvwebbrowser.send.LocalSendPage
import com.phlox.tvwebbrowser.send.SendRules
import com.phlox.tvwebbrowser.send.SendSession
import com.phlox.tvwebbrowser.send.SendSettings
import com.phlox.tvwebbrowser.utils.VoiceSearchHelper
import com.phlox.tvwebbrowser.utils.BaseAnimationListener
import com.phlox.tvwebbrowser.utils.activemodel.ActiveModelsRepository
import com.phlox.tvwebbrowser.webengine.CursorModes
import com.phlox.tvwebbrowser.webengine.EngineUiHost
import com.phlox.tvwebbrowser.webengine.virtualCursor
import com.phlox.tvwebbrowser.webengine.findInPage
import com.phlox.tvwebbrowser.webengine.mediaPlayback
import com.phlox.tvwebbrowser.webengine.MediaState
import com.phlox.tvwebbrowser.webengine.PageVideosSupport
import com.phlox.tvwebbrowser.webengine.MediaCommand
import com.phlox.tvwebbrowser.activity.main.view.PlayerScreenView
import com.phlox.tvwebbrowser.activity.main.view.QuickPanelView
import com.phlox.tvwebbrowser.activity.main.view.PlayerPanelView
import com.phlox.tvwebbrowser.player.PictureInPicturePlayback
import com.phlox.tvwebbrowser.webengine.DownloadRequest
import com.phlox.tvwebbrowser.webengine.pageVideosSupport
import com.phlox.tvwebbrowser.webengine.PageVideo
import com.phlox.tvwebbrowser.webengine.PageVideoMatch
import com.phlox.tvwebbrowser.profile.ProfileLock
import com.phlox.tvwebbrowser.profile.ProfilePolicy
import com.phlox.tvwebbrowser.profile.kidsTitle
import com.phlox.tvwebbrowser.utils.ExternalVideoPlayer
import com.phlox.tvwebbrowser.activity.main.view.VideosPanelView
import com.phlox.tvwebbrowser.model.FavoriteItem
import com.phlox.tvwebbrowser.widgets.NotificationView
import com.phlox.tvwebbrowser.widgets.cursor.CursorDrawerDelegate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * The TV look: the bar above the page (its row of buttons and the address, and the tabs; opened and
 * closed with Back), its panels and menus, and the virtual cursor.
 */
class TvShell(private val host: BrowserShell.Host) : BrowserShell, ActionBar.Callback {
    companion object {
        private val TAG = TvShell::class.java.simpleName
        /** 改造版不要浏览器顶部那一排（地址栏 + 标签栏） */
        const val TOP_BAR_ENABLED = false
    }

    private val activity = host.activity
    /** Recognizes speech for the bookmarks search and Find in page (not for the search of the bar, which shows the page) */
    private val bookmarksVoiceSearch = VoiceSearchHelper(activity, ::showMessage)
    private val controller = host.controller
    private val settingsModel = host.settingsModel
    private val lifecycleScope = activity.lifecycleScope
    private val uiHandler = Handler(Looper.getMainLooper())
    private val vb = ActivityMainBinding.inflate(activity.layoutInflater)

    override val root: View get() = vb.root
    override val tabsContainer: ViewGroup get() = vb.flWebViewContainer
    override val screenOrientation: Int get() = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

    //remotes the system takes for keyboards have no Tab to leave a text field
    override val keyboardArrowsLeaveTextFields: Boolean get() = true

    private val progressBarHideRunnable: Runnable = Runnable {
        val anim = AnimationUtils.loadAnimation(activity, android.R.anim.fade_out)
        anim.setAnimationListener(object : BaseAnimationListener() {
            override fun onAnimationEnd(animation: Animation) {
                vb.progressBar.visibility = View.GONE
            }
        })
        vb.progressBar.startAnimation(anim)
    }

    private val displayThumbnailRunnable = object : Runnable {
        var tabState: BrowserTab? = null
        override fun run() = displayThumbnail(tabState)
    }

    private val tabsListener = object : Listener {
        override fun onTitleChanged(index: Int) {
            Log.d(TAG, "onTitleChanged: $index")
            val tab = tabByTitleIndex(index)
            vb.vActionBar.setAddressBoxText(tab?.url ?: "")
            uiHandler.removeCallbacks(displayThumbnailRunnable)
            displayThumbnailRunnable.tabState = tab
            uiHandler.postDelayed(displayThumbnailRunnable, 200)
        }

        override fun onTitleSelected(index: Int) {
            syncTabWithTitles()
            hideMenuOverlay()
        }

        override fun onAddNewTabSelected() {
            openHomeTab(controller.tabsStates.size)
        }

        override fun showTabMenu(tab: BrowserTab, view: View) {
            tabOptionsHintAnchor = null
            vb.llTabOptionsHint.visibility = View.GONE
            vb.vTabMenu.show(tab, view, controller.tabsStates.indexOf(tab), controller.tabsStates.size)
        }
    }

    private val tabMenuCallback = object : TabMenuView.Callback {
        override fun closeTab(tab: BrowserTab) = closeTabInPlace(tab)

        override fun closeOtherTabs(tab: BrowserTab) {
            //the kept tab becomes the current one; the bar stays open
            controller.closeOtherTabs(tab)
            vb.vTabs.post { vb.vTabs.focusTab(tab) }
        }

        override fun openNewTabToTheRight(tab: BrowserTab) {
            openHomeTab(controller.tabsStates.indexOf(tab) + 1)
        }

        override fun moveTab(tab: BrowserTab, offset: Int) {
            if (!controller.moveTab(tab, offset)) return
            //the tab keeps its view (and the focus) when it moves; the tab it traded places with stays in view
            vb.vTabs.post {
                vb.vTabs.focusTab(tab)
                vb.vTabs.scrollToShow(controller.tabsStates.indexOf(tab) - offset)
            }
        }
    }

    /** A tab opened with the home page, waiting for the page to put the cursor on its search bar */
    private var tabForSearchBarCursor: BrowserTab? = null

    /**
     * Opens a tab with the home page at [index]; the bar hides, and the cursor goes to the search bar.
     * A blank home page has nothing to do on it: the bar stays (or opens) with the focus on the address.
     */
    private fun openHomeTab(index: Int) {
        if (settingsModel.homePageMode != Config.HomePageMode.BLANK) {
            tabForSearchBarCursor = host.openInNewTab(settingsModel.homePage, index)
            return
        }
        val barOpen = vb.rlActionBar.isVisible && !menuOverlayClosing
        if (!barOpen) showPage()
        val tab = controller.openInNewTab(settingsModel.homePage, index, navigateImmediately = true) ?: return
        if (!barOpen) {
            showMenuOverlay()
            return
        }
        //the strip previews the new tab (it follows the current one): its page is under the bar, covered
        coverPage(true)
        //a bar still taking the picture of the page shows the tab and focuses the address once it is in place
        if (menuOverlayCapture == null) {
            showPreview(tab)
            vb.vActionBar.catchFocus()
        }
    }

    override fun openNewTab() = openHomeTab(controller.tabsStates.size)

    /**
     * Closes the tab of the strip, not necessarily the current one. The bar stays open (to close more
     * tabs), and the focus goes to the tab that takes its place (the next one, the previous one if it was
     * the last), before the tab is removed: the strip loses the focus if the focused view is removed.
     */
    private fun closeTabInPlace(tab: BrowserTab) {
        val tabs = controller.tabsStates
        val index = tabs.indexOf(tab)
        if (index == -1) return
        val neighbour = tabs.getOrNull(index + 1) ?: tabs.getOrNull(index - 1)
        if (neighbour != null) {
            vb.vTabs.focusTab(neighbour)
        }
        controller.closeTab(tab)
        //closing the only tab opens a new one with the home page
        val focusTarget = neighbour ?: controller.currentTab.value
        if (focusTarget != null) {
            vb.vTabs.post { vb.vTabs.focusTab(focusTarget) }
        }
        val name = tab.title.ifEmpty { tab.url }
        NotificationView.show(vb.rlRoot, R.drawable.ic_close, activity.getString(R.string.tab_closed, name))
    }

    /** The focused tab of the strip that the "Tab options" hint is under (Down opens its menu) */
    private var tabOptionsHintAnchor: View? = null

    private val tabOptionsHintFocusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
        val showHint = newFocus != null && newFocus.tag is BrowserTab && !vb.vTabMenu.isOpen && vb.rlActionBar.isVisible
        tabOptionsHintAnchor = if (showHint) newFocus else null
        placeTabOptionsHint()
    }

    /** The hint follows its tab when the tab moves or the strip scrolls */
    private val tabOptionsHintDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (tabOptionsHintAnchor != null) placeTabOptionsHint()
        true
    }

    private fun placeTabOptionsHint() {
        val hint = vb.llTabOptionsHint
        val anchor = tabOptionsHintAnchor
        if (anchor == null || !anchor.isAttachedToWindow || !anchor.hasFocus()) {
            tabOptionsHintAnchor = null
            hint.visibility = View.GONE
            return
        }
        val tabPosition = IntArray(2).also { anchor.getLocationInWindow(it) }
        val rootPosition = IntArray(2).also { vb.rlRoot.getLocationInWindow(it) }
        val x = (tabPosition[0] - rootPosition[0] + activity.resources.getDimensionPixelSize(R.dimen.ds_tab_hint_offset_x)).toFloat()
        val y = (tabPosition[1] - rootPosition[1] + anchor.height +
                activity.resources.getDimensionPixelSize(R.dimen.ds_tab_hint_offset_y)).toFloat()
        if (hint.translationX != x) hint.translationX = x
        if (hint.translationY != y) hint.translationY = y
        hint.visibility = View.VISIBLE
    }

    override fun closeWindow() = host.closeWindow()

    //the bar stays open: the page under it is updated when it finishes loading
    override fun navigateBack() {
        //a dimmed Back does nothing (Back of the remote opens and closes the bar)
        controller.goBack()
    }

    override fun navigateForward() = controller.goForward()

    override fun reloadOrStop() {
        if (controller.currentTabState.value.loading) {
            controller.stopLoading()
        } else {
            controller.reload()
        }
    }

    /** The Videos button of the bar */
    override fun showPageVideos() {
        vb.vVideosPanel.show(vb.vActionBar.videosButton, vb.vActionBar.functionsGroup)
    }

    private val videosCallback = object : VideosPanelView.Callback {
        //the video the page plays goes on from where it is
        override fun play(video: PageVideo) {
            val playing = isPageMedia(video)
            openBuiltInPlayer(video, if (playing) mediaPosition() else 0.0, pageMedia = playing)
        }

        override fun openInOtherApp(video: PageVideo) {
            this@TvShell.openInOtherApp(video)
        }

        override fun copyLink(video: PageVideo) = host.copyToClipboard(video.url)

        override fun download(video: PageVideo) = downloadVideo(video) { options ->
            vb.vVideosPanel.showDownloadChoices(video, options) { startStreamDownload(video, it) }
        }
    }

    /** Reading the playlists of a stream to download */
    private var streamLookup: Job? = null

    /**
     * Downloads a file as it is; for a stream, reads its qualities first: one is downloaded at once, more are
     * offered by [choose], a stream that can not be saved is explained in a toast
     */
    private fun downloadVideo(video: PageVideo, choose: (List<StreamDownloads.Option>) -> Unit) {
        val cookies = controller.currentTab.value?.webEngine?.getCookies(video.url)
        if (!StreamDownloads.isDownloadable(video)) {
            host.download(DownloadRequest.forLink(video.url, video.pageUrl ?: "", video.userAgent, cookies))
            return
        }
        if (streamLookup?.isActive == true) return
        streamLookup = lifecycleScope.launch {
            when (val result = StreamDownloads.options(video, cookies)) {
                is StreamDownloads.Result.Refused ->
                    showMessage(R.drawable.ic_downloads, activity.getString(R.string.stream_download_failed,
                        DownloadRowText(activity).reason(result.error)))
                is StreamDownloads.Result.Options ->
                    if (result.options.size == 1) startStreamDownload(video, result.options.single()) else choose(result.options)
            }
        }
    }

    private fun startStreamDownload(video: PageVideo, option: StreamDownloads.Option) {
        val cookies = controller.currentTab.value?.webEngine?.getCookies(video.url)
        val title = video.title?.takeIf { it.isNotBlank() } ?: controller.currentTab.value?.title
        host.download(StreamDownloads.request(video, option, title, cookies))
    }

    /** In a player app chosen in the dialog of Android; @return false if there is none (the user is told) */
    private fun openInOtherApp(video: PageVideo): Boolean {
        if (!policy.externalApps) return false
        val cookies = controller.currentTab.value?.webEngine?.getCookies(video.url)
        val opened = ExternalVideoPlayer.open(activity, video, cookies)
        if (!opened) NotificationView.show(vb.rlRoot, R.drawable.ic_video, activity.getString(R.string.err_no_video_player))
        return opened
    }

    /** The [video] is the one the media of the page plays (by address: the list may tell more about it than its frame) */
    private fun isPageMedia(video: PageVideo): Boolean =
        video.url == mediaVideo?.url || mediaVideoChoices.any { it.url == video.url }

    /** The engine of the shown tab, if it has one yet (back from the picture-in-picture window to a new activity) */
    private val currentEngine get() = controller.currentTab.value?.takeIf { it.isWebEngineCreated }?.webEngine

    /**
     * Plays the [video] in the built-in player from [startPosition] seconds: the bar closes and the page pauses its
     * media (the player plays it instead). A page in fullscreen stays so under the player: [pageMedia] (the video the
     * page plays) goes back to it from where the player is. [auto]: the rules opened it ([PlayerChoice]), and the
     * page gets the video back if it does not start. The first few times a toast tells what the player is for, once
     * the video shows ([PlayerScreenView.Callback.onFirstFrame]).
     */
    private fun openBuiltInPlayer(video: PageVideo, startPosition: Double, pageMedia: Boolean, auto: Boolean = false) {
        //the player fetches the video itself: not of a site the site filter blocks
        val filter = WebEngineFactory.siteFilter
        if (filter != null && filter.active && filter.check(Uri.parse(video.url), false,
                controller.currentTab.value?.url?.let(Uri::parse)) != null) {
            if (!auto) NotificationView.show(vb.rlRoot, R.drawable.ic_video,
                activity.getString(com.phlox.tvwebbrowser.common.R.string.site_blocked_title))
            return
        }
        //one video at a time: it ends the picture-in-picture window
        PictureInPicturePlayback.end()
        coverPageWithPlayer()
        val state = controller.currentTabState.value
        vb.vPlayerScreen.show(video, startPosition, pageMedia, auto, title = state.title, site = state.host)
    }

    /** The bar closes and the page pauses its media before the player shows */
    private fun coverPageWithPlayer() {
        vb.vVideosPanel.hide()
        hideMenuOverlay()
        //the keys and the seek bar are the player's: before the pause, which would show the bar of the page
        videoMode.suspended = true
        playerChoice.playerOpen = true
        currentEngine?.mediaPlayback?.pausePlayback()
    }

    override fun showPictureInPicturePlayer(): Boolean {
        val player = PictureInPicturePlayback.takeBack() ?: return true
        coverPageWithPlayer()
        val video = player.state.value?.video
        val state = controller.currentTabState.value
        vb.vPlayerScreen.adopt(player, pageMedia = video != null && isPageMedia(video), title = state.title, site = state.host)
        return true
    }

    private val playerCallback = object : PlayerScreenView.Callback {
        override fun cookies(url: String): String? = controller.currentTab.value?.webEngine?.getCookies(url)

        override fun openInOtherApp(video: PageVideo): Boolean = this@TvShell.openInOtherApp(video)

        override fun download(video: PageVideo) = downloadVideo(video) { options ->
            vb.vPlayerScreen.showDownloadChoices(video, options) { startStreamDownload(video, it) }
        }

        override fun onClosed(exit: PlayerScreenView.Exit, position: Double?) {
            //the activity ends, or the player of the picture-in-picture window takes the place of this one
            if (exit == PlayerScreenView.Exit.CLOSED) return
            if (exit == PlayerScreenView.Exit.PAGE) {
                playerChoice.playerOpen = false
                videoMode.suspended = false
                return
            }
            val engine = currentEngine
            val media = engine?.mediaPlayback
            when (exit) {
                PlayerScreenView.Exit.SITE_PLAYER, PlayerScreenView.Exit.FAILED -> {
                    position?.let { media?.seekTo(it) }
                    media?.resumePlayback()
                    //the page keeps its videos: the rules do not take them again
                    playerChoice.keepPagePlayer()
                    if (exit == PlayerScreenView.Exit.FAILED) {
                        NotificationView.show(vb.rlRoot, R.drawable.ic_play_circle,
                            activity.getString(R.string.player_fallback), top = true)
                    }
                }
                PlayerScreenView.Exit.BACK -> position?.let { media?.seekTo(it) }
                else -> {}
            }
            playerChoice.playerOpen = false
            val leaveFullscreen = fullscreen && (exit == PlayerScreenView.Exit.BACK || exit == PlayerScreenView.Exit.ELSEWHERE)
            if (leaveFullscreen) {
                //the video mode of the page stays off until fullscreen is gone: no seek bar meanwhile
                engine?.hideFullscreenView()
            } else {
                videoMode.suspended = false
            }
            //in fullscreen the fullscreen view of the page kept the focus (the view of the engine is hidden behind it)
            if (!fullscreen) engine?.getView()?.requestFocus()
        }

        //the intro tells what the player gives: when it plays (not over the error of a video that does not start)
        override fun onFirstFrame() {
            val config = AppContext.provideConfig()
            if (config.builtInPlayerIntroShown >= Config.BUILT_IN_PLAYER_INTRO_TIMES) return
            config.builtInPlayerIntroShown++
            NotificationView.show(vb.rlRoot, R.drawable.ic_play_circle, activity.getString(R.string.player_opened), top = true)
        }

        override fun openPictureInPicture() = PictureInPictureActivity.start(activity)

        override fun sitePlayer(): PlayerScreenView.SitePlayer? {
            val host = controller.currentTabState.value.host.ifEmpty { return null }
            return PlayerScreenView.SitePlayer(host, controller.builtInPlayerSetting(host),
                AppContext.provideConfig().builtInPlayerByDefault)
        }

        override fun setSitePlayer(builtIn: Boolean?) {
            val host = controller.currentTabState.value.host.ifEmpty { return }
            controller.setBuiltInPlayer(host, builtIn)
            playerChoice.builtInPlayerPreferred = controller.prefersBuiltInPlayer(host)
        }
    }

    override fun onMediaCommand(command: MediaCommand): Boolean = vb.vPlayerScreen.mediaCommand(command)

    /** The Downloads button of the bar */
    override fun showDownloads() {
        if (!policy.downloads) return
        vb.vDownloadsPanel.show(vb.vActionBar.downloadsButton, vb.vActionBar.functionsGroup)
    }

    override fun showAllDownloads(focusId: Long?) {
        if (!policy.downloads) return
        vb.vDownloadsPanel.hide()
        vb.vDownloadsScreen.show(focusId)
    }

    private val downloadsModel = ActiveModelsRepository.get(DownloadsModel::class, activity)
    /** What the profile of this process refuses is not shown */
    private val policy = ProfilePolicy.current

    private val downloadsCallback = object : DownloadsNavigator.ShellCallback {
        override val downloads get() = downloadsModel.downloads
        override val downloadCommands get() = host.downloadCommands
        override val downloadDevice = DeviceDownloads(activity)

        override fun showMessage(icon: Int, message: String) {
            NotificationView.show(vb.rlRoot, icon, message)
        }

        override fun confirmClearAll(request: DownloadsNavigator.ClearAllRequest, onConfirm: (Boolean) -> Unit) =
            ClearDownloadsDialog.show(activity, request, onConfirm)
    }

    /** All downloads closed: the focus goes back to the bar, or to the page if the bar is closed */
    private fun onDownloadsScreenClosed() {
        if (vb.rlActionBar.isVisible) {
            vb.vActionBar.downloadsButton.requestFocus()
        } else {
            controller.currentTab.value?.webEngine?.getView()?.requestFocus()
        }
    }

    /** Toasts tell when downloads end; the panel is not opened by itself (it would take the remote from the page) */
    private fun onDownloadEvent(event: DownloadEvent) {
        when (event) {
            //over the player at the top: its seek bar is at the bottom, and its layer is above the toasts there
            is DownloadEvent.Completed -> NotificationView.show(vb.rlRoot, R.drawable.ic_downloads,
                activity.getString(R.string.download_complete_named, event.item.filename), top = vb.vPlayerScreen.isOpen)
            is DownloadEvent.Failed -> NotificationView.show(vb.rlRoot, R.drawable.ic_error,
                activity.getString(R.string.download_failed_named, event.item.filename), top = vb.vPlayerScreen.isOpen)
        }
    }

    private fun showHistory() {
        vb.vPopupMenu.hide()
        vb.vHistoryScreen.show()
    }

    private val historyCallback = object : HistoryNavigator.ShellCallback {
        override fun open(url: String) {
            hideMenuOverlay()
            host.navigate(url)
        }

        override fun openInNewTab(url: String) {
            host.openInNewTab(url, controller.tabsStates.size)
        }

        override fun showMessage(icon: Int, message: String) {
            NotificationView.show(vb.rlRoot, icon, message)
        }

        override fun confirm(message: String, action: () -> Unit) {
            AlertDialog.Builder(activity)
                .setMessage(message)
                .setPositiveButton(R.string.delete) { _, _ -> action() }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        override fun startVoiceSearch(onResult: (String) -> Unit) = bookmarksVoiceSearch.recognize(onResult)
    }

    /** The history closed: the focus goes back to the ⋮ button of the bar, or to the page if the bar is closed */
    private fun onHistoryScreenClosed() {
        if (vb.rlActionBar.isVisible) {
            vb.vActionBar.moreButton.requestFocus()
        } else {
            controller.currentTab.value?.webEngine?.getView()?.requestFocus()
        }
    }

    /** Under the ⋮ button, its end under the end of the group of the button, as the panels of the bar */
    override fun showMoreMenu() {
        val items = arrayListOf(
            PopupMenuView.Item(R.drawable.ic_favorites, activity.getString(R.string.add_bookmark)) {
                addCurrentPageToHome()
            },
            PopupMenuView.Item(R.drawable.ic_search, activity.getString(R.string.find_in_page)) { showFindInPage() },
            PopupMenuView.Item(R.drawable.ic_history, activity.getString(R.string.history)) { showHistory() }
        )
        if (policy.sendToTv) {
            items += PopupMenuView.Item(R.drawable.ic_devices, activity.getString(R.string.send_title)) { showSendScreen() }
        }
        if (policy.settings) {
            items += PopupMenuView.Item(R.drawable.ic_settings, activity.getString(R.string.settings)) { showSettings() }
        }
        //the other profile: the main one (behind the PIN) in the kids profile, the kids one in the main
        if (host.kidsProfileEnabled) {
            items += if (policy.kids) {
                PopupMenuView.Item(R.drawable.ic_lock, activity.getString(R.string.profile_main)) { switchProfile() }
            } else {
                PopupMenuView.Item(R.drawable.ic_child, ProfileLock.get(activity).kidsTitle(activity)) { switchProfile() }
            }
        }
        vb.vPopupMenu.show(vb.vActionBar.moreButton, items, alignEnd = true, endAlignTo = vb.vActionBar.functionsGroup,
            gap = activity.resources.getDimensionPixelSize(R.dimen.ds_site_panel_gap),
            width = R.dimen.ds_size_more_menu_width, activateAnchor = true)
    }

    override fun showFavorites() {
        vb.vBookmarksPanel.show(vb.vActionBar.favoritesButton, vb.vActionBar.functionsGroup)
    }

    /**
     * 收藏本站：把当前页加进首页卡片（首页书签文件夹的最后一位，卡片首页随之刷新）。
     * 地址已经是书签时不重复添加，只提示。
     */
    private fun addCurrentPageToHome() {
        vb.vPopupMenu.hide()
        val state = controller.currentTabState.value
        if (!state.hasTab || !state.url.startsWith("http")) return
        controller.modelScope.launch {
            if (TVBro.container.data.favorites.findByUrl(state.url) != null) {
                NotificationView.show(vb.rlRoot, R.drawable.ic_star, activity.getString(R.string.bookmarked))
                return@launch
            }
            val item = FavoriteItem()
            item.title = state.title.ifEmpty { state.host.ifEmpty { state.url } }
            item.url = state.url
            //id = 0：由 HomePageLinks.onBookmarkEdited 放进首页书签文件夹并刷新卡片
            controller.homePageLinks.onBookmarkEdited(item)
            NotificationView.show(vb.rlRoot, R.drawable.ic_favorites, activity.getString(R.string.bookmark_added))
        }
    }

    private val bookmarksCallback = object : BookmarksNavigator.ShellCallback {
        override fun currentPage() = BookmarksNavigator.PageInfo.of(controller.currentTab.value)

        override fun openBookmark(url: String) {
            hideMenuOverlay()
            host.navigate(url)
        }

        override fun openBookmarkInNewTab(url: String) {
            host.openInNewTab(url, controller.tabsStates.size)
        }

        //the home page shows the bookmarks of its folder
        override fun onBookmarksChanged() {
            controller.modelScope.launch { controller.homePageLinks.load() }
        }

        override fun showMessage(icon: Int, message: String) {
            NotificationView.show(vb.rlRoot, icon, message)
        }

        override fun confirm(message: String, action: () -> Unit) {
            AlertDialog.Builder(activity)
                .setMessage(message)
                .setPositiveButton(R.string.delete) { _, _ -> action() }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        override fun startVoiceSearch(onResult: (String) -> Unit) = bookmarksVoiceSearch.recognize(onResult)

        override val bookmarkFiles = DeviceBookmarkFiles(activity)
    }

    private fun switchProfile() {
        vb.vPopupMenu.hide()
        host.switchProfile()
    }

    override fun showSettings(category: SettingsNavigator.Category?) {
        if (!policy.settings) return
        vb.vPopupMenu.hide()
        vb.vSettingsScreen.show(category)
    }

    private val settingsCallback by lazy {
        SettingsShellCallback(host) { icon, message -> NotificationView.show(vb.rlRoot, icon, message) }
    }

    /** The settings closed: the focus goes back to the ⋮ button of the bar, or to the page if the bar is closed */
    private fun onSettingsClosed() {
        if (vb.rlActionBar.isVisible) {
            vb.vActionBar.moreButton.requestFocus()
        } else {
            controller.currentTab.value?.webEngine?.getView()?.requestFocus()
        }
    }

    /** A page shows a fullscreen view (a video): tabs sent by a phone wait behind it */
    private var fullscreen = false

    override fun onFullscreenChanged(fullscreen: Boolean) {
        this.fullscreen = fullscreen
        if (fullscreen) findInPage.close()
        //the player that covered the page closed with Back or went elsewhere: the page left fullscreen
        if (!fullscreen && !vb.vPlayerScreen.isOpen) videoMode.suspended = false
        //the page left fullscreen by itself while the user chose its stream
        if (!fullscreen && vb.vVideoChoice.isOpen) {
            choiceResumes = false
            vb.vVideoChoice.close()
        }
        videoMode.setFullscreen(fullscreen)
        //the default may have changed in the settings meanwhile
        playerChoice.builtInPlayerPreferred = controller.prefersBuiltInPlayer(controller.currentTabState.value.host)
        playerChoice.setFullscreen(fullscreen)
        updatePageCovered()
    }

    /** The remote controls the video of the fullscreen view */
    private val videoMode = VideoModeController(object : VideoModeController.Host {
        private val engine get() = controller.currentTab.value?.webEngine

        override fun hideCursor() {
            engine?.virtualCursor?.getCursorDrawerDelegate()?.hideCursor()
        }

        override fun showCursor() {
            engine?.virtualCursor?.getCursorDrawerDelegate()?.animateAppearing()
        }

        override fun togglePlayback() = controller.togglePlayback()

        override fun seekTo(position: Double) {
            engine?.mediaPlayback?.seekTo(position)
        }

        override fun seekBy(delta: Double) {
            engine?.mediaPlayback?.seekBy(delta)
        }

        override fun renderOsd(osd: VideoModeController.Osd?) = vb.vVideoOsd.render(osd)

        override fun onActiveChanged(active: Boolean) = onCursorModesChanged(cursorModes)

        /**
         * Down takes the video of the page to the built-in player where its stream is known, else to the
         * Videos panel to pick it among the streams it may be ([PlayerChoice.down])
         */
        override fun onUpDown(down: Boolean): Boolean = down && downInVideoMode()
    }).apply { upHint = activity.getString(R.string.video_osd_cursor) }

    /**
     * Which player shows a video the page puts in fullscreen: the rules give it to the built-in player by themselves
     * (from the second the page is at) or leave it to the page
     */
    private val playerChoice = PlayerChoice(object : PlayerChoice.Host {
        override fun openBuiltInPlayer(video: PageVideo, position: Double) =
            this@TvShell.openBuiltInPlayer(video, position, pageMedia = true, auto = true)
    }, SystemClock::elapsedRealtime)

    /** What Down (and the Menu key) does in the video mode; false if nothing (it gives the cursor back) */
    private fun downInVideoMode(): Boolean = when (playerChoice.down) {
        PlayerChoice.Down.BUILT_IN_PLAYER -> openMediaVideoInPlayer()
        PlayerChoice.Down.CHOOSE_STREAM -> showMediaVideoChoices()
        PlayerChoice.Down.CURSOR -> false
    }

    /** The video of the page the media keys control plays, when its stream is known ([PageVideosSupport.mediaVideo]) */
    private var mediaVideo: PageVideo? = null
    /** The videos it may be when that is not clear, the likeliest first */
    private var mediaVideoChoices: List<PageVideo> = emptyList()
    /** All of it, with the choices of the same length */
    private var mediaVideoMatch = PageVideoMatch.NONE

    /** 当前视频已经自动接管/弹过面板，避免媒体状态每变一次就重复触发 */
    private var autoFlowKey: String? = null

    private fun onMediaVideoChanged(match: PageVideoMatch) {
        val video = match.video
        mediaVideo = video
        mediaVideoChoices = match.choices
        mediaVideoMatch = match
        playerChoice.setMatch(match)
        updateDownHint()
        pageVideoHint.setMediaVideo(video)
        updatePlayingVideo()
        maybeAutoFlowVideo()
    }

    /**
     * 页面已经在播放并且嗅探到了码流时，不再等用户按返回/下键：
     * 只有一个可播流就直接进内置 ExoPlayer；有多个候选流就自动弹出返回键控制面板（焦点落在「播放器」）。
     * 每个“视频源 + 码流集合”只触发一次；DRM、站点选择自带播放器、用户已选择留在网站播放器时都不抢。
     * 时长未知（很多网站的视频在播放初期 duration 是 NaN）不能当成短视频，否则会自动切换永远不触发；
     * 只有明确已知且短于 60 秒的广告/预览才跳过。
     */
    private fun maybeAutoFlowVideo() {
        val media = media ?: return
        if (media.drm) return
        if (!media.playing && !media.fullscreen) return
        if (playerChoice.playerOpen || vb.vPlayerScreen.isOpen || vb.vVideoChoice.isOpen || quickPanel.isOpen) return
        if (!playerChoice.prefersBuiltInPlayer || playerChoice.pageKeepsPlayer) return
        val duration = media.duration
        if (!media.live && duration != null && duration < PlayerChoice.MIN_DURATION) return
        //媒体没有明确匹配到单一流时，只要本页只报上来一个可播流，也用它自动切
        val single = mediaVideoMatch.video
            ?: mediaVideoMatch.choices.singleOrNull()
            ?: pageVideosList.singleOrNull()
        val candidates = mediaVideoMatch.choices.ifEmpty { pageVideosList }
        if (single == null && candidates.size < 2) return
        val key = (media.source ?: controller.currentTabState.value.url).orEmpty() + "#" +
                (single?.url ?: candidates.joinToString("|") { it.url })
        if (key == autoFlowKey) return
        autoFlowKey = key
        if (single != null) {
            openBuiltInPlayer(single, mediaPosition(), pageMedia = true, auto = true)
        } else {
            showQuickPanel(focusPlayer = true)
        }
    }

    /** The seek bar of the video mode tells what Down does */
    private fun updateDownHint() {
        videoMode.hint = when (playerChoice.down) {
            PlayerChoice.Down.BUILT_IN_PLAYER -> activity.getString(R.string.built_in_player)
            //it goes there too, through the choice of the stream
            PlayerChoice.Down.CHOOSE_STREAM -> activity.getString(R.string.built_in_player)
            PlayerChoice.Down.CURSOR -> null
        }
    }

    /** The media of the shown page the keys control */
    private var media: MediaState? = null

    private fun onMediaStateChanged(media: MediaState?) {
        this.media = media
        videoMode.setMedia(media)
        playerChoice.setMedia(media)
        //a protected video takes Down away
        updateDownHint()
        pageVideoHint.setMedia(media)
        updatePlayingVideo()
        maybeAutoFlowVideo()
    }

    /** The row of the Videos panel of the video that plays in the page says so */
    private fun updatePlayingVideo() {
        vb.vVideosPanel.setPlaying(mediaVideo?.takeIf { media?.playing == true }?.url)
    }

    /** The hint plate about a found video that plays in the page */
    private val pageVideoHint = PageVideoHintController(object : PageVideoHintController.Host {
        override val hintsAllowed: Boolean
            get() = AppContext.provideConfig().pageVideoHint

        override fun showHint() = vb.vPageVideoHint.appear()

        override fun hideHint(fade: Boolean) = vb.vPageVideoHint.disappear(fade)

        /** Back on the plate: the bar opens with the Videos panel, the focus on the video (Back, OK plays it) */
        override fun openVideos(video: PageVideo) {
            showMenuOverlay {
                vb.vVideosPanel.show(vb.vActionBar.videosButton, vb.vActionBar.functionsGroup, focusUrl = video.url)
            }
        }
    })

    /** Something covers the page (the hint waits): the bar, a panel, menu or screen, the player, fullscreen */
    private fun isPageCovered(): Boolean = fullscreen || vb.rlActionBar.isVisible ||
            !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            listOf(vb.vFindBar, vb.vSitePanel, vb.vTabMenu, vb.vPopupMenu, vb.vBookmarksPanel, vb.vDownloadsPanel, vb.vVideosPanel,
                vb.vDownloadsScreen, vb.vHistoryScreen, vb.vSendScreen, vb.vSettingsScreen, vb.vPlayerScreen, vb.vVideoChoice,
                vb.vCursorMenu, vb.progressBarGeneric).any { it.isVisible }

    private fun updatePageCovered() = pageVideoHint.setBlocked(isPageCovered())

    /** Overlays come and go with a redraw */
    private val pageCoveredDrawListener = ViewTreeObserver.OnPreDrawListener {
        updatePageCovered()
        true
    }

    /** The video of the fullscreen view goes on in the built-in player, from where it is; false if its stream is not known */
    private fun openMediaVideoInPlayer(): Boolean {
        val video = mediaVideo ?: return false
        openBuiltInPlayer(video, mediaPosition(), pageMedia = true)
        return true
    }

    /** Where the media of the page is now, seconds */
    private fun mediaPosition(): Double = controller.currentTab.value?.webEngine?.mediaPlayback?.mediaState?.value
        ?.positionAt(SystemClock.elapsedRealtime()) ?: 0.0

    /** The video of the page paused for the choice of a stream: it plays on when the user stays with the page */
    private var choiceResumes = false
    /** The view that had the focus before the choice of a stream took it (the fullscreen view of the page) */
    private var focusBeforeChoice: View? = null

    /**
     * The choice among the streams the video of the page may be, over the video: the page pauses (the second it
     * goes on from stays the same), OK goes on with the chosen stream in the built-in player from there, Back stays
     * with the player of the page; false if there are none
     */
    private fun showMediaVideoChoices(): Boolean {
        val choices = mediaVideoMatch.choices.takeIf { it.isNotEmpty() } ?: return false
        val position = mediaPosition()
        choiceResumes = media?.playing == true
        videoMode.suspended = true
        currentEngine?.mediaPlayback?.pausePlayback()
        focusBeforeChoice = activity.currentFocus
        val sameLength = mediaVideoMatch.sameLength
        val names = PageVideoRowText.fileNames(choices)
        val rows = choices.mapIndexed { i, video ->
            PlayerPanelView.Row(R.drawable.ic_play_circle, names[i],
                caption = PageVideoRowText.choiceCaption(video),
                badge = if (video.url in sameLength) activity.getString(R.string.choose_video_same_length) else null) {
                choiceResumes = false
                openBuiltInPlayer(video, position, pageMedia = true)
                vb.vVideoChoice.close()
            }
        }
        vb.vVideoChoice.open(PlayerPanelView.Page(activity.getString(R.string.videos_on_page),
            activity.getString(R.string.choose_video_caption, DateUtils.formatElapsedTime(position.toLong())), rows,
            activity.getString(R.string.choose_video_stay)))
        videoChoiceBackCallback.isEnabled = true
        return true
    }

    /** The choice of a stream closed: chosen (the built-in player took the video) or Back (the page plays it on) */
    private fun onVideoChoiceClosed() {
        videoChoiceBackCallback.isEnabled = false
        focusBeforeChoice?.takeIf { it.isAttachedToWindow && it.isShown }?.requestFocus()
        focusBeforeChoice = null
        //the built-in player keeps the video mode of the page off
        if (vb.vPlayerScreen.isOpen) return
        videoMode.suspended = false
        if (choiceResumes) currentEngine?.mediaPlayback?.resumePlayback()
        choiceResumes = false
    }

    /** Back on the choice of a stream: the page plays its video on */
    private val videoChoiceBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = vb.vVideoChoice.back()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (vb.vPlayerScreen.dispatchPlayerKey(event)) return true
        //the Menu key (where it reaches the app) does what Down does in the video mode
        if (event.keyCode == KeyEvent.KEYCODE_MENU && videoMode.isActive && playerChoice.down != PlayerChoice.Down.CURSOR) {
            if (event.action == KeyEvent.ACTION_UP) downInVideoMode()
            return true
        }
        return videoMode.dispatchKeyEvent(event)
    }

    //the focus stays in the view of the page meanwhile (its fullscreen view): its cursor would take the D-pad of a pad
    override fun takesDpad(): Boolean = vb.vPlayerScreen.isOpen || vb.vVideoChoice.isOpen || videoMode.isActive

    /** Waits for what other devices send while the screen of sending is open */
    private val sendSettings = SendSettings(activity, AppContext.provideConfig().prefs)
    private val sendSession = SendSession(sendSettings, CloudInbox(), lifecycleScope, TVBro.container.appScope,
        object : SendSession.Host {
            private val page = LocalSendPage(activity, sendSettings.deviceName)

            override fun asset(path: String) = page.asset(path)

            override fun onText(text: String, from: String) = openSentText(text, from)

            override suspend fun receiveFile(name: String, mimeType: String?, size: Long, from: String) =
                sentFiles.receive(name, mimeType, size, from).also { addReceived(name) }
        })

    /** The files go to the downloads */
    private val sentFiles = SentFileReceiver(activity, host, { TVBro.container.data.downloads }) { message ->
        NotificationView.show(vb.rlRoot, R.drawable.ic_devices, message)
    }

    /** What came lately, the newest first, for the screen of sending */
    private val receivedItems = MutableStateFlow<List<String>>(emptyList())

    /** Texts that came before the tabs were loaded */
    private val pendingTexts = mutableListOf<Pair<String, String>>()

    private fun addReceived(item: String) {
        receivedItems.value = (listOf(item.take(200)) + receivedItems.value).take(8)
    }

    /**
     * A text another device sent opens as if typed into the address bar, in a new tab (or the tab of the page
     * if it is open already); the screens close. While a video is fullscreen or in the built-in player, the
     * tab waits at the end of the tabs.
     */
    private fun openSentText(text: String, from: String) {
        if (!controller.loaded) {
            pendingTexts += text to from
            return
        }
        val url = SendRules.urlOf(text, AppContext.provideConfig().searchEngineURL.value)
        if (url == null) {
            NotificationView.show(vb.rlRoot, R.drawable.ic_devices, activity.getString(R.string.send_cannot_open))
            return
        }
        addReceived(text)
        val open = controller.tabsStates.firstOrNull { it.url == url }
        if (!fullscreen && !vb.vPlayerScreen.isOpen) {
            vb.vSendScreen.hide()
            vb.vSettingsScreen.hide()
            vb.vDownloadsScreen.hide()
            vb.vHistoryScreen.hide()
            if (open != null) {
                controller.changeTab(open)
                showPage()
            } else {
                host.openInNewTab(url, controller.tabsStates.size)
            }
        } else if (open == null) {
            controller.addBackgroundTab(url, text, controller.tabsStates.size)
        }
        NotificationView.show(vb.rlRoot, R.drawable.ic_devices, if (from.isEmpty()) activity.getString(R.string.send_page_opened)
            else activity.getString(R.string.send_page_opened_from, from))
    }

    /** Android 17 asks the user before the app talks to devices of the local network */
    private fun showSendScreen() {
        if (!policy.sendToTv) return
        vb.vSendScreen.show()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN && ContextCompat.checkSelfPermission(activity,
                Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED) {
            activity.launchForResult(ActivityResultContracts.RequestPermission(), Manifest.permission.ACCESS_LOCAL_NETWORK) {}
        }
    }

    private val sendScreenCallback = object : TvSendScreenView.Callback {
        override val state get() = sendSession.state
        override val received get() = receivedItems

        override fun onOpened() = sendSession.open()

        override fun newLink() {
            AlertDialog.Builder(activity)
                .setMessage(R.string.send_new_link_confirm)
                .setPositiveButton(R.string.send_new_link) { _, _ -> sendSession.newLink() }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        /** The focus goes back to the ⋮ button of the bar (its menu opened it), or to the page if the bar is closed */
        override fun onClosed() {
            sendSession.close()
            if (vb.rlActionBar.isVisible) {
                vb.vActionBar.moreButton.requestFocus()
            } else {
                controller.currentTab.value?.webEngine?.getView()?.requestFocus()
            }
        }
    }

    override fun showSitePanel() {
        //a page without a host has no site settings
        if (controller.currentTabState.value.host.isEmpty()) return
        vb.vSitePanel.show(vb.vActionBar.siteButton)
    }

    private val sitePanelCallback = object : SiteSettingsView.Callback {
        //the page reloads, the panel stays open with the focus on the row
        override fun toggleAdBlock() = host.toggleSiteAdBlock()

        override fun choosePopupBlockLevel() = host.choosePopupBlockLevel()

        override fun chooseSiteView() = host.chooseSiteView()

        override fun chooseSitePlayer() = this@TvShell.chooseSitePlayer()

        override fun clearSiteData() = host.clearSiteData()
    }

    /**
     * Player for videos in the site panel: the TV Bro player or the site's own for the videos the site puts in
     * fullscreen, chosen as the site view is (no reload: it applies to the next video in fullscreen, also on this page)
     */
    private fun chooseSitePlayer() {
        val state = controller.currentTabState.value
        val host = state.host.ifEmpty { return }
        val players = arrayOf(activity.getString(R.string.built_in_player), activity.getString(R.string.site_player))
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.video_player_s, host))
            .setSingleChoiceItems(players, if (state.builtInPlayer) 0 else 1) { dialog, position ->
                controller.setSitePlayer(host, builtIn = position == 0)
                playerChoice.builtInPlayerPreferred = controller.prefersBuiltInPlayer(host)
                playerChoice.siteChoiceChanged()
                dialog.dismiss()
            }
            .show()
    }

    override fun initiateVoiceSearch() = host.commands.startVoiceSearch()

    override fun search(text: String) = host.search(text)

    override fun openUrl(url: String) = host.navigate(url)

    /** The suggestions of the history and of the search engine under the address while it is edited */
    private val addressSuggestions = AddressSuggestions(TVBro.container.data.history, lifecycleScope,
        object : AddressSuggestions.Host {
            override fun render(rows: List<AddressSuggestions.Row>) {
                if (rows.isNotEmpty()) placeAddressSuggestions()
                vb.vAddressSuggestions.render(rows)
            }
        }, searchSource = SearchEngineSuggestions(AppContext.provideConfig()))

    /** The list of the suggestions goes under the address field, as wide as it */
    private fun placeAddressSuggestions() {
        val anchor = vb.vActionBar.addressField
        val anchorLocation = IntArray(2)
        val rootLocation = IntArray(2)
        anchor.getLocationInWindow(anchorLocation)
        vb.rlRoot.getLocationInWindow(rootLocation)
        val lp = vb.vAddressSuggestions.layoutParams as RelativeLayout.LayoutParams
        //the margins start inside the padding of the root (it fits the system windows)
        val left = anchorLocation[0] - rootLocation[0] - vb.rlRoot.paddingLeft
        val top = anchorLocation[1] - rootLocation[1] - vb.rlRoot.paddingTop + anchor.height +
            activity.resources.getDimensionPixelSize(R.dimen.ds_space_gutter)
        if (lp.leftMargin == left && lp.topMargin == top && lp.width == anchor.width) return
        lp.leftMargin = left
        lp.topMargin = top
        lp.width = anchor.width
        vb.vAddressSuggestions.layoutParams = lp
    }

    /** Back while a suggestion is chosen goes back to the text */
    private val addressSuggestionsBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = vb.vAddressSuggestions.clearHighlight()
    }

    override fun toggleIncognitoMode() = host.toggleIncognitoMode()

    /** Find in page: the find bar over the top end of the page */
    private val findInPage: FindInPageController = FindInPageController(lifecycleScope, object : FindInPageController.Host {
        override fun currentEngine() = controller.currentTab.value?.webEngine?.findInPage

        override fun render(state: FindInPageController.State?) {
            val wasOpen = vb.vFindBar.isVisible
            vb.vFindBar.render(state)
            findBackCallback.isEnabled = state != null
            //closed: the page has the focus again
            if (state == null && wasOpen && !vb.rlActionBar.isVisible) focusPage()
        }
    })

    private val findBarCallback = object : TvFindBarView.Callback {
        override fun onQueryChanged(text: String) = findInPage.setQuery(text)

        override fun next() = findInPage.next()

        override fun previous() = findInPage.previous()

        override fun close() = findInPage.close()

        override fun voiceSearch() = bookmarksVoiceSearch.recognize { vb.vFindBar.setQuery(it) }

        override fun focusPage() = this@TvShell.focusPage()
    }

    /** Back on the find bar closes it; Back in the page under it gives the focus back to the bar */
    private val findBackCallback: OnBackPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (vb.vFindBar.hasFocus()) {
                findInPage.close()
            } else {
                vb.vFindBar.focusBar(findInPage.state?.hasMatches == true)
            }
        }
    }

    private fun focusPage() {
        controller.currentTab.value?.webEngine?.getView()?.requestFocus()
    }

    override fun showFindInPage() {
        //not over the screens, the player or a fullscreen video
        if (fullscreen || listOf(vb.vDownloadsScreen, vb.vHistoryScreen, vb.vSendScreen, vb.vSettingsScreen,
                vb.vPlayerScreen).any { it.isVisible }) return
        if (!findInPage.open()) return
        //the bar closes first: the field gets the focus when the page is shown
        if (vb.rlActionBar.isVisible) hideMenuOverlay() else vb.vFindBar.focusField()
    }

    override fun toggleDirectNavigation() {
        //not over the screens, the player or a fullscreen video
        if (fullscreen || listOf(vb.vDownloadsScreen, vb.vHistoryScreen, vb.vSendScreen, vb.vSettingsScreen,
                vb.vPlayerScreen).any { it.isVisible }) return
        val cursor = controller.currentTab.value?.webEngine?.virtualCursor ?: return
        val direct = cursor.isVirtualCursorMode()
        //the bar closes, so the page has the focus and the keys
        showPage()
        cursor.setVirtualCursorMode(!direct)
        showMessage(R.drawable.ic_dpad_mode,
            activity.getString(if (direct) R.string.direct_navigation_on else R.string.direct_navigation_off))
    }

    //after the listeners: properties are initialized in their order
    init {
        vb.ivMiniatures.visibility = View.INVISIBLE
        //改造版：不要顶部工具栏（地址栏/标签栏），功能全在返回键面板上
        vb.rlActionBar.visibility = View.GONE
        vb.progressBar.visibility = View.GONE

        vb.vTabs.listener = tabsListener

        vb.vActionBar.callback = this
        vb.vActionBar.setSuggestions(addressSuggestions, vb.vAddressSuggestions)
        vb.vAddressSuggestions.onHighlightChanged = { addressSuggestionsBackCallback.isEnabled = it >= 0 }
        vb.vFindBar.callback = findBarCallback
        vb.vSitePanel.callback = sitePanelCallback
        //each step tells the zoom it gave the page
        vb.vCursorMenu.onZoom = { tab, zoomIn ->
            val onZoom = { zoom: Int ->
                showMessage(if (zoomIn) R.drawable.ic_zoom_in else R.drawable.ic_zoom_out,
                    activity.getString(R.string.zoom_percent, zoom))
            }
            if (zoomIn) controller.zoomIn(tab, onZoom) else controller.zoomOut(tab, onZoom)
        }
        vb.vTabMenu.callback = tabMenuCallback
        vb.vBookmarksPanel.attach(lifecycleScope, vb.vPopupMenu, bookmarksCallback)
        vb.vDownloadsPanel.attach(lifecycleScope, vb.vPopupMenu, downloadsCallback) { showAllDownloads(it) }
        vb.vVideosPanel.attach(vb.vPopupMenu, videosCallback)
        vb.vPlayerScreen.attach(lifecycleScope, playerCallback)
        vb.vVideoChoice.onClosed = ::onVideoChoiceClosed
        vb.vDownloadsScreen.attach(lifecycleScope, vb.vPopupMenu, downloadsCallback, ::onDownloadsScreenClosed)
        vb.vHistoryScreen.attach(lifecycleScope, vb.vPopupMenu, historyCallback, ::onHistoryScreenClosed)
        vb.vSendScreen.attach(lifecycleScope, sendScreenCallback)
        vb.vSettingsScreen.attach(lifecycleScope, vb.vPopupMenu, settingsCallback, ::onSettingsClosed)
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            //the screen stayed open while the activity was stopped
            override fun onStart(owner: LifecycleOwner) {
                if (vb.vSendScreen.isOpen) sendSession.open()
            }
            override fun onPause(owner: LifecycleOwner) {
                vb.vPlayerScreen.onPause()
                pageVideoHint.setBlocked(true)
            }
            override fun onResume(owner: LifecycleOwner) {
                vb.vPlayerScreen.onResume()
                updatePageCovered()
            }
            override fun onStop(owner: LifecycleOwner) = sendSession.close()
            override fun onDestroy(owner: LifecycleOwner) {
                sendSession.close(abort = true)
                vb.vPlayerScreen.close()
            }
        })
        lifecycleScope.launch { downloadsModel.events.collect(::onDownloadEvent) }
        vb.rlRoot.viewTreeObserver.addOnGlobalFocusChangeListener(tabOptionsHintFocusListener)
        vb.rlRoot.viewTreeObserver.addOnPreDrawListener(tabOptionsHintDrawListener)
        vb.rlRoot.viewTreeObserver.addOnPreDrawListener(pageCoveredDrawListener)

        //TV screens do not rotate, but large screens may ignore the requested orientation:
        //the picture of a tab under the open menu has the height of the screen it was shown on
        vb.flWebViewContainer.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop && vb.rlActionBar.isVisible) {
                vb.root.post { fitPageUnderMenu() }
            }
        }
    }

    /** The page (or the picture of a previewed tab) is under the open bar */
    private fun fitPageUnderMenu() {
        if (!vb.rlActionBar.isVisible || menuOverlayCapture != null || menuOverlayClosing) return
        val barHeight = vb.rlActionBar.height.toFloat()
        vb.flWebViewContainer.animate().cancel()
        vb.flWebViewContainer.translationY = barHeight
        vb.ivMiniatures.layoutParams = vb.ivMiniatures.layoutParams.apply { height = vb.flWebViewContainer.height }
        vb.ivMiniatures.translationY = barHeight
    }

    private fun tabByTitleIndex(index: Int) =
            if (index >= 0 && index < controller.tabsStates.size) controller.tabsStates[index] else null

    override fun onUrlInputDone() {
        hideMenuOverlay()
    }

    override fun showBusy(busy: Boolean) {
        vb.progressBarGeneric.visibility = if (busy) View.VISIBLE else View.GONE
        if (busy) {
            vb.progressBarGeneric.requestFocus()
        }
    }

    override fun onTabViewCreated(tab: BrowserTab) {}

    override fun onTabsLoaded() {
        val currentTab = controller.currentTab.value
        //a restored tab has the url the alias loaded
        if (currentTab == null || HomePageUrl.isHomePage(currentTab.url, AppContext.provideConfig())) {
            showMenuOverlay()
        }
        val texts = pendingTexts.toList()
        pendingTexts.clear()
        texts.forEach { (text, from) -> openSentText(text, from) }
    }

    override fun onNoBackHistory() {
        //no history: back to the menu
        if (vb.rlActionBar.visibility != View.VISIBLE) {
            showMenuOverlay()
        } else {
            hideMenuOverlay()
        }
    }

    override fun showMessage(icon: Int, message: String) {
        NotificationView.show(vb.rlRoot, icon, message)
    }

    override fun showPage() {
        //the player and the choice of a stream cover it too; the page they covered keeps its video paused
        vb.vPlayerScreen.close(PlayerScreenView.Exit.PAGE)
        if (vb.vVideoChoice.isOpen) {
            choiceResumes = false
            vb.vVideoChoice.close()
        }
        if (vb.rlActionBar.visibility == View.VISIBLE) {
            hideMenuOverlay()
        }
    }

    override fun onDownloadStarted(download: Download) {
        NotificationView.show(vb.rlRoot, R.drawable.ic_downloads,
            activity.getString(R.string.downloading_named_file, download.filename), top = vb.vPlayerScreen.isOpen)
    }

    override fun showContextMenu(
        tab: BrowserTab, uiHost: EngineUiHost, cursorDrawer: CursorDrawerDelegate,
        baseUri: String?, linkUri: String?, srcUri: String?,
        title: String?, altText: String?, textContent: String?, x: Int, y: Int
    ) {
        vb.vCursorMenu.show(tab, uiHost, cursorDrawer, baseUri, linkUri, srcUri, title, altText, textContent, x, y)
    }

    private var renderedTabIdentity: Int? = null
    /** tab + 去掉 fragment 的地址：变了就说明换页了 */
    private var renderedPageKey: String? = null
    private var pageWasLoading = false

    override fun render(state: CurrentTabState) {
        findInPage.onPage(state.tabIdentity, state.url, state.loading)
        vb.vActionBar.setNavigationState(state.canGoBack, state.canGoForward, state.loading)

        vb.vActionBar.setSiteState(state.host, state.connection)
        vb.vSitePanel.render(state)

        val tabChanged = state.tabIdentity != renderedTabIdentity
        renderedTabIdentity = state.tabIdentity
        //once per page: the tab and its address without the fragment
        val page = if (state.hasTab && state.url.isNotEmpty()) "${state.tabIdentity}|${state.url.substringBefore('#')}" else null
        pageVideoHint.setPage(page)
        playerChoice.builtInPlayerPreferred = controller.prefersBuiltInPlayer(state.host)
        //the seek bar of the video mode: the title of the tab, the player of the site
        vb.vVideoOsd.setInfo(state.title, PageVideoRowText.sitePlayerCaption(activity.getString(R.string.site_player), state.host))
        playerChoice.setPage(page)
        if (page != renderedPageKey) {
            //换页/换片：旧的媒体信息立刻作废，播放器列表面板只认当前页新报上来的
            renderedPageKey = page
            autoFlowKey = null
            clearPageVideosForNewPage()
        } else if (state.loading && !pageWasLoading) {
            //同一地址重新加载（站内换集常用这招）：也把上一集的码流清掉
            clearPageVideosForNewPage()
        }
        pageWasLoading = state.loading
        if (tabChanged) {
            onRenderedTabChanged()
        }
        //the address is not touched while the user edits it or browses the tabs list
        //(then the address of the focused tab is shown)
        if (tabChanged || (!vb.vActionBar.isEditingAddress() &&
                    tabByTitleIndex(vb.vTabs.current) == controller.currentTab.value)) {
            vb.vActionBar.setAddressBoxText(state.url)
        }
        updateHomeCards(state)
        updatePageLoading(state)
    }

    private var cursorModesJob: Job? = null
    private var mediaStateJob: Job? = null
    private var pageVideosJob: Job? = null
    private var mediaVideoJob: Job? = null
    private var cursorModes = CursorModes()

    /**
     * Follows the cursor modes of the shown tab. The grab and direct navigation modes belong
     * to the page they were turned on for, so they end when another tab is shown.
     */
    private fun onRenderedTabChanged() {
        mediaStateJob?.cancel()
        mediaStateJob = null
        onMediaStateChanged(null)
        controller.currentTab.value?.webEngine?.mediaPlayback?.let { media ->
            mediaStateJob = lifecycleScope.launch { media.mediaState.collect { onMediaStateChanged(it) } }
        }
        pageVideosJob?.cancel()
        pageVideosJob = null
        mediaVideoJob?.cancel()
        mediaVideoJob = null
        onPageVideosChanged(emptyList())
        onMediaVideoChanged(PageVideoMatch.NONE)
        autoFlowKey = null
        controller.currentTab.value?.webEngine?.pageVideosSupport?.let { videos ->
            pageVideosJob = lifecycleScope.launch { videos.pageVideos.collect { onPageVideosChanged(it) } }
            mediaVideoJob = lifecycleScope.launch { videos.mediaVideo.collect { onMediaVideoChanged(it) } }
        }
        cursorModesJob?.cancel()
        cursorModesJob = null
        val cursor = controller.currentTab.value?.webEngine?.virtualCursor
        if (cursor == null) {
            onCursorModesChanged(CursorModes())
            return
        }
        if (!cursor.isVirtualCursorMode()) {
            cursor.setVirtualCursorMode(true)
        }
        cursor.getCursorDrawerDelegate()?.let {
            if (it.canHandleBackNavigation()) it.handleBackNavigation()
        }
        cursorModesJob = lifecycleScope.launch {
            cursor.cursorModes.collect { onCursorModesChanged(it) }
        }
    }

    /** The videos of the shown page other apps can play: the badge of the bar and the panel */
    private var pageVideosList: List<PageVideo> = emptyList()

    /** 换页瞬间清空播放器列表，避免上一页/上一集的码流还挂在面板里 */
    private fun clearPageVideosForNewPage() {
        pageVideosList = emptyList()
        vb.vActionBar.setPageVideoCount(0)
        vb.vVideosPanel.render(emptyList())
        //引擎里也清：PageVideoList 的 order/frames 不清，新页面会把上一页的码流一起报上来
        controller.currentTab.value?.webEngine?.pageVideosSupport?.resetPageVideos()
    }

    private fun onPageVideosChanged(videos: List<PageVideo>) {
        pageVideosList = videosOfCurrentPage(videos)
        vb.vActionBar.setPageVideoCount(videos.size)
        vb.vVideosPanel.render(videos)
        //码流列表可能比媒体状态晚到：到了之后再判一次是否该自动切
        maybeAutoFlowVideo()
    }

    /**
     * 只留当前站点的码流：同一个引擎里，别的页/广告 iframe 报上来的旧码流会在 pageUrl 上留下痕迹。
     * 若过滤后一个都不剩（站点把码流放在第三方 iframe 里），退回完整列表，免得误判成「没有可播放」。
     */
    private fun videosOfCurrentPage(videos: List<PageVideo>): List<PageVideo> {
        if (videos.isEmpty()) return videos
        val host = controller.currentTabState.value.host
        if (host.isEmpty()) return videos
        val same = videos.filter { v ->
            val frameHost = v.pageUrl?.let {
                try { android.net.Uri.parse(it).host } catch (e: Exception) { null }
            }
            frameHost == null || frameHost == host || frameHost.endsWith(".$host")
        }
        return if (same.isEmpty()) videos else same
    }

    private fun onCursorModesChanged(modes: CursorModes) {
        cursorModes = modes
        //in the video mode Back leaves fullscreen, whatever the mode of the hidden cursor
        cursorModesBackCallback.isEnabled = (modes.directNavigation || modes.grab) && !videoMode.isActive
        //in the direct navigation mode a short B press of a game controller goes to the page
        host.backEvents.gameControllersLongPressBForBackNavigation = modes.directNavigation && !videoMode.isActive
    }

    override fun onUiEvent(event: BrowserUiEvent) {
        when (event) {
            is BrowserUiEvent.Progress -> showProgress(event.value)
            is BrowserUiEvent.TabUpdated -> vb.vTabs.onTabUpdated(event.tab)
            is BrowserUiEvent.PopupBlocked -> {
                val msg = activity.getString(if (event.newTab) R.string.new_tab_blocked else R.string.popup_dialog_blocked)
                NotificationView.show(vb.rlRoot, R.drawable.ic_block_popups, msg)
            }
            BrowserUiEvent.TabOpenedByPage -> {
                if (vb.rlActionBar.visibility == View.VISIBLE) {
                    hideMenuOverlay()
                }
            }
            is BrowserUiEvent.HomePageSearchBarLocated -> {
                //only for a tab the user opened from the bar, so a page reload does not move the cursor
                if (event.tab == tabForSearchBarCursor) {
                    tabForSearchBarCursor = null
                    event.tab.webEngine.virtualCursor?.moveCursorTo(event.x.toFloat(), event.y.toFloat())
                }
            }
            BrowserUiEvent.TabClosedByPage -> hideMenuOverlay()
            is BrowserUiEvent.PageLoadError -> showPageLoadError(event)
            else -> {}
        }
    }

    /** 网站打不开时只弹提示，不把 WebView 的错误页留给用户；OK 关闭这个页面 */
    private fun showPageLoadError(event: BrowserUiEvent.PageLoadError) {
        if (pageErrorDialog != null) return
        if (event.tab != controller.currentTab.value) return
        pageLoading.hide()
        //盖住 WebView 自带的错误页
        vb.flWebViewContainer.visibility = View.INVISIBLE
        val detail = event.description.ifBlank {
            activity.getString(android.R.string.unknownName)
        }
        fun closeFailedPage() {
            pageErrorDialog = null
            vb.flWebViewContainer.visibility = View.VISIBLE
            if (event.tab == controller.currentTab.value) controller.closeTab(event.tab)
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.page_load_error_title))
            .setMessage(activity.getString(R.string.page_load_error_message, event.url, detail))
            .setPositiveButton(activity.getString(R.string.page_load_error_ok)) { _, _ ->
                closeFailedPage()
            }
            .setCancelable(false)
            .create()
        //遥控器的 OK 是 DPAD_CENTER，AlertDialog 的按钮只默认吃 ENTER，这里统一吃掉
        dialog.setOnKeyListener { d, keyCode, keyEvent ->
            val okKey = keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                    keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER ||
                    keyCode == android.view.KeyEvent.KEYCODE_BUTTON_A
            if (okKey && keyEvent.action == android.view.KeyEvent.ACTION_UP) {
                closeFailedPage()
                d.dismiss()
                true
            } else {
                false
            }
        }
        pageErrorDialog = dialog
        dialog.setOnDismissListener {
            pageErrorDialog = null
            vb.flWebViewContainer.visibility = View.VISIBLE
        }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.requestFocus()
    }

    private fun showProgress(newProgress: Int) {
        vb.progressBar.visibility = View.VISIBLE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            vb.progressBar.setProgress(newProgress, true)
        } else {
            vb.progressBar.progress = newProgress
        }
        uiHandler.removeCallbacks(progressBarHideRunnable)
        if (newProgress == 100) {
            uiHandler.postDelayed(progressBarHideRunnable, 1000)
        } else {
            uiHandler.postDelayed(progressBarHideRunnable, 5000)
        }
    }

    /** 打开网站时的加载提示：转圈 + 「正在打开 xxx」，避免慢站点看起来没反应 */
    private val pageLoading: PageLoadingView by lazy {
        PageLoadingView(activity).apply {
            elevation = 10f * activity.resources.displayMetrics.density
            vb.rlRoot.addView(this, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }
    private var pageErrorDialog: AlertDialog? = null

    private fun updatePageLoading(state: CurrentTabState) {
        val atHome = !state.hasTab || HomePageUrl.isHomePage(state.url, AppContext.provideConfig())
        if (state.loading && state.hasTab && !atHome) {
            val name = state.host.ifEmpty { state.title }.ifEmpty { state.url }
            pageLoading.show(activity.getString(R.string.loading_page_opening, name))
        } else {
            pageLoading.hide()
        }
    }

    /** 返回键控制面板：主页 / 关闭本站 / 页面返回 / 其它页面 */
    /** 首页卡片墙（原生控件，不是网页）：3×2 格子，方向键移焦点，OK 打开/新增，菜单键开卡片菜单 */
    private val homeCards: HomeCardsView by lazy {
        HomeCardsView(activity).apply {
            elevation = 4f * activity.resources.displayMetrics.density
            callback = object : HomeCardsView.Callback {
                override fun onOpen(link: com.phlox.tvwebbrowser.model.HomePageLink) {
                    host.navigate(link.url)
                }

                override fun onCardMenu(link: com.phlox.tvwebbrowser.model.HomePageLink, anchor: View) {
                    showHomeCardMenu(link)
                }

                override fun onAdd(anchor: View) = editHomeCard(null)

                override fun onAddMenu(anchor: View) = editHomeCard(null)

                override fun onSettings(anchor: View) = showSettings()
            }
            vb.rlRoot.addView(this, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    //必须放在 homeCards 之后：Kotlin 属性按书写顺序初始化，早于它的 init 里访问会拿到 null 的 lazy
    init {
        lifecycleScope.launch {
            controller.homePageLinks.links.collect { homeCards.submit(it) }
        }
    }

    /** 面板“播放器”弹出的流列表：和原顶栏 Videos 下拉一样，选中一条就进内置 ExoPlayer */
    private fun showPlayerListDialog(videos: List<PageVideo>) {
        val labels = videos.map { PageVideoRowText.caption(it) }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle(R.string.videos_on_page)
            .setItems(labels) { _, which ->
                val video = videos.getOrNull(which) ?: return@setItems
                val playing = isPageMedia(video)
                openBuiltInPlayer(video, if (playing) mediaPosition() else 0.0, pageMedia = playing)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** 卡片菜单：编辑 / 左移 / 右移 / 删除（删除要确认） */
    private fun showHomeCardMenu(link: com.phlox.tvwebbrowser.model.HomePageLink) {
        val items = arrayOf(activity.getString(R.string.edit), activity.getString(R.string.move_left),
            activity.getString(R.string.move_right), activity.getString(R.string.delete))
        AlertDialog.Builder(activity)
            .setTitle(R.string.bookmarks)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> editHomeCard(link)
                    1 -> controller.modelScope.launch { controller.homePageLinks.move(link, -1) }
                    2 -> controller.modelScope.launch { controller.homePageLinks.move(link, 1) }
                    3 -> AlertDialog.Builder(activity)
                        .setMessage(activity.getString(R.string.delete_bookmark_confirm, link.title))
                        .setPositiveButton(R.string.delete) { _, _ ->
                            controller.modelScope.launch { controller.homePageLinks.remove(link) }
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** 新增（link == null）或编辑一张卡片；新增时弹窗里直接带二维码 */
    private fun editHomeCard(link: com.phlox.tvwebbrowser.model.HomePageLink?) {
        if (link?.favoriteId == null) {
            showCardEditor(FavoriteItem())
            return
        }
        //编辑必须取出库里的整条记录：只带 id/title/url 新建对象会把 parent=0、home_page_bookmark=false
        //一起写回去，卡片就被“清空”（掉出首页文件夹）了
        val id = link.favoriteId!!
        lifecycleScope.launch {
            showCardEditor(TVBro.container.data.favorites.findById(id) ?: FavoriteItem().apply {
                this.id = id
                title = link.title
                url = link.url
                favicon = link.favicon
            })
        }
    }

    private fun showCardEditor(item: FavoriteItem) {
        val panel = if (item.id == 0L) {
            AddCardQrPanel(activity, ::loadHomeSites, ::saveHomeSites)
        } else null
        FavoriteEditorDialog(activity, object : FavoriteEditorDialog.Callback {
            override fun onDone(item: FavoriteItem) {
                controller.modelScope.launch { controller.homePageLinks.onBookmarkEdited(item) }
            }
        }, item, panel).show()
    }

    /** 手机配置页列出的全部首页网站 */
    private suspend fun loadHomeSites(): List<AddCardQrPanel.Site> {
        val favorites = TVBro.container.data.favorites
        val folder = favorites.existingFolder(AppContext.provideConfig().homePageBookmarksFolder)
        return favorites.homePageLinkBookmarks(folder).map {
            AddCardQrPanel.Site(it.id, it.title.orEmpty(), it.url.orEmpty())
        }
    }

    /** 手机点“全部更新”后一次写回：已有项就地改，id=0 的追加到末尾 */
    private suspend fun saveHomeSites(sites: List<AddCardQrPanel.Site>): List<AddCardQrPanel.Site> {
        val favorites = TVBro.container.data.favorites
        val folder = favorites.existingFolder(AppContext.provideConfig().homePageBookmarksFolder)
        val stored = favorites.homePageLinkBookmarks(folder).associateBy { it.id }
        val changed = mutableListOf<FavoriteItem>()
        sites.forEach { site ->
            val current = stored[site.id]
            if (current != null) {
                current.title = site.title
                current.url = site.url
                changed += current
            } else {
                favorites.add(FavoriteItem().apply {
                    title = site.title
                    url = site.url
                }, folder, last = true)
            }
        }
        if (changed.isNotEmpty()) favorites.saveAll(changed)
        controller.homePageLinks.load()
        return loadHomeSites()
    }

    /** 首页是否该由卡片墙接管 */
    private fun updateHomeCards(state: CurrentTabState) {
        val atHome = !state.hasTab || HomePageUrl.isHomePage(state.url, AppContext.provideConfig())
        val covered = fullscreen || vb.vPlayerScreen.isOpen || vb.vVideoChoice.isOpen ||
                listOf(vb.vDownloadsScreen, vb.vHistoryScreen, vb.vSendScreen, vb.vSettingsScreen,
                    vb.vBookmarksPanel, vb.vDownloadsPanel, vb.vVideosPanel, vb.vSitePanel,
                    vb.vTabMenu, vb.vPopupMenu, vb.vCursorMenu).any { it.isVisible }
        if (atHome && !covered && !quickPanel.isOpen) {
            homeCards.showAndFocus()
        } else {
            homeCards.hideCards()
        }
    }

    private val quickPanel: QuickPanelView by lazy {
        QuickPanelView(activity).apply {
            elevation = 8f * activity.resources.displayMetrics.density
            onPageStart = {
                com.phlox.tvwebbrowser.widgets.NotificationView.show(
                    vb.rlRoot, R.drawable.ic_back, activity.getString(R.string.qp_page_start)
                )
            }
            callback = object : QuickPanelView.Callback {
                override fun onHome() {
                    hide()
                    host.navigate(Config.HOME_PAGE_URL)
                }

                override fun onPageBack(): Boolean {
                    if (!controller.currentTabState.value.canGoBack) return false
                    val ok = controller.goBack()
                    if (ok) hide()
                    return ok
                }

                override fun onBookmark() {
                    hide()
                    addCurrentPageToHome()
                }

                override fun onPlayer(anchor: View) {
                    hide()
                    focusPage()
                    //没有嗅探到码流时说清楚，而不是弹一个空列表
                    if (pageVideosList.isEmpty()) {
                        NotificationView.show(vb.rlRoot, R.drawable.ic_video,
                            activity.getString(R.string.qp_no_stream))
                        return
                    }
                    showPlayerListDialog(pageVideosList)
                }

                override fun onToggleFullscreen() {
                    hide()
                    focusPage()
                    //引擎让页面自己的播放器全屏（点它的全屏按钮），页面没有视频时给个提示
                    currentEngine?.togglePageVideoFullscreen { found ->
                        if (!found) NotificationView.show(vb.rlRoot, R.drawable.ic_fullscreen,
                            activity.getString(R.string.qp_no_video_fullscreen))
                    }
                }
            }
            vb.rlRoot.addView(this, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    /** 控制面板打开的时机：页面可见、地址栏没开 */
    private fun showQuickPanel(focusPlayer: Boolean = false) {
        val state = controller.currentTabState.value
        if (!state.hasTab) return
        quickPanel.backCallback.isEnabled = true
        quickPanel.show(state.canGoBack, state.url.startsWith("http"), pageVideosList.size, focusPlayer)
        quickPanel.requestFocus()
    }

    /** 其它已打开页面：列表项以页面标题为主，当前页标「当前」 */
    private fun showSwitchPageList() {
        val tabs = controller.tabsStates
        if (tabs.size <= 1) return
        val current = controller.currentTab.value
        val labels = tabs.map { tab ->
            val name = tab.title.ifEmpty { tab.url }
            if (tab === current) activity.getString(R.string.qp_current_page, name) else name
        }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle(R.string.qp_switch_title)
            .setItems(labels) { _, which ->
                val tab = tabs.getOrNull(which) ?: return@setItems
                quickPanel.hide()
                if (tab !== current) controller.changeTab(tab)
            }
            .setNegativeButton(R.string.cancel) { _, _ -> quickPanel.requestFocus() }
            .setOnDismissListener { if (quickPanel.isOpen) quickPanel.requestFocus() }
            .show()
    }

    /** 首页按返回：3 秒内再按一次退出 */
    private var exitPressedAt = 0L

    private fun confirmExitOnHome() {
        val now = System.currentTimeMillis()
        if (now - exitPressedAt < 3000L) {
            activity.finish()
            return
        }
        exitPressedAt = now
        NotificationView.show(vb.rlRoot, R.drawable.ic_back, activity.getString(R.string.exit_again))
    }

    private fun toggleMenu() {
        if (vb.rlActionBar.isInvisible) {
            showMenuOverlay()
        } else {
            hideMenuOverlay()
        }
    }

    /**
     * Back on the remote: the control panel first; then (the panel closing) the address bar; on the home page
     * it asks for a second press to leave the app.
     */
    private val menuBackCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (quickPanel.isOpen) {
                quickPanel.backCallback.isEnabled = false
                quickPanel.hide()
                focusPage()
                return
            }
            if (vb.rlActionBar.isVisible) {
                hideMenuOverlay()
                return
            }
            val state = controller.currentTabState.value
            if (!state.hasTab) return
            if (state.url == com.phlox.tvwebbrowser.Config.HOME_PAGE_URL) {
                confirmExitOnHome()
                return
            }
            showQuickPanel()
        }
    }

    /** Highest priority: leaves the direct navigation or the grab mode of the cursor */
    private val cursorModesBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            val cursor = controller.currentTab.value?.webEngine?.virtualCursor ?: return
            if (!cursor.isVirtualCursorMode()) {
                cursor.setVirtualCursorMode(true)
            } else {
                cursor.getCursorDrawerDelegate()?.handleBackNavigation()
            }
        }
    }

    override fun registerBackCallbacks(dispatcher: OnBackPressedDispatcher, fullscreen: OnBackPressedCallback) {
        //the enabled callback added last goes first
        dispatcher.addCallback(activity, quickPanel.backCallback)
        dispatcher.addCallback(activity, menuBackCallback)
        dispatcher.addCallback(activity, addressSuggestionsBackCallback)
        //Back on the hint plate opens the bar at the Videos panel; it shows only while nothing else is open
        dispatcher.addCallback(activity, pageVideoHint.backCallback)
        dispatcher.addCallback(activity, findBackCallback)
        dispatcher.addCallback(activity, vb.vSitePanel.backCallback)
        dispatcher.addCallback(activity, vb.vTabMenu.backCallback)
        dispatcher.addCallback(activity, vb.vBookmarksPanel.backCallback)
        dispatcher.addCallback(activity, vb.vDownloadsScreen.backCallback)
        dispatcher.addCallback(activity, vb.vHistoryScreen.backCallback)
        dispatcher.addCallback(activity, vb.vSendScreen.backCallback)
        dispatcher.addCallback(activity, vb.vSettingsScreen.backCallback)
        dispatcher.addCallback(activity, vb.vDownloadsPanel.backCallback)
        dispatcher.addCallback(activity, vb.vVideosPanel.backCallback)
        dispatcher.addCallback(activity, vb.vPopupMenu.backCallback)
        dispatcher.addCallback(activity, fullscreen)
        dispatcher.addCallback(activity, videoMode.backCallback)
        dispatcher.addCallback(activity, vb.vCursorMenu.backCallback)
        dispatcher.addCallback(activity, cursorModesBackCallback)
        //the choice of a stream over the fullscreen video: Back stays with the player of the page, whatever the mode of
        //the cursor (the video mode is off meanwhile, so the callback of the cursor modes may be on)
        dispatcher.addCallback(activity, videoChoiceBackCallback)
        //the built-in player over everything: Back closes it, whatever the cursor of the page under it does
        dispatcher.addCallback(activity, vb.vPlayerScreen.backCallback)
        //the voice input of the bookmarks search: Back cancels it
        dispatcher.addCallback(activity, bookmarksVoiceSearch.backCallback)
    }

    /**
     * Opens the bar; [onShown] is called when it is in place (a panel opened under its button measures it there),
     * instead of giving the focus to the address
     */
    private fun showMenuOverlay(onShown: (() -> Unit)? = null) {
        //改造版顶部工具栏已停用：Up 键/首页不再拉起地址栏
        if (!TOP_BAR_ENABLED) {
            onShown?.invoke()
            return
        }
        //the bar covers the page: its search ends
        if (quickPanel.isOpen) {
            quickPanel.backCallback.isEnabled = false
            quickPanel.hide()
        }
        findInPage.close()
        vb.vActionBar.cancelEditing()
        menuOverlayCapture?.cancel()
        menuOverlayCapture = null
        menuOverlayClosing = false
        //a bar that was sliding away does not end hidden
        vb.flWebViewContainer.animate().cancel()

        //the bar is open at once (its back callback, the panels), but shows only once the picture of the page is
        //taken (for the previews of the tabs): it may be taken from the screen, where nothing may cover the page
        vb.rlActionBar.animate().cancel()
        vb.rlActionBar.visibility = View.VISIBLE
        vb.rlActionBar.translationY = -vb.rlActionBar.height.toFloat()
        vb.rlActionBar.alpha = 0f
        coverPage(true)

        val currentTab = controller.currentTab.value
        if (currentTab == null) {
            revealMenuOverlay(onShown)
            return
        }
        val pageShown = vb.flWebViewContainer.isVisible
        menuOverlayCapture = lifecycleScope.launch {
            if (currentTab.isWebEngineCreated) {
                currentTab.webEngine.renderThumbnail(currentTab.thumbnail, onScreen = pageShown)
                    ?.let { currentTab.updateThumbnail(it) }
            }
            menuOverlayCapture = null
            revealMenuOverlay(onShown)
        }
    }

    /** Taking the picture of the page for the bar that opens, see [showMenuOverlay] */
    private var menuOverlayCapture: Job? = null

    /** The bar slides away */
    private var menuOverlayClosing = false

    /**
     * While the bar is open the page stays live under it (its loads, Back and Forward of the bar show at once),
     * but takes no focus and shows no cursor
     */
    private fun coverPage(covered: Boolean) {
        vb.flWebViewContainer.descendantFocusability =
            if (covered) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_BEFORE_DESCENDANTS
        if (covered) vb.flWebViewContainer.findFocus()?.clearFocus()
        for (tab in controller.tabsStates) {
            if (tab.isWebEngineCreated) tab.webEngine.virtualCursor?.setCursorHidden(covered && tab.selected)
        }
    }

    private fun revealMenuOverlay(onShown: (() -> Unit)?) {
        showPreview(tabByTitleIndex(vb.vTabs.current))
        val barHeight = vb.rlActionBar.height.toFloat()

        vb.rlActionBar.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(300)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    if (onShown != null) onShown() else vb.vActionBar.catchFocus()
                }
                .start()

        //the page slides down under the bar, the picture of a previewed tab with it
        vb.ivMiniatures.layoutParams = vb.ivMiniatures.layoutParams.apply { this.height = vb.flWebViewContainer.height }
        for (view in listOf(vb.flWebViewContainer, vb.ivMiniatures)) {
            view.animate().cancel()
            view.translationY = 0f
            view.animate()
                    .translationY(barHeight)
                    .setDuration(300)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
        }
    }

    /** The tab strip of the open bar went to [tab], see [showPreview] */
    private fun displayThumbnail(tab: BrowserTab?) {
        if (!vb.rlActionBar.isVisible || menuOverlayClosing || menuOverlayCapture != null) return
        if (tabByTitleIndex(vb.vTabs.current) != tab) return
        showPreview(tab)
    }

    /**
     * Shows the tab the tab strip of the open bar is at under it: the live page of the current tab, the picture of
     * another one (its engine is not switched), the placeholder for a new tab
     */
    private fun showPreview(tab: BrowserTab?) {
        when {
            tab == null -> {
                vb.llMiniaturePlaceholder.visibility = View.VISIBLE
                vb.ivMiniatures.setImageResource(0)
                vb.ivMiniatures.visibility = View.INVISIBLE
                vb.flWebViewContainer.visibility = View.INVISIBLE
            }
            tab == controller.currentTab.value -> {
                vb.llMiniaturePlaceholder.visibility = View.INVISIBLE
                vb.ivMiniatures.setImageResource(0)
                vb.ivMiniatures.visibility = View.INVISIBLE
                vb.flWebViewContainer.visibility = View.VISIBLE
            }
            else -> {
                vb.llMiniaturePlaceholder.visibility = View.INVISIBLE
                vb.flWebViewContainer.visibility = View.INVISIBLE
                vb.ivMiniatures.visibility = View.VISIBLE
                vb.ivMiniatures.setImageResource(0)
                lifecycleScope.launch {
                    val thumbnail = controller.loadThumbnail(tab)
                    if (tabByTitleIndex(vb.vTabs.current) == tab && vb.ivMiniatures.isVisible) {
                        vb.ivMiniatures.setImageBitmap(thumbnail)
                    }
                }
            }
        }
    }

    private fun hideMenuOverlay() {
        if (vb.rlActionBar.visibility == View.INVISIBLE || menuOverlayClosing) {
            return
        }
        //closed before it showed: it does not show
        menuOverlayCapture?.cancel()
        menuOverlayCapture = null
        menuOverlayClosing = true
        uiHandler.removeCallbacks(displayThumbnailRunnable)
        //the suggestions go with the editing at once, not when the bar is gone
        vb.vActionBar.cancelEditing()
        vb.vSitePanel.hide()
        vb.vTabMenu.hide()
        vb.vPopupMenu.hide()
        vb.vBookmarksPanel.hide()
        vb.vDownloadsPanel.hide()
        vb.vVideosPanel.hide()
        tabOptionsHintAnchor = null
        vb.llTabOptionsHint.visibility = View.GONE

        vb.rlActionBar.animate()
                .translationY(-vb.rlActionBar.height.toFloat())
                .alpha(0f)
                .setDuration(300)
                .setInterpolator(DecelerateInterpolator())
                .start()

        //the page of the current tab comes back from under the bar, also when another tab was previewed
        vb.llMiniaturePlaceholder.visibility = View.INVISIBLE
        vb.ivMiniatures.animate().cancel()
        vb.ivMiniatures.visibility = View.INVISIBLE
        vb.ivMiniatures.setImageResource(0)
        vb.flWebViewContainer.visibility = View.VISIBLE
        vb.flWebViewContainer.animate().cancel()
        vb.flWebViewContainer.animate()
                .translationY(0f)
                .setDuration(300)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    menuOverlayClosing = false
                    vb.rlActionBar.visibility = View.INVISIBLE
                    returnToCurrentTab()
                    coverPage(false)
                    if (findInPage.isOpen) vb.vFindBar.focusField() else focusPage()
                }
                .start()
    }

    /** Leaving the bar does not switch tabs: the previewed tab becomes the current one again */
    private fun returnToCurrentTab() {
        if (controller.tabsStates.isEmpty()) {
            host.openInNewTab(settingsModel.homePage, 0)
            return
        }
        vb.vTabs.resetPreview()
        vb.vActionBar.setAddressBoxText(controller.currentTabState.value.url)
    }

    /** OK on a tab switches to it */
    private fun syncTabWithTitles() {
        val tab = tabByTitleIndex(vb.vTabs.current)
        if (tab == null) {
            host.openInNewTab(settingsModel.homePage, if (vb.vTabs.current < 0) 0 else controller.tabsStates.size)
        } else if (!tab.selected) {
            controller.changeTab(tab)
        }
    }
}
