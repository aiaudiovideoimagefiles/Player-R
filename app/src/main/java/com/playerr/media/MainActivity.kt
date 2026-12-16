
package com.playerr.media

import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.common.util.concurrent.ListenableFuture
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private data class Entry(
        val uri: Uri,
        val name: String,
        val isVideo: Boolean
    )

    private var controller: MediaController? = null
    private lateinit var controllerFuture: ListenableFuture<MediaController>

    private val files = mutableListOf<Entry>()
    private val bookmarks = mutableListOf<Long>()
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var playerView: PlayerView
    private lateinit var titleText: TextView
    private lateinit var timeText: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var controls: LinearLayout
    private lateinit var lockButton: MaterialButton

    private var playerScreen = false
    private var audioMode = false
    private var locked = false
    private var speedIndex = 2
    private var pointA = -1L
    private var pointB = -1L

    private val speeds = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

    private var sleepRunnable: Runnable? = null

    private val progressRunnable = object : Runnable {
        override fun run() {
            if (playerScreen) updateProgress()
            handler.postDelayed(this, 500)
        }
    }

    private val openFiles =
        registerForActivityResult(
            ActivityResultContracts.OpenMultipleDocuments()
        ) { uris ->
            if (uris.isEmpty()) return@registerForActivityResult

            uris.forEach { uri ->
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }

                val name = getFileName(uri)
                val type = contentResolver.getType(uri) ?: ""

                files.add(
                    Entry(uri, name, type.startsWith("video/"))
                )
            }

            syncPlaylist()
            showHome()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(247, 248, 255)
        window.navigationBarColor = Color.BLACK

        showHome()
        //connectPlayer()
        handler.post(progressRunnable)
    }

    private fun connectPlayer() {
        val token = SessionToken(
            this,
            ComponentName(this, PlaybackService::class.java)
        )

        controllerFuture =
            MediaController.Builder(this, token).buildAsync()

        controllerFuture.addListener({
            if (isFinishing || isDestroyed) return@addListener

            try {
                controller = controllerFuture.get()

                controller?.addListener(object : Player.Listener {

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        updatePlayerButtons()
                    }

                    override fun onMediaItemTransition(
                        mediaItem: MediaItem?,
                        reason: Int
                    ) {
                        updateTitle()
                    }
                })

                syncPlaylist()

            } catch (_: Exception) {
                Toast.makeText(
                    this,
                    "Player service connection failed",
                    Toast.LENGTH_LONG
                ).show()
            }
        }, mainExecutor)
    }

    private fun syncPlaylist() {
        val p = controller ?: return

        if (files.isEmpty()) {
            p.clearMediaItems()
            return
        }

        val items = files.map {
            MediaItem.Builder()
                .setUri(it.uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(it.name)
                        .build()
                )
                .build()
        }

        p.setMediaItems(items)
        p.prepare()
    }

    private fun getFileName(uri: Uri): String {
        var name = "Media file"

        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)

            if (index >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(index) ?: name
            }
        }

        return name
    }

    // HOME SCREEN

    private fun showHome() {
        playerScreen = false
        locked = false
        showSystemBars()

        window.statusBarColor = Color.rgb(247, 248, 255)
        window.navigationBarColor = Color.BLACK

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
            setBackgroundColor(Color.rgb(247, 248, 255))
        }

        val scroll = ScrollView(this)
        scroll.addView(page)

        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }

        val logo = TextView(this).apply {
            text = "▶"
            textSize = 34f
            setTextColor(Color.rgb(80, 30, 240))
        }

        val heading = TextView(this).apply {
            text = "Player-R"
            textSize = 30f
            setTypeface(null, 1)
            setTextColor(Color.rgb(20, 28, 65))
        }

        header.addView(logo)
        header.addView(heading)
        page.addView(header)

        page.addView(
            text("Play More... Feel Better.", 14f, Color.DKGRAY).apply {
                setPadding(0, 0, 0, dp(18))
            }
        )

        val add = button("＋  Add Audio / Video") {
            openFiles.launch(arrayOf("video/*", "audio/*"))
        }
        page.addView(add)

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        listOf("All", "Video", "Audio", "Folders").forEach { tab ->
            tabs.addView(
                smallButton(tab) {
                    when (tab) {
                        "Video" -> showFileList(true)
                        "Audio" -> showFileList(false)
                        "Folders" -> showFileList(null)
                        else -> showFileList(null)
                    }
                },
                LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                    setMargins(dp(3), dp(10), dp(3), dp(10))
                }
            )
        }

        page.addView(tabs)

        val videoCount = files.count { it.isVideo }
        val audioCount = files.size - videoCount

        val stats = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        stats.addView(
            dashboardCard("▣", "Videos", videoCount.toString()) {
                showFileList(true)
            },
            LinearLayout.LayoutParams(0, dp(112), 1f).apply {
                setMargins(0, 0, dp(6), 0)
            }
        )

        stats.addView(
            dashboardCard("♫", "Music", audioCount.toString()) {
                showFileList(false)
            },
            LinearLayout.LayoutParams(0, dp(112), 1f).apply {
                setMargins(dp(6), 0, 0, 0)
            }
        )

        page.addView(stats)

        val stats2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        stats2.addView(
            dashboardCard("▰", "All Files", files.size.toString()) {
                showFileList(null)
            },
            LinearLayout.LayoutParams(0, dp(112), 1f).apply {
                setMargins(0, 0, dp(6), 0)
            }
        )

        stats2.addView(
            dashboardCard("◷", "Recently Played", "Open") {
                if (files.isNotEmpty()) openPlayer(0)
                else chooseFiles()
            },
            LinearLayout.LayoutParams(0, dp(112), 1f).apply {
                setMargins(dp(6), 0, 0, 0)
            }
        )

        page.addView(stats2)

        page.addView(sectionTitle("Continue Watching"))

        val currentTitle = controller?.currentMediaItem
            ?.mediaMetadata?.title?.toString()

        page.addView(
            button(
                if (currentTitle.isNullOrBlank()) {
                    "▶  Select a video or audio file"
                } else {
                    "▶  $currentTitle"
                }
            ) {
                if ((controller?.mediaItemCount ?: 0) > 0) {
                    openPlayer(controller?.currentMediaItemIndex ?: 0)
                } else {
                    chooseFiles()
                }
            }
        )

        page.addView(sectionTitle("My Playlists"))

        page.addView(
            button("♡  My Playlist  •  ${files.size} items") {
                showFileList(null)
            }
        )

        page.addView(sectionTitle("Quick Settings"))

        page.addView(
            button("⚙  Player Settings") {
                showSettings()
            }
        )

        val bottom = TextView(this).apply {
            text = "⌂  Home          ▤  Playlist          ▣  Files          ⚙  Settings"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(35, 45, 100))
            setPadding(0, dp(24), 0, dp(12))
            setOnClickListener { showSettings() }
        }

        page.addView(bottom)
        setContentView(scroll)
    }

    private fun showFileList(videoOnly: Boolean?) {
        val filtered = when (videoOnly) {
            true -> files.filter { it.isVideo }
            false -> files.filter { !it.isVideo }
            else -> files
        }

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(16))
            setBackgroundColor(Color.rgb(247, 248, 255))
        }

        page.addView(button("←  Back to Home") { showHome() })

        page.addView(
            sectionTitle(
                when (videoOnly) {
                    true -> "Videos"
                    false -> "Audio"
                    else -> "All Media"
                }
            )
        )

        filtered.forEach { entry ->
            page.addView(
                button(
                    (if (entry.isVideo) "▶  " else "♫  ") + entry.name
                ) {
                    val index = files.indexOf(entry)
                    if (index >= 0) openPlayer(index)
                }
            )
        }

        if (filtered.isEmpty()) {
            page.addView(text("No files added yet.", 16f, Color.DKGRAY))
            page.addView(button("＋ Add Files") { chooseFiles() })
        }

        val scroll = ScrollView(this)
        scroll.addView(page)
        setContentView(scroll)
    }

    private fun chooseFiles() {
        openFiles.launch(arrayOf("video/*", "audio/*"))
    }

    // FULL SCREEN PLAYER

    private fun openPlayer(index: Int) {
        val p = controller

        if (p == null) {
            Toast.makeText(
                this,
                "Player is connecting...",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (files.isEmpty()) {
            chooseFiles()
            return
        }

        if (p.mediaItemCount != files.size) {
            syncPlaylist()
        }

        val safeIndex = index.coerceIn(0, files.lastIndex)

        p.seekTo(safeIndex, 0)
        p.play()

        showPlayer()
    }

    private fun showPlayer() {
        playerScreen = true
        showImmersiveMode()

        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        top.addView(
            smallButton("‹") { showHome() },
            LinearLayout.LayoutParams(dp(48), dp(48))
        )

        titleText = text("Player-R", 16f, Color.WHITE)
        titleText.maxLines = 1
        titleText.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE

        top.addView(
            titleText,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        top.addView(
            smallButton("⋮") { showPlayerMenu(it) },
            LinearLayout.LayoutParams(dp(48), dp(48))
        )

        root.addView(top)

        playerView = PlayerView(this).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(Color.BLACK)
            setBackgroundColor(Color.BLACK)
        }

        root.addView(
            playerView,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        playerView.player = controller

        timeText = text(
            "00:00                         00:00",
            13f,
            Color.WHITE
        )

        timeText.setPadding(dp(8), dp(8), dp(8), dp(2))
        root.addView(timeText)

        seekBar = SeekBar(this).apply {
            max = 1000

            progressTintList =
                android.content.res.ColorStateList.valueOf(
                    Color.rgb(255, 105, 25)
                )

            thumbTintList =
                android.content.res.ColorStateList.valueOf(
                    Color.rgb(255, 105, 25)
                )

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {

                    override fun onProgressChanged(
                        bar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                    }

                    override fun onStartTrackingTouch(bar: SeekBar?) {
                    }

                    override fun onStopTrackingTouch(bar: SeekBar?) {
                        val duration = controller?.duration ?: 0L

                        if (duration > 0 && duration != C.TIME_UNSET) {
                            controller?.seekTo(
                                duration * (bar?.progress ?: 0) / 1000
                            )
                        }
                    }
                }
            )
        }

        root.addView(seekBar)

        controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }

        val mainControls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }

        mainControls.addView(
            smallButton("↶ 10") {
                seekBy(-10_000)
            }
        )

        mainControls.addView(
            smallButton("◀") {
                controller?.seekToPreviousMediaItem()
            }
        )

        mainControls.addView(
            button("▶ / Ⅱ") {
                controller?.let {
                    if (it.isPlaying) it.pause() else it.play()
                    updatePlayerButtons()
                }
            },
            LinearLayout.LayoutParams(0, dp(54), 1f)
        )

        mainControls.addView(
            smallButton("▶") {
                controller?.seekToNextMediaItem()
            }
        )

        mainControls.addView(
            smallButton("10 ↷") {
                seekBy(10_000)
            }
        )

        controls.addView(mainControls)

        val extraControls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }

        extraControls.addView(
            smallButton("🔒") {
                toggleLock()
            }
        )

        extraControls.addView(
            smallButton("1.0x") {
                changeSpeed()
            }
        )

        extraControls.addView(
            smallButton("⋮ More") {
                showPlayerMenu(it)
            }
        )

        controls.addView(extraControls)
        root.addView(controls)

        lockButton = smallButton("🔓 Unlock") {
            locked = false
            controls.visibility = View.VISIBLE
            lockButton.visibility = View.GONE
        }

        lockButton.visibility = View.GONE
        root.addView(lockButton)

        setContentView(root)

        updateTitle()
        updateProgress()
        updatePlayerButtons()
    }

    private fun updateTitle() {
        if (!::titleText.isInitialized) return

        titleText.text = controller?.currentMediaItem
            ?.mediaMetadata?.title?.toString() ?: "Player-R"
    }

    private fun updatePlayerButtons() {
        if (!::controls.isInitialized) return
    }

    private fun updateProgress() {
        val p = controller ?: return

        if (!::seekBar.isInitialized || !::timeText.isInitialized) {
            return
        }

        val duration = p.duration
        val position = p.currentPosition.coerceAtLeast(0L)

        if (duration > 0 && duration != C.TIME_UNSET) {
            seekBar.progress =
                ((position * 1000L) / duration)
                    .toInt()
                    .coerceIn(0, 1000)
        }

        timeText.text =
            "${formatTime(position)}                         ${formatTime(duration)}"

        if (pointA >= 0 && pointB > pointA && position >= pointB) {
            p.seekTo(pointA)
        }
    }

    private fun formatTime(ms: Long): String {
        if (ms < 0 || ms == C.TIME_UNSET) return "--:--"

        val total = ms / 1000
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60

        return if (hours > 0) {
            String.format(
                Locale.US,
                "%d:%02d:%02d",
                hours,
                minutes,
                seconds
            )
        } else {
            String.format(
                Locale.US,
                "%02d:%02d",
                minutes,
                seconds
            )
        }
    }

    private fun seekBy(amount: Long) {
        val p = controller ?: return
        val duration = p.duration

        val target = (p.currentPosition + amount).coerceAtLeast(0L)

        p.seekTo(
            if (duration > 0 && duration != C.TIME_UNSET) {
                target.coerceAtMost(duration)
            } else {
                target
            }
        )
    }

    // VLC-STYLE MENU

    private fun showPlayerMenu(anchor: View) {
        val menu = android.widget.PopupMenu(this, anchor)

        menu.menu.add(0, 1, 1, "Lock")
        menu.menu.add(0, 2, 2, "Sleep Timer")
        menu.menu.add(0, 3, 3, "Playback Speed")
        menu.menu.add(0, 4, 4, "Jump to Time")
        menu.menu.add(0, 5, 5, "Play as Audio")
        menu.menu.add(0, 6, 6, "Repeat Mode")
        menu.menu.add(0, 7, 7, "A-B Repeat: Set A")
        menu.menu.add(0, 8, 8, "A-B Repeat: Set B")
        menu.menu.add(0, 9, 9, "A-B Repeat: Clear")
        menu.menu.add(0, 10, 10, "Add Bookmark")
        menu.menu.add(0, 11, 11, "Bookmarks")
        menu.menu.add(0, 12, 12, "Video Information")
        menu.menu.add(0, 13, 13, "Save Playlist")
        menu.menu.add(0, 14, 14, "Equalizer")

        menu.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> toggleLock()

                2 -> showSleepTimer()

                3 -> changeSpeed()

                4 -> showJumpDialog()

                5 -> toggleAudioMode()

                6 -> cycleRepeatMode()

                7 -> {
                    pointA = controller?.currentPosition ?: 0L

                    Toast.makeText(
                        this,
                        "A point set",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                8 -> {
                    pointB = controller?.currentPosition ?: 0L

                    Toast.makeText(
                        this,
                        if (pointB > pointA) {
                            "B point set"
                        } else {
                            "Set A before B"
                        },
                        Toast.LENGTH_SHORT
                    ).show()
                }

                9 -> {
                    pointA = -1L
                    pointB = -1L

                    Toast.makeText(
                        this,
                        "A-B repeat cleared",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                10 -> {
                    bookmarks.add(controller?.currentPosition ?: 0L)

                    Toast.makeText(
                        this,
                        "Bookmark added",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                11 -> showBookmarks()

                12 -> showVideoInfo()

                13 -> sharePlaylist()

                14 -> showEqualizerInfo()
            }

            true
        }

        menu.show()
    }

    private fun toggleLock() {
        if (!::controls.isInitialized) return

        locked = !locked

        controls.visibility =
            if (locked) View.GONE else View.VISIBLE

        lockButton.visibility =
            if (locked) View.VISIBLE else View.GONE
    }

    private fun changeSpeed() {
        speedIndex = (speedIndex + 1) % speeds.size
        val speed = speeds[speedIndex]

        controller?.setPlaybackParameters(
            PlaybackParameters(speed)
        )

        Toast.makeText(
            this,
            "Speed: ${speed}x",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun toggleAudioMode() {
        audioMode = !audioMode

        if (::playerView.isInitialized) {
            playerView.visibility =
                if (audioMode) View.INVISIBLE else View.VISIBLE
        }

        Toast.makeText(
            this,
            if (audioMode) "Playing as audio" else "Video mode",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun cycleRepeatMode() {
        val p = controller ?: return

        p.repeatMode = when (p.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }

        val label = when (p.repeatMode) {
            Player.REPEAT_MODE_ONE -> "Repeat One"
            Player.REPEAT_MODE_ALL -> "Repeat All"
            else -> "Repeat Off"
        }

        Toast.makeText(
            this,
            label,
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun showSleepTimer() {
        val options = arrayOf(
            "15 minutes",
            "30 minutes",
            "45 minutes",
            "60 minutes",
            "Cancel timer"
        )

        android.app.AlertDialog.Builder(this)
            .setTitle("Sleep Timer")
            .setItems(options) { _, which ->

                sleepRunnable?.let {
                    handler.removeCallbacks(it)
                }

                if (which == 4) {
                    sleepRunnable = null
                    return@setItems
                }

                val minutes = intArrayOf(15, 30, 45, 60)[which]

                val task = Runnable {
                    controller?.pause()

                    Toast.makeText(
                        this,
                        "Sleep timer finished",
                        Toast.LENGTH_LONG
                    ).show()
                }

                sleepRunnable = task

                handler.postDelayed(
                    task,
                    minutes * 60_000L
                )

                Toast.makeText(
                    this,
                    "Timer set: $minutes minutes",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .show()
    }

    private fun showJumpDialog() {
        val input = EditText(this).apply {
            hint = "Example: 01:25 or 1:02:30"
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }

        android.app.AlertDialog.Builder(this)
            .setTitle("Jump to Time")
            .setView(input)
            .setPositiveButton("Go") { _, _ ->

                val parts = input.text.toString()
                    .trim()
                    .split(":")

                try {
                    val seconds = when (parts.size) {
                        2 -> parts[0].toLong() * 60 +
                            parts[1].toLong()

                        3 -> parts[0].toLong() * 3600 +
                            parts[1].toLong() * 60 +
                            parts[2].toLong()

                        else -> parts[0].toLong()
                    }

                    controller?.seekTo(seconds * 1000)

                } catch (_: Exception) {
                    Toast.makeText(
                        this,
                        "Invalid time",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showBookmarks() {
        if (bookmarks.isEmpty()) {
            Toast.makeText(
                this,
                "No bookmarks yet",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val labels = bookmarks.mapIndexed { index, time ->
            "${index + 1}. ${formatTime(time)}"
        }.toTypedArray()

        android.app.AlertDialog.Builder(this)
            .setTitle("Bookmarks")
            .setItems(labels) { _, which ->
                controller?.seekTo(bookmarks[which])
            }
            .show()
    }

    private fun showVideoInfo() {
        val p = controller ?: return
        val item = p.currentMediaItem

        val info = """
            Name: ${item?.mediaMetadata?.title ?: "Unknown"}
            Duration: ${formatTime(p.duration)}
            Position: ${formatTime(p.currentPosition)}
            Playback speed: ${p.playbackParameters.speed}x
            Repeat mode: ${p.repeatMode}
        """.trimIndent()

        android.app.AlertDialog.Builder(this)
            .setTitle("Media Information")
            .setMessage(info)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun sharePlaylist() {
        if (files.isEmpty()) {
            Toast.makeText(
                this,
                "Playlist is empty",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val text = files.joinToString("\n") {
            it.name
        }

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Player-R Playlist")
            putExtra(Intent.EXTRA_TEXT, text)
        }

        startActivity(
            Intent.createChooser(intent, "Share playlist")
        )
    }

    private fun showEqualizerInfo() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Equalizer")
            .setMessage(
                "Equalizer controls will be added in the next stage. " +
                    "This version does not yet provide audio-band adjustments."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showSettings() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Player-R Settings")
            .setItems(
                arrayOf(
                    "Playback Speed",
                    "Repeat Mode",
                    "Sleep Timer",
                    "Add Media",
                    "Clear Playlist"
                )
            ) { _, which ->

                when (which) {
                    0 -> changeSpeed()

                    1 -> cycleRepeatMode()

                    2 -> showSleepTimer()

                    3 -> chooseFiles()

                    4 -> {
                        files.clear()
                        controller?.clearMediaItems()
                        showHome()
                    }
                }
            }
            .show()
    }

    // UI HELPERS

    private fun dashboardCard(
        symbol: String,
        label: String,
        count: String,
        action: () -> Unit
    ): View {

        val card = MaterialCardView(this).apply {
            radius = dp(16).toFloat()
            cardElevation = dp(2).toFloat()
            setCardBackgroundColor(Color.WHITE)
            setOnClickListener { action() }
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(8), dp(6), dp(8))
        }

        content.addView(
            text(symbol, 28f, Color.rgb(95, 30, 240))
        )

        content.addView(
            text(label, 14f, Color.BLACK)
        )

        content.addView(
            text(count, 13f, Color.DKGRAY)
        )

        card.addView(content)

        return card
    }

    private fun sectionTitle(value: String): TextView {
        return text(
            value,
            19f,
            Color.rgb(20, 28, 65)
        ).apply {
            setTypeface(null, 1)
            setPadding(0, dp(20), 0, dp(8))
        }
    }

    private fun text(
        value: String,
        size: Float,
        color: Int
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
        }
    }

    private fun button(
        value: String,
        action: () -> Unit
    ): MaterialButton {

        return MaterialButton(this).apply {
            text = value
            isAllCaps = false
            textSize = 14f
            cornerRadius = dp(15)
            setBackgroundColor(Color.rgb(48, 75, 235))
            setTextColor(Color.WHITE)
            setOnClickListener { action() }

            layoutParams = LinearLayout.LayoutParams(
                -1,
                dp(50)
            ).apply {
                topMargin = dp(7)
                bottomMargin = dp(7)
            }
        }
    }

    private fun smallButton(
        value: String,
        action: (View) -> Unit
    ): MaterialButton {

        return MaterialButton(this).apply {
            text = value
            isAllCaps = false
            textSize = 13f
            cornerRadius = dp(12)
            setBackgroundColor(Color.rgb(30, 30, 30))
            setTextColor(Color.WHITE)
            setOnClickListener {
                action(this)
            }
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun showImmersiveMode() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.hide(
                android.view.WindowInsets.Type.statusBars() or
                    android.view.WindowInsets.Type.navigationBars()
            )
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    private fun showSystemBars() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.show(
                android.view.WindowInsets.Type.statusBars() or
                    android.view.WindowInsets.Type.navigationBars()
            )
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_VISIBLE
        }

        window.clearFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
    }

    override fun onBackPressed() {
        if (playerScreen) {
            showHome()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(progressRunnable)

        sleepRunnable?.let {
            handler.removeCallbacks(it)
        }

        if (::playerView.isInitialized) {
            playerView.player = null
        }

        if (::controllerFuture.isInitialized) {
            MediaController.releaseFuture(controllerFuture)
        }

        controller = null

        super.onDestroy()
    }
}
