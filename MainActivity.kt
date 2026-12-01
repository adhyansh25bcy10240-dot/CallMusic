
package com.example.callmusic // Keep your project's package name here

// Imports required for handling audio, selecting files, managing the screen
// and connecting the app with Android system services.
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

// MainActivity is the main screen of our application.
// It handles audio selection, playback and routing audio to the earpiece.
class MainActivity : AppCompatActivity() {

    // MediaPlayer is responsible for playing the selected audio file.
    // '?' means that this variable can also hold null when no player exists.
    private var mediaPlayer: MediaPlayer? = null

    // AudioManager is used to control audio settings and choose the audio output device.
    private lateinit var audioManager: AudioManager

    // PowerManager is used to manage device power-related features.
    private lateinit var powerManager: PowerManager

    // WakeLock helps control the screen when the phone is brought near the user's ear.
    // It remains null if the device does not support the required wake lock.
    private var proximityWakeLock: PowerManager.WakeLock? = null

    // References to the TextView and Play/Pause button in activity_main.xml.
    private lateinit var tvSongName: TextView
    private lateinit var btnPlayPause: Button

    // Opens the Android file picker so the user can select an audio file.
    // Once the user selects a file, its URI (file location reference) is returned.
    // If the user cancels the selection, the URI will be null.
    private val pickAudioLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->

