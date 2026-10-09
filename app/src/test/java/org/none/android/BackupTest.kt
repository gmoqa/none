package org.none.android

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val root get() = context.filesDir

    @Test
    fun `export then import restores files and rewrites paths`() {
        File(root, "images").mkdirs()
        File(root, "images/button_1.jpg").writeText("img")
        File(root, "button_configs.json").writeText("""[{"imagePath":"/old/files/images/button_1.jpg"}]""")
        val zip = File(context.cacheDir, "b.zip")
        Backup.export(context, Uri.fromFile(zip))

        // Simulate a backup made on another install whose filesDir was /old/files.
        val moved = File(context.cacheDir, "moved.zip")
        ZipOutputStream(moved.outputStream()).use { out ->
            java.util.zip.ZipFile(zip).use { src ->
                src.entries().asSequence().forEach { e ->
                    out.putNextEntry(ZipEntry(e.name))
                    out.write(if (e.name == "none-backup-base.txt") "/old/files".toByteArray() else src.getInputStream(e).readBytes())
                    out.closeEntry()
                }
            }
        }
        root.listFiles()?.forEach { it.deleteRecursively() }
        File(root, "images").mkdirs()
        File(root, "images/stale.jpg").writeText("x")
        File(root, "library-file").writeText("keep")

        Backup.import(context, Uri.fromFile(moved))

        assertThat(File(root, "images/button_1.jpg").readText()).isEqualTo("img")
        assertThat(File(root, "images/stale.jpg").exists()).isFalse()
        assertThat(File(root, "library-file").readText()).isEqualTo("keep")
        assertThat(File(root, "button_configs.json").readText()).contains("${root.absolutePath}/images/button_1.jpg")
    }

    @Test
    fun `import rejects entries escaping filesDir and keeps current data`() {
        File(root, "button_configs.json").writeText("keep")
        val evil = File(context.cacheDir, "evil.zip")
        ZipOutputStream(evil.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("none-backup-base.txt")); out.write("/x".toByteArray()); out.closeEntry()
            out.putNextEntry(ZipEntry("../../evil.txt")); out.write("x".toByteArray()); out.closeEntry()
        }

        assertThrows(IOException::class.java) { Backup.import(context, Uri.fromFile(evil)) }
        assertThat(File(root, "button_configs.json").readText()).isEqualTo("keep")
    }
}
