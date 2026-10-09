package org.none.android

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.button.MaterialButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: SettingsAdapter
    private lateinit var btnClose: MaterialButton

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let { runBackup(R.string.export_done) { Backup.export(this, it) } } }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            runBackup(R.string.import_done) {
                Backup.import(this, it)
                setResult(RESULT_OK)
            }
        }
    }

    companion object {
        const val EXTRA_TOGGLE_EDIT_MODE = "toggle_edit_mode"
        const val RESULT_TOGGLE_EDIT = 200
        const val RESULT_LANGUAGE_CHANGED = 201
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.applyLanguage(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        fitSystemBars()

        initializeViews()
    }

    private fun initializeViews() {
        recyclerView = findViewById(R.id.settingsRecyclerView) ?: throw IllegalStateException("RecyclerView not found")
        btnClose = findViewById(R.id.btnClose) ?: throw IllegalStateException("Close button not found")

        recyclerView.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)

        adapter = SettingsAdapter()
        recyclerView.adapter = adapter

        btnClose.setOnClickListener {
            finish()
        }
    }

    private fun runBackup(doneMessage: Int, action: () -> Unit) {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                Toast.makeText(this@SettingsActivity, getString(doneMessage), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@SettingsActivity, getString(R.string.backup_error, e.message), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun confirmImport() {
        AlertDialog.Builder(this)
            .setMessage(R.string.import_confirm)
            .setPositiveButton(R.string.import_data) { _, _ -> importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showLanguageDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_language_selection, null)
        val recyclerView = dialogView.findViewById<RecyclerView>(R.id.languagesRecyclerView)

        // Configure grid layout (2 columns for dialog)
        recyclerView.layoutManager = GridLayoutManager(this, 2)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        // Apply rounded corners to dialog
        dialog.window?.setBackgroundDrawableResource(R.drawable.dialog_rounded_background)

        // Create adapter for language selection
        val languageAdapter = LanguageDialogAdapter { selectedLanguage ->
            LocaleHelper.saveLanguage(this, selectedLanguage)
            dialog.dismiss()

            // Recreate Settings activity to reload with new language
            recreate()
        }

        recyclerView.adapter = languageAdapter
        dialog.show()
    }

    // Data class for language items
    data class LanguageItem(val code: String, val nameResId: Int, val flagCode: String)

    // Adapter for language selection dialog
    inner class LanguageDialogAdapter(
        private val onLanguageSelected: (String) -> Unit
    ) : RecyclerView.Adapter<LanguageDialogAdapter.LanguageViewHolder>() {

        private val languages = listOf(
            LanguageItem("en", R.string.lang_en, "EN"),
            LanguageItem("es", R.string.lang_es, "ES"),
            LanguageItem("fr", R.string.lang_fr, "FR"),
            LanguageItem("pt", R.string.lang_pt, "PT"),
            LanguageItem("de", R.string.lang_de, "DE")
        )

        private val currentLanguage = LocaleHelper.getSavedLanguage(this@SettingsActivity)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LanguageViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_language_card_dialog, parent, false)
            return LanguageViewHolder(view)
        }

        override fun onBindViewHolder(holder: LanguageViewHolder, position: Int) {
            holder.bind(languages[position])
        }

        override fun getItemCount(): Int = languages.size

        inner class LanguageViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val card: MaterialCardView = itemView.findViewById(R.id.languageCard)
            private val imgFlag: android.widget.ImageView = itemView.findViewById(R.id.imgFlag)
            private val tvLanguageName: TextView = itemView.findViewById(R.id.tvLanguageName)

            fun bind(language: LanguageItem) {
                tvLanguageName.text = getString(language.nameResId)

                // Load flag image from assets
                Images.loadAsset(itemView.context, "images/flags/${language.flagCode}.png", imgFlag)

                // Highlight if this is the current language
                if (currentLanguage == language.code) {
                    card.setCardBackgroundColor(getColor(R.color.sprout))
                    card.strokeColor = getColor(R.color.calm)
                } else {
                    card.setCardBackgroundColor(getColor(R.color.card))
                    card.strokeColor = getColor(R.color.ink)
                }

                card.setOnClickListener {
                    onLanguageSelected(language.code)
                }
            }
        }
    }

    // RecyclerView Adapter
    inner class SettingsAdapter : RecyclerView.Adapter<SettingsAdapter.SettingViewHolder>() {

        private val items = listOf("edit_mode", "backup", "language")

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SettingViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_settings_card, parent, false)
            return SettingViewHolder(view)
        }

        override fun onBindViewHolder(holder: SettingViewHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class SettingViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val tvEmoji: TextView = itemView.findViewById(R.id.tvEmoji)
            private val tvTitle: TextView = itemView.findViewById(R.id.tvTitle)
            private val contentContainer: ViewGroup = itemView.findViewById(R.id.cardSpecificContent)

            fun bind(itemType: String) {
                contentContainer.removeAllViews()

                when (itemType) {
                    "edit_mode" -> setupEditModeCard()
                    "backup" -> setupBackupCard()
                    "language" -> setupLanguageCard()
                }
            }

            private fun setupEditModeCard() {
                tvEmoji.text = "✎"
                tvTitle.text = getString(R.string.edit_mode_section)
                contentContainer.addView(pill(getString(R.string.activate_edit_mode), filled = true) {
                    setResult(RESULT_TOGGLE_EDIT, Intent().putExtra(EXTRA_TOGGLE_EDIT_MODE, true))
                    finish()
                })
            }

            private fun setupBackupCard() {
                tvEmoji.text = "⇅"
                tvTitle.text = getString(R.string.backup_section_title)
                contentContainer.addView(pill(getString(R.string.export_data), filled = true) {
                    exportLauncher.launch("none-backup.zip")
                })
                contentContainer.addView(pill(getString(R.string.import_data)) { confirmImport() })
            }

            private fun setupLanguageCard() {
                tvEmoji.text = "◉"
                tvTitle.text = getString(R.string.language_section_title)
                val current = LocaleHelper.getSavedLanguage(itemView.context)
                contentContainer.addView(pill(LocaleHelper.getLanguageDisplayNameWithFlag(itemView.context, current)) {
                    showLanguageDialog()
                })
            }

            /** Shusher's chunky pill: green when it's the card's main action, white otherwise. */
            private fun pill(label: String, filled: Boolean = false, onClick: () -> Unit) = MaterialButton(
                itemView.context, null,
                if (filled) com.google.android.material.R.attr.materialButtonStyle
                else com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = label
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = (12 * resources.displayMetrics.density).toInt() }
                setOnClickListener { onClick() }
            }
        }
    }
}
