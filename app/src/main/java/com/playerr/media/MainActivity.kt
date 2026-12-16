
package com.playerr.media

import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.ItemTouchHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.common.util.concurrent.ListenableFuture

class MainActivity : AppCompatActivity() {

    private var controller: MediaController? = null
    private lateinit var controllerFuture: ListenableFuture<MediaController>

    private lateinit var playerView: PlayerView
    private lateinit var playerCard: MaterialCardView
    private lateinit var playlistAdapter: PlaylistAdapter
    private lateinit var playlist: RecyclerView
    private lateinit var status: TextView
    private lateinit var audioButton: MaterialButton
    private lateinit var speedButton: MaterialButton

    private var audioMode = false
    private val mediaItems = mutableListOf<MediaItem>()
    private var speedIndex = 2

    private val speeds = floatArrayOf(
        0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f
    )

    private val openFiles =
        registerForActivityResult(
            ActivityResultContracts.OpenMultipleDocuments()
        ) { uris: List<Uri> ->

            if (uris.isEmpty()) return@registerForActivityResult

            val newItems = mutableListOf<MediaItem>()

            uris.forEach { uri ->

                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                    // Temporary access may still work for this session.
                }

                val name = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?: "Media file"

                val item = MediaItem.Builder()
                    .setUri(uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(name)
                            .build()
                    )
                    .build()

                mediaItems.add(item)
                newItems.add(item)
                playlistAdapter.addItem(uri, name)
            }

            val p = controller

            if (p != null) {
                val wasEmpty = p.mediaItemCount == 0

                p.addMediaItems(newItems)

                if (wasEmpty) {
                    p.prepare()
                    p.play()
                }
            }

            status.text = "${mediaItems.size} files in playlist"
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE

        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        buildScreen()
        connectPlayer()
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

                playerView.player = controller

                controller?.addListener(object : Player.Listener {

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        status.text =
                            if (isPlaying) "Playing" else "Paused"
                    }

                    override fun onMediaItemTransition(
                        mediaItem: MediaItem?,
                        reason: Int
                    ) {
                        status.text =
                            mediaItem?.mediaMetadata?.title?.toString()
                                ?: "Ready to play"
                    }
                })

                // Add files selected before player connection.
                if (mediaItems.isNotEmpty() &&
                    controller?.mediaItemCount == 0
                ) {
                    controller?.setMediaItems(mediaItems)
                    controller?.prepare()
                    controller?.play()
                }

            } catch (e: Exception) {
                status.text = "Player connection failed"
            }

        }, mainExecutor)
    }

    private fun buildScreen() {

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(Color.rgb(247, 249, 255))
        }

        val title = TextView(this).apply {
            text = "Player-R"
            textSize = 27f
            setTextColor(Color.rgb(22, 32, 65))
            setTypeface(null, 1)
        }
        page.addView(title)

        status = TextView(this).apply {
            text = "Ready to play"
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(12), 0, dp(12))
        }
        page.addView(status)

        val openButton = makeButton("＋ Add Audio / Video") {
            openFiles.launch(arrayOf("video/*", "audio/*"))
        }
        page.addView(openButton)

        playerCard = MaterialCardView(this).apply {
            radius = dp(18).toFloat()
            cardElevation = dp(3).toFloat()
            setCardBackgroundColor(Color.BLACK)
        }

        playerView = PlayerView(this).apply {
            useController = true
            controllerAutoShow = true
        }

        playerCard.addView(
            playerView,
            android.view.ViewGroup.LayoutParams(
                -1,
                dp(220)
            )
        )

        page.addView(
            playerCard,
            LinearLayout.LayoutParams(-1, dp(220)).apply {
                topMargin = dp(12)
            }
        )

        audioButton = makeButton("Audio Mode: Off") {

            audioMode = !audioMode

            playerCard.visibility =
                if (audioMode) View.GONE else View.VISIBLE

            audioButton.text =
                if (audioMode) "Audio Mode: On"
                else "Audio Mode: Off"
        }

        page.addView(audioButton)

        val playButton = makeButton("▶ Play / Pause") {

            val p = controller

            if (p == null) {
                Toast.makeText(
                    this,
                    "Player is connecting. Please wait.",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                if (p.isPlaying) p.pause() else p.play()
            }
        }

        page.addView(playButton)

        speedButton = makeButton("Playback Speed: 1.0x") {

            val p = controller

            if (p != null) {
                speedIndex = (speedIndex + 1) % speeds.size

                val speed = speeds[speedIndex]

                p.setPlaybackParameters(
                    PlaybackParameters(speed)
                )

                speedButton.text =
                    "Playback Speed: ${speed}x"
            }
        }

        page.addView(speedButton)

        val playlistTitle = TextView(this).apply {
            text = "MY PLAYLIST"
            textSize = 16f
            setTypeface(null, 1)
            setTextColor(Color.rgb(22, 32, 65))
            setPadding(0, dp(18), 0, dp(8))
        }

        page.addView(playlistTitle)

        playlist = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            isNestedScrollingEnabled = false
        }

        playlistAdapter = PlaylistAdapter(

            onPlay = { position ->

                controller?.let { p ->
                    if (position in 0 until p.mediaItemCount) {
                        p.seekTo(position, 0)
                        p.play()
                    }
                }
            },

            onMove = { from, to ->

                if (from in mediaItems.indices &&
                    to in mediaItems.indices
                ) {
                    val item = mediaItems.removeAt(from)
                    mediaItems.add(to, item)

                    controller?.let { p ->
                        if (from < p.mediaItemCount &&
                            to < p.mediaItemCount
                        ) {
                            p.moveMediaItem(from, to)
                        }
                    }
                }
            },

            onRemove = { position ->

                if (position in mediaItems.indices) {
                    mediaItems.removeAt(position)
                    controller?.removeMediaItem(position)
                }
            }
        )

        playlist.adapter = playlistAdapter

        val touchCallback =
            object : ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP or ItemTouchHelper.DOWN,
                0
            ) {

                override fun onMove(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                    target: RecyclerView.ViewHolder
                ): Boolean {

                    val from = viewHolder.bindingAdapterPosition
                    val to = target.bindingAdapterPosition

                    if (from == RecyclerView.NO_POSITION ||
                        to == RecyclerView.NO_POSITION
                    ) return false

                    playlistAdapter.moveItem(from, to)
                    return true
                }

                override fun onSwiped(
                    viewHolder: RecyclerView.ViewHolder,
                    direction: Int
                ) {}
            }

        ItemTouchHelper(touchCallback)
            .attachToRecyclerView(playlist)

        page.addView(
            playlist,
            LinearLayout.LayoutParams(-1, dp(350))
        )

        val clearButton = makeButton("Clear Playlist") {

            controller?.clearMediaItems()
            mediaItems.clear()
            playlistAdapter.clear()

            status.text = "Playlist cleared"
        }

        page.addView(clearButton)

        val scroll = ScrollView(this)
        scroll.addView(page)

        setContentView(scroll)
    }

    private fun makeButton(
        label: String,
        action: () -> Unit
    ): MaterialButton {

        return MaterialButton(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            cornerRadius = dp(14)
            setBackgroundColor(Color.rgb(30, 91, 245))
            setTextColor(Color.WHITE)
            setOnClickListener { action() }
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {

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