        // Check whether the user actually selected a file.
        if (uri != null) {
            // Load the selected audio file and start playing it.
            loadAndPlayAudio(uri)
        }
    }

    // onCreate() runs when the activity is created for the first time.
    // It initializes the layout, UI elements and required Android services.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Connects this Kotlin activity with its XML layout.
        setContentView(R.layout.activity_main)

        // Connect the Kotlin variables with their corresponding XML elements using IDs.
        tvSongName = findViewById(R.id.tvSongName)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        val btnSelect: Button = findViewById(R.id.btnSelect)

        // Get AudioManager from Android to control audio routing and output.
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        // Get PowerManager to access device power and proximity-related features.
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager

        // Check whether the device supports turning off the screen
        // when the proximity sensor detects something close to it.
        if (powerManager.isWakeLockLevelSupported(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK
            )
        ) {

            // Create a proximity wake lock.
            // When the phone is close to the user's ear, the screen can turn off
            // to prevent accidental touches while listening.
            proximityWakeLock = powerManager.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "EarpiecePlayer::ProximityLock"
            )
        }

        // When the Select Audio button is clicked, open the Android file picker.
        btnSelect.setOnClickListener {

            // "audio/*" filters the file picker to show audio files.
            pickAudioLauncher.launch("audio/*")
        }

        // When the Play/Pause button is clicked, check the current playback state
        // and either start playing or pause the audio.
        btnPlayPause.setOnClickListener {
            togglePlayPause()
        }
    }

    // This function loads the selected audio file into MediaPlayer
    // and starts playback through the phone's earpiece.
    private fun loadAndPlayAudio(audioUri: Uri) {

        // Release any previously loaded audio before loading a new file.
        releasePlayer()

        try {

            // Create a new MediaPlayer instance and configure it.
            mediaPlayer = MediaPlayer().apply {

                // Define how Android should handle the audio being played.
                setAudioAttributes(
                    AudioAttributes.Builder()

                        // Treat the audio as voice communication.
                        // This helps Android use communication audio routing.
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)

                        // Specify that the audio contains spoken content.
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)

                        // Apply the audio configuration.
                        .build()
                )

                // Set the selected audio file as the source for MediaPlayer.
                // applicationContext provides the application context.
                setDataSource(applicationContext, audioUri)

                // Prepare the audio file so that it is ready for playback.
                // This is synchronous, meaning the function waits until preparation finishes.
                prepare()

                // Enable looping so the audio starts again automatically
                // when it reaches the end.
                isLooping = true
            }

            // Display the selected audio file's name on the screen.
            // If the file name is unavailable, display "Selected Track" instead.
            tvSongName.text = audioUri.lastPathSegment ?: "Selected Track"

            // Enable the Play/Pause button because an audio file is now loaded.
            btnPlayPause.isEnabled = true

            // Start playing the selected audio.
            startPlayback()

        } catch (e: Exception) {

            // Show an error message if the selected audio file cannot be loaded or played.
            Toast.makeText(this, "Cannot play this file", Toast.LENGTH_SHORT).show()
        }
    }

    // Checks whether the audio is currently playing.
    // If it is playing, pause it. Otherwise, start playback.
    private fun togglePlayPause() {

        // Get the current MediaPlayer instance.
        // If no player exists, exit the function using return.
        val player = mediaPlayer ?: return

        // Check the current playback state.
        if (player.isPlaying) {

            // Audio is already playing, so pause it.
            pausePlayback()

        } else {

            // Audio is currently paused, so start it again.
            startPlayback()
        }
    }

    // This function starts audio playback through the phone's earpiece.
    private fun startPlayback() {

        // First configure Android to route audio through the earpiece.
        routeToEarpiece()

        // Check whether the proximity wake lock exists and is not already active.
        // If so, acquire it to enable proximity-based screen control.
        if (proximityWakeLock?.isHeld == false) {
            proximityWakeLock?.acquire()
        }

        // Start playing the loaded audio file.
        mediaPlayer?.start()

        // Change the button text to Pause because audio is now playing.
        btnPlayPause.text = "Pause"
    }

    // Pauses the currently playing audio and restores normal audio settings.
    private fun pausePlayback() {

        // Pause the audio without removing the loaded file.
        mediaPlayer?.pause()

        // Restore Android's normal audio routing mode.
        resetAudioRouting()

        // Release the wake lock if it is currently active.
        // This allows normal screen behaviour to resume.
        if (proximityWakeLock?.isHeld == true) {
            proximityWakeLock?.release()
        }

        // Change the button text back to Play.
        btnPlayPause.text = "Play"
    }

    // Configures the phone to play audio through its built-in earpiece
    // instead of the loudspeaker.
    private fun routeToEarpiece() {

        // Set Android's audio mode to communication mode.
        // This allows the system to use communication-related audio routing.
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION

        // Android 12 (API 31) and newer provide a dedicated API
        // for selecting the communication audio output device.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {

            // Get the available communication audio devices.
            // Find the built-in earpiece from the available devices.
            val earpiece = audioManager.availableCommunicationDevices
                .firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }

            // Check whether a built-in earpiece was found.
            if (earpiece != null) {

                // Tell Android to use the earpiece as the communication audio output.
                audioManager.setCommunicationDevice(earpiece)
            }

        } else {

            // For Android versions older than Android 12,
            // use the older speakerphone setting to disable loudspeaker output.
            // DEPRECATION suppresses the warning for this older API.
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
        }
    }

    // Restores the audio system to its normal state after playback is paused
    // or the audio player is released.
    private fun resetAudioRouting() {

        // On Android 12 and newer, clear the selected communication device.
        // Android will then choose the appropriate default audio output.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.clearCommunicationDevice()
        }

        // Return the audio mode to normal instead of communication mode.
        audioManager.mode = AudioManager.MODE_NORMAL
    }

    // Stops playback and frees the resources used by MediaPlayer.
    // This is important when loading another file or closing the app.
    private fun releasePlayer() {

        // Stop the current audio if a player exists.
        mediaPlayer?.stop()

        // Release MediaPlayer resources so they are no longer occupied.
        mediaPlayer?.release()

        // Set the player to null because it is no longer usable.
        mediaPlayer = null

        // Restore the default audio routing settings.
        resetAudioRouting()

        // Release the proximity wake lock if it is still active.
        if (proximityWakeLock?.isHeld == true) {
            proximityWakeLock?.release()
        }

        // Reset the button text and disable it until another audio file is selected.
        btnPlayPause.text = "Play"
        btnPlayPause.isEnabled = false
    }

    // onDestroy() is called when the activity is being destroyed.
    // Release the audio player and other resources to avoid leaving them active.
    override fun onDestroy() {
        super.onDestroy()

        // Stop playback and clean up MediaPlayer, audio routing and wake lock.
        releasePlayer()
    }
}
