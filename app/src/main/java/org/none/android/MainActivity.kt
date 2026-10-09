package org.none.android

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.card.MaterialCardView
import com.google.android.material.button.MaterialButton
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import org.none.android.adapters.ButtonPageAdapter
import org.none.android.models.ButtonConfig
import org.none.android.audio.AudioPlayer
import org.none.android.audio.AndroidAudioPlayer
import org.none.android.storage.ILocalStorage
import org.none.android.storage.LocalStorageImpl
import org.none.android.storage.FileProvider
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var audioPlayer: AudioPlayer
    private lateinit var storage: ILocalStorage

    private var isEditMode = false
    private var buttonConfigs = listOf<ButtonConfig>()

    // ViewPager2 components for pagination
    private lateinit var viewPager: androidx.viewpager2.widget.ViewPager2
    private lateinit var pagerAdapter: ButtonPageAdapter
    private lateinit var pageIndicator: LinearLayout
    private lateinit var fabAddButton: com.google.android.material.floatingactionbutton.FloatingActionButton
    private lateinit var fabSettingsHidden: com.google.android.material.floatingactionbutton.FloatingActionButton
    private lateinit var btnExitEditMode: MaterialButton

    private val configureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == ConfigureButtonActivity.RESULT_CONFIGURED) {
            // Show the page of the button just saved: a new one may land on a later page.
            loadButtonConfigurations(result.data?.getIntExtra(ConfigureButtonActivity.EXTRA_BUTTON_ID, 0))
            Toast.makeText(this, getString(R.string.config_saved_short), Toast.LENGTH_SHORT).show()
        }
    }

    private val settingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        when (result.resultCode) {
            SettingsActivity.RESULT_TOGGLE_EDIT ->
                if (result.data?.getBooleanExtra(SettingsActivity.EXTRA_TOGGLE_EDIT_MODE, false) == true) toggleEditMode()
            RESULT_OK -> loadButtonConfigurations() // Data was imported from a backup
        }
    }

    private var settingsIconTapCount = 0
    private var lastTapTime = 0L

    companion object {
        private const val MAX_BUTTONS = 12  // TODO: Consider migrating to shared constant

        // Animation constants
        private const val CARD_ANIMATION_DURATION_MS = 400L
        private const val CARD_ANIMATION_DELAY_MS = 80L
        private const val CARD_ANIMATION_OVERSHOOT = 1.2f
        private const val CARD_ANIMATION_INITIAL_SCALE = 0.8f

        // Button press animation constants
        private const val BUTTON_PRESS_SCALE = 0.92f
        private const val BUTTON_PRESS_DURATION_MS = 50L

        // Settings access constants
        private const val SETTINGS_TAP_COUNT_REQUIRED = 3
        private const val SETTINGS_TAP_TIMEOUT_MS = 3000L

        // Edit mode constants
        private const val EDIT_MODE_STROKE_WIDTH = 8
        private const val EDIT_MODE_ELEVATION_DP = 8f

        // Image padding constants
        private const val IMAGE_PADDING_DP = 8
        private const val IMAGE_BOTTOM_PADDING_DP = 48
    }

    private var currentLanguage: String = ""

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.applyLanguage(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Configurar fullscreen edge-to-edge (después de setContentView)
        hideSystemBars()

        // Mantener pantalla encendida durante uso
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Save current language to detect changes
        currentLanguage = LocaleHelper.getSavedLanguage(this)

        initializeServices()
        initializeViews()
        setupListeners()
        loadButtonConfigurations()
    }

    override fun onResume() {
        super.onResume()
        // Check if language has changed
        val savedLanguage = LocaleHelper.getSavedLanguage(this)
        if (currentLanguage != savedLanguage) {
            // Language changed, recreate to reload default buttons with new language
            recreate()
        }
    }

    override fun onPause() {
        super.onPause()
        // Cancel all animations to prevent excessive binder traffic
        // adapter.cancelAllAnimations() // TODO: Implement for pager adapter if needed
    }

    private fun initializeServices() {
        audioPlayer = AndroidAudioPlayer(this)
        storage = LocalStorageImpl(this, FileProvider(this))
    }

    private fun initializeViews() {
        // Initialize UI components
        fabSettingsHidden = findViewById(R.id.fabSettingsHidden)
        fabAddButton = findViewById(R.id.fabAddButton)
        btnExitEditMode = findViewById(R.id.btnExitEditMode)
        viewPager = findViewById(R.id.viewPagerButtons)

        // Setup ViewPager2 with vertical orientation
        viewPager.orientation = androidx.viewpager2.widget.ViewPager2.ORIENTATION_VERTICAL

        // Initialize pager adapter with empty list
        pagerAdapter = ButtonPageAdapter(
            buttonsPerPage = ButtonPageAdapter.buttonsPerPage(resources),
            allButtons = emptyList(),
            isEditMode = false,
            onButtonClick = { config ->
                if (isEditMode) {
                    openConfigureDialog(config.buttonId)
                } else {
                    playButtonSound(config.buttonId)
                }
            },
            onDeleteClick = { config ->
                onDeleteButtonClick(config)
            }
        )
        viewPager.adapter = pagerAdapter
        pageIndicator = findViewById(R.id.pageIndicator)
        viewPager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = updatePageIndicator()
        })

        // Setup Exit Edit Mode button
        btnExitEditMode.setOnClickListener {
            toggleEditMode()
        }

        // Setup Add Button FAB
        fabAddButton.setOnClickListener {
            onAddButtonClick()
        }
    }

    private fun setupListeners() {
        // Hidden settings icon requires multiple taps to access settings
        fabSettingsHidden.setOnClickListener {
            val currentTime = System.currentTimeMillis()

            // Reset counter if timeout has passed since last tap
            if (currentTime - lastTapTime > SETTINGS_TAP_TIMEOUT_MS) {
                settingsIconTapCount = 0
            }

            lastTapTime = currentTime
            settingsIconTapCount++

            if (settingsIconTapCount >= SETTINGS_TAP_COUNT_REQUIRED) {
                settingsIconTapCount = 0
                openSettings()
            } else {
                // Provide visual and haptic feedback with counter
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

                // Show progress: "Tap 1/3", "Tap 2/3"
                val remaining = SETTINGS_TAP_COUNT_REQUIRED - settingsIconTapCount
                Toast.makeText(
                    this,
                    resources.getQuantityString(R.plurals.taps_to_settings, remaining, remaining),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        // Button listeners are now handled by the adapter
    }

    private fun toggleEditMode() {
        isEditMode = !isEditMode

        if (isEditMode) {
            Toast.makeText(this, getString(R.string.edit_mode_activated), Toast.LENGTH_LONG).show()
            btnExitEditMode.visibility = View.VISIBLE
            fabAddButton.visibility = View.VISIBLE
        } else {
            Toast.makeText(this, getString(R.string.use_mode_activated), Toast.LENGTH_SHORT).show()
            btnExitEditMode.visibility = View.GONE
            fabAddButton.visibility = View.GONE
        }

        // Update pager adapter to reflect edit mode changes
        pagerAdapter.setEditMode(isEditMode)
    }

    private fun Float.dpToPx(): Float {
        return this * resources.displayMetrics.density
    }

    private fun openConfigureDialog(buttonId: Int) {
        configureLauncher.launch(
            Intent(this, ConfigureButtonActivity::class.java).putExtra(ConfigureButtonActivity.EXTRA_BUTTON_ID, buttonId)
        )
    }

    private fun updatePageIndicator() {
        val count = pagerAdapter.itemCount
        pageIndicator.isVisible = count > 1
        if (pageIndicator.childCount != count) {
            pageIndicator.removeAllViews()
            repeat(count) { page ->
                // 56x48dp touch target around a small dot
                pageIndicator.addView(FrameLayout(this).apply {
                    contentDescription = getString(R.string.page_n, page + 1, count)
                    setOnClickListener { viewPager.currentItem = page }
                    addView(View(this@MainActivity), FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 48f.dpToPx().toInt()))
            }
        }
        val dp = resources.displayMetrics.density
        for (page in 0 until count) {
            val wrapper = pageIndicator.getChildAt(page) as FrameLayout
            val current = page == viewPager.currentItem
            wrapper.layoutParams.height = ((if (current) 72 else 44) * dp).toInt()
            wrapper.getChildAt(0).apply {
                setBackgroundResource(if (current) R.drawable.page_dot_active else R.drawable.page_dot)
                layoutParams.width = (20 * dp).toInt()
                layoutParams.height = ((if (current) 56 else 20) * dp).toInt()
            }
        }
        pageIndicator.requestLayout()
    }

    private fun loadButtonConfigurations(focusButtonId: Int? = null) {
        lifecycleScope.launch {
            try {
                // Check if default buttons need to be created or recreated (language change)
                if (DefaultButtonsHelper.shouldRecreateDefaultButtons(this@MainActivity)) {
                    DefaultButtonsHelper.createDefaultButtons(this@MainActivity, storage)
                }

                // Load all button configurations from storage
                val configs = storage.getAllButtonConfigs()
                buttonConfigs = configs

                // Update pager adapter with new data
                pagerAdapter.updateData(configs)
                val focus = configs.indexOfFirst { it.buttonId == focusButtonId }
                if (focus >= 0) viewPager.setCurrentItem(focus / ButtonPageAdapter.buttonsPerPage(resources), true)
                updatePageIndicator()

                // Pre-load audio for instant playback
                configs.forEach { config ->
                    if (config.audioPath.isNotEmpty() && File(config.audioPath).exists()) {
                        audioPlayer.preloadAudio(config.audioPath)
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, getString(R.string.loading_configs_error, e.message), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun playButtonSound(buttonId: Int) {
        val config = buttonConfigs.firstOrNull { it.buttonId == buttonId }

        if (BuildConfig.DEBUG) {
            android.util.Log.d("MainActivity", "playButtonSound called for button $buttonId")
        }

        if (config == null) {
            Toast.makeText(this, getString(R.string.configure_first), Toast.LENGTH_LONG).show()
            return
        }

        val audioFile = File(config.audioPath)
        if (config.audioPath.isEmpty() || !audioFile.exists()) {
            Toast.makeText(this, getString(R.string.configure_first), Toast.LENGTH_SHORT).show()
            return
        }
        audioPlayer.playAudio(audioFile.absolutePath)
    }

    private fun openSettings() {
        settingsLauncher.launch(Intent(this, SettingsActivity::class.java))
    }

    /**
     * Get the next available button ID
     */
    private fun getNextButtonId(): Int {
        val usedIds = buttonConfigs.map { it.buttonId }.toSet()
        for (id in 1..MAX_BUTTONS) {
            if (id !in usedIds) {
                return id
            }
        }
        return -1 // No available ID
    }

    /**
     * Get color for a button based on its ID
     */
    /**
     * Handle add button click
     */
    private fun onAddButtonClick() {
        // Check if max buttons reached
        if (buttonConfigs.size >= MAX_BUTTONS) {
            Toast.makeText(this, getString(R.string.max_buttons_reached), Toast.LENGTH_LONG).show()
            return
        }

        // Get next available button ID
        val nextId = getNextButtonId()
        if (nextId == -1) {
            Toast.makeText(this, getString(R.string.max_buttons_reached), Toast.LENGTH_LONG).show()
            return
        }

        // Open configure dialog for the new button
        openConfigureDialog(nextId)
    }

    /**
     * Handle delete button click
     */
    private fun onDeleteButtonClick(config: ButtonConfig) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_button))
            .setMessage(getString(R.string.delete_confirmation))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                deleteButton(config.buttonId)
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    /**
     * Delete a button configuration
     */
    private fun deleteButton(buttonId: Int) {
        lifecycleScope.launch {
            try {
                // Delete the media the config points to (timestamped files), then the config itself
                buttonConfigs.firstOrNull { it.buttonId == buttonId }?.let { config ->
                    listOf(config.imagePath, config.audioPath).filter { it.isNotEmpty() }.forEach { File(it).delete() }
                }
                storage.deleteButtonConfig(buttonId)

                // Reload configurations to update UI
                loadButtonConfigurations()

                Toast.makeText(this@MainActivity, getString(R.string.button_deleted), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, getString(R.string.delete_error, e.message), Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::audioPlayer.isInitialized) {
            audioPlayer.stopAudio()
            audioPlayer.releaseCache()
        }
    }
}
