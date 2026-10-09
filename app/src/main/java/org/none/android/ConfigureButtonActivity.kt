package org.none.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import androidx.core.graphics.toColorInt
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import org.none.android.BuildConfig
import org.none.android.models.ButtonConfig
import org.none.android.audio.AudioPlayer
import org.none.android.audio.AudioRecorder
import org.none.android.audio.AndroidAudioPlayer
import org.none.android.audio.AndroidAudioRecorder
import org.none.android.storage.FileProvider as StorageFiles
import org.none.android.storage.ILocalStorage
import org.none.android.storage.LocalStorageImpl
import org.none.android.utils.toPlatformFile
import org.none.android.utils.toFile
import org.none.android.constants.ValidationConstants
import kotlinx.coroutines.launch
import java.io.File

class ConfigureButtonActivity : AppCompatActivity() {

    private lateinit var imagePreview: ImageView
    private lateinit var previewLabel: TextView
    private lateinit var etButtonLabel: EditText
    private lateinit var btnRecordAudio: Button
    private lateinit var btnStopRecording: Button
    private lateinit var btnPlayAudio: Button
    private lateinit var btnTakePhoto: Button
    private lateinit var btnSelectImage: Button
    private lateinit var btnSave: Button
    private lateinit var btnCancel: Button
    private lateinit var uploadingLayout: LinearLayout

    private lateinit var audioRecorder: AudioRecorder
    private lateinit var audioPlayer: AudioPlayer
    private lateinit var storage: ILocalStorage

    private var buttonId: Int = 0
    private var currentAudioFile: File? = null
    private var currentImageFile: File? = null
    private var currentPhotoUri: Uri? = null
    private var existing: ButtonConfig? = null // the saved config when editing a button, null for a new one

    companion object {
        const val EXTRA_BUTTON_ID = "button_id"
        const val RESULT_CONFIGURED = 100

        // Soft pastels, as in Shusher and on the website, so the pictures stand out.
        // The first six match the default buttons (DefaultButtonsHelper).
        private val PASTELS = listOf(
            "#D3ECFA", "#E3F5CF", "#E8E4F0", "#E9F1DC", "#FCE3D6", "#DCE8F4",
            "#FFD6E0", "#FFE9A8", "#CDEFD9", "#FFE3C2", "#F3D9F2", "#D9E4F5"
        )

        private fun colorFor(buttonId: Int) = PASTELS[(buttonId - 1).mod(PASTELS.size)]
    }

    /**
     * Validate button label input
     */
    private fun validateLabel(label: String): ValidationResult {
        return when {
            label.isBlank() -> ValidationResult.Error(getString(R.string.enter_label))
            label.length > ValidationConstants.Label.MAX_LENGTH -> ValidationResult.Error(getString(R.string.label_too_long, ValidationConstants.Label.MAX_LENGTH))
            label.length < ValidationConstants.Label.MIN_LENGTH -> ValidationResult.Error(getString(R.string.label_too_short))
            else -> ValidationResult.Success
        }
    }

    /**
     * Validate image file
     */
    private fun validateImageFile(file: File?): ValidationResult {
        return when {
            file == null -> ValidationResult.Error(getString(R.string.select_image_prompt))
            !file.exists() -> ValidationResult.Error(getString(R.string.image_file_not_exist))
            file.length() == 0L -> ValidationResult.Error(getString(R.string.image_file_empty))
            file.length() > ValidationConstants.Image.MAX_SIZE_BYTES -> ValidationResult.Error(getString(R.string.file_too_large, ValidationConstants.Image.MAX_SIZE_BYTES / 1024 / 1024))
            else -> ValidationResult.Success
        }
    }

    /**
     * Validate audio file
     */
    private fun validateAudioFile(file: File?): ValidationResult {
        return when {
            file == null -> ValidationResult.Error(getString(R.string.record_sound_prompt))
            !file.exists() -> ValidationResult.Error(getString(R.string.audio_file_not_exist))
            file.length() < ValidationConstants.Audio.MIN_DURATION_MS -> ValidationResult.Error(getString(R.string.audio_file_empty_rerecord))
            file.length() > ValidationConstants.Audio.MAX_SIZE_BYTES -> ValidationResult.Error(getString(R.string.file_too_large, ValidationConstants.Audio.MAX_SIZE_BYTES / 1024 / 1024))
            else -> ValidationResult.Success
        }
    }

