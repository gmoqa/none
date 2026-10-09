package org.none.android

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/** Launcher entry: routes to language selection on first launch, otherwise to the board. */
class LauncherActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val next = if (LanguageSelectionActivity.isFirstLaunch(this)) LanguageSelectionActivity::class.java else MainActivity::class.java
        startActivity(Intent(this, next))
        finish()
    }
}
