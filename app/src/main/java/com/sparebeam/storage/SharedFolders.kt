package com.sparebeam.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.security.MessageDigest
import java.util.Base64

object SharedFolders {
    private const val PREFS = "shared_folders"
    private const val KEY = "uris"
    fun list(context: Context): List<Uri> = context.getSharedPreferences(PREFS, 0).getStringSet(KEY, emptySet()).orEmpty().sorted().mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
    // Derived from the persisted grant so links remain stable when other roots are added or removed.
    internal fun linkId(uri: Uri): String = Base64.getUrlEncoder().withoutPadding().encodeToString(
        MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray(Charsets.UTF_8))
    )

    internal fun findByLinkId(context: Context, id: String): Uri? =
        list(context).firstOrNull { linkId(it) == id }

    fun add(context: Context, uri: Uri) {
        val prefs = context.getSharedPreferences(PREFS, 0)
        prefs.edit().putStringSet(KEY, prefs.getStringSet(KEY, emptySet()).orEmpty().toMutableSet().apply { add(uri.toString()) }).apply()
        LibraryRevision.changed()
    }
    fun remove(context: Context, uri: Uri) {
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val prefs = context.getSharedPreferences(PREFS, 0)
        prefs.edit().putStringSet(KEY, prefs.getStringSet(KEY, emptySet()).orEmpty().toMutableSet().apply { remove(uri.toString()) }).apply()
        LibraryRevision.changed()
    }
    fun displayName(context: Context, uri: Uri): String = runCatching { DocumentsContract.getTreeDocumentId(uri).substringAfterLast(':').ifBlank { "Shared folder" } }.getOrDefault("Shared folder")
}