    /**
     * Validation result sealed class
     */
    private sealed class ValidationResult {
        object Success : ValidationResult()
        data class Error(val message: String) : ValidationResult()
    }

    // Activity Result Launchers
    private val recordPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startRecording()
        } else {
            Toast.makeText(this, getString(R.string.audio_permission_needed), Toast.LENGTH_SHORT).show()
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && currentPhotoUri != null) {
            currentImageFile?.let {
                Images.normalize(it)
                showImage(it)
            }
            // currentImageFile ya fue asignado en takePhoto(), no necesitamos reasignarlo
            if (BuildConfig.DEBUG) {
                Log.d("ConfigureButton", "Foto tomada exitosamente")
            }

        } else {
            if (BuildConfig.DEBUG) {
                Log.w("ConfigureButton", "Error al tomar foto o cancelado")
            }
            currentImageFile = null
            currentPhotoUri = null
        }
    }

    private val selectImageLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            copyImageToLocal(it)
            currentImageFile?.let { file -> showImage(file) }

        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.applyLanguage(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.dialog_configure_button)
        fitSystemBars()

        buttonId = intent.getIntExtra(EXTRA_BUTTON_ID, 0)

        initializeViews()
        initializeServices()
        setupListeners()
        loadExisting()
    }

    /** Shows [file] in the preview like the board does: example drawings whole, photos filling the tile. */
    private fun showImage(file: File) {
        val isExample = !file.name.contains(Regex("_\\d{13,}"))
        imagePreview.scaleType = if (isExample) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        val pad = if (isExample) (16 * resources.displayMetrics.density).toInt() else 0
        imagePreview.setPadding(pad, pad, pad, pad)
        imagePreview.setImageBitmap(Images.decode(file))
    }

    /** Fills the screen with the button's saved label, picture, sound and color, so editing starts from them. */
    private fun loadExisting() {
        lifecycleScope.launch {
            val config = storage.getButtonConfig(buttonId)
            existing = config
            findViewById<View>(R.id.previewCardContent).background.mutate()
                .setTint((config?.backgroundColor ?: colorFor(buttonId)).toColorInt())
            if (config == null) return@launch
            etButtonLabel.setText(config.label)
            File(config.imagePath).takeIf { config.imagePath.isNotEmpty() && it.exists() }?.let {
                currentImageFile = it
                showImage(it)
            }
            File(config.audioPath).takeIf { config.audioPath.isNotEmpty() && it.exists() }?.let {
                currentAudioFile = it
                btnPlayAudio.visibility = View.VISIBLE
                btnPlayAudio.isEnabled = true
            }
        }
    }

    private fun initializeViews() {
        imagePreview = findViewById(R.id.imagePreview)
        previewLabel = findViewById(R.id.previewLabel)
        etButtonLabel = findViewById(R.id.etButtonLabel)
        btnRecordAudio = findViewById(R.id.btnRecordAudio)
        btnStopRecording = findViewById(R.id.btnStopRecording)
        btnPlayAudio = findViewById(R.id.btnPlayAudio)
        btnTakePhoto = findViewById(R.id.btnTakePhoto)
        btnSelectImage = findViewById(R.id.btnSelectImage)
        btnSave = findViewById(R.id.btnSave)
        btnCancel = findViewById(R.id.btnCancel)
        uploadingLayout = findViewById(R.id.uploadingLayout)

        // Initially hide play button (only show after recording)
        btnPlayAudio.visibility = View.GONE
    }

    private fun initializeServices() {
        audioRecorder = AndroidAudioRecorder(this)
        audioPlayer = AndroidAudioPlayer(this)
        storage = LocalStorageImpl(this, StorageFiles(this))
    }

    private fun setupListeners() {
        btnTakePhoto.setOnClickListener {
            takePhoto()
        }

        btnSelectImage.setOnClickListener {
            selectImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        btnRecordAudio.setOnClickListener {
            startRecording()
        }

        btnStopRecording.setOnClickListener {
            stopRecording()
        }

        btnPlayAudio.setOnClickListener {
            playAudio()
        }

        btnSave.setOnClickListener {
            saveConfiguration()
        }

        btnCancel.setOnClickListener {
            finish()
        }

        // Update preview label in real-time as user types
        etButtonLabel.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                previewLabel.text = s?.toString().orEmpty()
            }

            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun takePhoto() {
        val photoFile = File(filesDir, "images").apply {
            if (!exists()) mkdirs()
        }
        val imageFile = File(photoFile, "button_${buttonId}_${System.currentTimeMillis()}.jpg")

        currentPhotoUri = FileProvider.getUriForFile(
            this,
            "${applicationContext.packageName}.fileprovider",
            imageFile
        )
        currentImageFile = imageFile
        currentPhotoUri?.let { uri ->
            takePictureLauncher.launch(uri)
        }
    }

    private fun copyImageToLocal(uri: Uri) {
        try {
            val imageDir = File(filesDir, "images")
            if (!imageDir.exists()) {
                imageDir.mkdirs()
            }

            val imageFile = File(imageDir, "button_${buttonId}_${System.currentTimeMillis()}.jpg")
            contentResolver.openInputStream(uri)?.use { input ->
                imageFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            Images.normalize(imageFile)
            currentImageFile = imageFile
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.error_copying_image, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun startRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        val audioFile = audioRecorder.startRecording(buttonId)?.toFile()
        if (audioFile != null) {
            currentAudioFile = audioFile
            btnRecordAudio.visibility = View.GONE
            btnStopRecording.visibility = View.VISIBLE
            Toast.makeText(this, getString(R.string.recording_started), Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, getString(R.string.error_starting_recording), Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopRecording() {
        val audioFile = audioRecorder.stopRecording()?.toFile()
        if (audioFile != null && audioFile.exists()) {
            lifecycleScope.launch {
                try {
                    val trimmedFile = audioRecorder.trimSilence(audioFile.toPlatformFile())?.toFile()

                    runOnUiThread {
                        if (trimmedFile != null && trimmedFile.exists()) {
                            currentAudioFile = trimmedFile
                            btnRecordAudio.visibility = View.VISIBLE
                            btnStopRecording.visibility = View.GONE
                            btnPlayAudio.visibility = View.VISIBLE
                            btnPlayAudio.isEnabled = true
                            Toast.makeText(this@ConfigureButtonActivity, getString(R.string.recording_completed), Toast.LENGTH_SHORT).show()

                        } else {
                            Toast.makeText(this@ConfigureButtonActivity, getString(R.string.error_stopping_recording), Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (e: Exception) {
                    if (BuildConfig.DEBUG) {
                        Log.e("ConfigureButton", "Error trimming audio", e)
                    }
                    runOnUiThread {
                        // If trimming fails, keep the original file
                        currentAudioFile = audioFile
                        btnRecordAudio.visibility = View.VISIBLE
                        btnStopRecording.visibility = View.GONE
                        btnPlayAudio.visibility = View.VISIBLE
                        btnPlayAudio.isEnabled = true
                        Toast.makeText(this@ConfigureButtonActivity, getString(R.string.recording_completed), Toast.LENGTH_SHORT).show()

                    }
                }
            }
        } else {
            Toast.makeText(this, getString(R.string.error_stopping_recording), Toast.LENGTH_SHORT).show()
        }
    }

    private fun playAudio() {
        currentAudioFile?.let { audioFile ->
            if (!audioFile.exists()) {
                Toast.makeText(this, getString(R.string.audio_file_not_exist), Toast.LENGTH_SHORT).show()
                return
            }

            if (audioFile.length() == 0L) {
                Toast.makeText(this, getString(R.string.audio_file_empty), Toast.LENGTH_SHORT).show()
                return
            }

            audioPlayer.playAudio(
                audioPath = audioFile.absolutePath,
                onComplete = {
                    runOnUiThread {
                        Toast.makeText(this, getString(R.string.playback_completed), Toast.LENGTH_SHORT).show()
                    }
                },
                onError = { error ->
                    runOnUiThread {
                        Toast.makeText(this, getString(R.string.error_playing_audio, error), Toast.LENGTH_LONG).show()
                    }
                }
            )
        } ?: run {
            Toast.makeText(this, getString(R.string.no_audio), Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveConfiguration() {
        val label = etButtonLabel.text.toString().trim()

        // Validate label
        when (val result = validateLabel(label)) {
            is ValidationResult.Error -> {
                Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
                return
            }
            ValidationResult.Success -> {}
        }

        // Validate image
        when (val result = validateImageFile(currentImageFile)) {
            is ValidationResult.Error -> {
                Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
                return
            }
            ValidationResult.Success -> {}
        }

        // Validate audio
        when (val result = validateAudioFile(currentAudioFile)) {
            is ValidationResult.Error -> {
                Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
                // Reset audio state if file is invalid
                if (currentAudioFile?.exists() == true && currentAudioFile?.length() == 0L) {
                    currentAudioFile = null
                    btnPlayAudio.visibility = View.GONE
                    btnPlayAudio.isEnabled = false
                }
                return
            }
            ValidationResult.Success -> {}
        }

        // Show confirmation dialog with preview
        showConfirmationDialog(label)
    }

    /**
     * Show confirmation dialog with preview before saving
     */
    private fun showConfirmationDialog(label: String) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_confirm_button_config, null)
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(dialogView)
            .setCancelable(true)
            .create()

        // Set up preview elements
        val tvPreviewLabel = dialogView.findViewById<android.widget.TextView>(R.id.tvPreviewLabel)
        val imgPreview = dialogView.findViewById<android.widget.ImageView>(R.id.imgPreview)
        val btnPreviewAudio = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnPreviewAudio)
        val btnEditMore = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnEditMore)
        val btnConfirm = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnConfirm)

        // Load preview data
        tvPreviewLabel.text = label

        currentImageFile?.let { imageFile ->
            imgPreview.setImageBitmap(Images.decode(imageFile))
        }

        // Audio preview button
        btnPreviewAudio.setOnClickListener {
            currentAudioFile?.let { audioFile ->
                audioPlayer.playAudio(audioFile.absolutePath)
            }
        }

        // Edit more button - dismiss dialog and return to editing
        btnEditMore.setOnClickListener {
            dialog.dismiss()
        }

        // Confirm button - proceed with save
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            performSave(label)
        }

        dialog.show()
    }

    /**
     * Perform the actual save operation after confirmation
     */
    private fun performSave(label: String) {
        // Mostrar indicador de carga
        uploadingLayout.visibility = View.VISIBLE
        btnSave.isEnabled = false

        lifecycleScope.launch {
            try {
                if (BuildConfig.DEBUG) {
                    Log.d("ConfigureButton", "Starting save operation for button $buttonId")
                }

                // Crear configuración del botón
                // Editing keeps the button's color; a new button gets the next pastel.
                val config = (existing ?: ButtonConfig(buttonId = buttonId, backgroundColor = colorFor(buttonId))).copy(
                    label = label,
                    imagePath = currentImageFile?.absolutePath ?: "",
                    audioPath = currentAudioFile?.absolutePath ?: ""
                )

                // Drop media files the previous config used and the new one no longer does
                storage.getButtonConfig(buttonId)?.let { old ->
                    listOf(old.imagePath, old.audioPath)
                        .filter { it.isNotEmpty() && it != config.imagePath && it != config.audioPath }
                        .forEach { File(it).delete() }
                }
                storage.saveButtonConfig(config)

                if (BuildConfig.DEBUG) {
                    Log.d("ConfigureButton", "Configuration saved successfully")
                }

                runOnUiThread {
                    Toast.makeText(this@ConfigureButtonActivity, getString(R.string.config_saved), Toast.LENGTH_SHORT).show()


                    setResult(RESULT_CONFIGURED, Intent().putExtra(EXTRA_BUTTON_ID, buttonId))
                    finish()
                }
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.e("ConfigureButton", "Error saving configuration", e)
                }
                runOnUiThread {
                    uploadingLayout.visibility = View.GONE
                    btnSave.isEnabled = true
                    Toast.makeText(this@ConfigureButtonActivity, getString(R.string.save_error, e.message), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        audioPlayer.stopAudio()
        if (audioRecorder.isRecording()) {
            audioRecorder.cancelRecording()
        }
    }
}
