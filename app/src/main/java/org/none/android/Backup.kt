package org.none.android

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Exports/imports everything under filesDir (button_configs.json, images, audio) as a .zip.
 * Configs store absolute paths, so the exporting filesDir is saved in BASE_ENTRY and rewritten on import.
 */
object Backup {
    private const val BASE_ENTRY = "none-backup-base.txt"
    private const val CONFIG_FILE = "button_configs.json"

    // Only None's own data; filesDir also holds files written by libraries (e.g. profileinstaller).
    private fun dataFiles(root: File) = listOf(File(root, CONFIG_FILE), File(root, "images"), File(root, "audio"))

    fun export(context: Context, uri: Uri) {
        val root = context.filesDir
        val out = context.contentResolver.openOutputStream(uri) ?: throw IOException("Cannot open $uri")
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(BASE_ENTRY))
            zip.write(root.absolutePath.toByteArray())
            zip.closeEntry()
            dataFiles(root).flatMap { it.walkTopDown().filter(File::isFile) }.forEach { file ->
                zip.putNextEntry(ZipEntry(file.relativeTo(root).path))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun import(context: Context, uri: Uri) {
        val root = context.filesDir
        // Unzip into a staging dir first so a broken file never wipes the current data.
        val staging = File(context.cacheDir, "import").apply { deleteRecursively(); mkdirs() }
        var oldBase: String? = null
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
        ZipInputStream(input).use { zip ->
            generateSequence { zip.nextEntry }.filterNot { it.isDirectory }.forEach { entry ->
                if (entry.name == BASE_ENTRY) {
                    oldBase = zip.readBytes().decodeToString()
                    return@forEach
                }
                val target = File(staging, entry.name)
                if (!target.canonicalPath.startsWith(staging.canonicalPath + File.separator)) {
                    throw IOException("Invalid entry ${entry.name}")
                }
                target.parentFile?.mkdirs()
                target.outputStream().use { zip.copyTo(it) }
            }
        }
        val base = oldBase ?: throw IOException("Not a None backup")
        if (!File(staging, CONFIG_FILE).exists()) throw IOException("Backup has no $CONFIG_FILE")

        dataFiles(root).forEach { it.deleteRecursively() }
        staging.copyRecursively(root, overwrite = true)
        staging.deleteRecursively()

        val config = File(root, CONFIG_FILE)
        config.writeText(config.readText().replace(base, root.absolutePath))
        // Keep the imported buttons from being replaced by the default set.
        DefaultButtonsHelper.markDefaultButtonsCreated(context)
    }
}
