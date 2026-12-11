package com.goodwy.gallery.helpers

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.goodwy.commons.extensions.getParentPath
import com.goodwy.commons.extensions.internalStoragePath
import com.goodwy.commons.helpers.EXTERNAL_STORAGE_PROVIDER_AUTHORITY
import com.goodwy.commons.models.FileDirItem

/**
 * A persistently granted SAF document tree that points to a directory under
 * Android/data or Android/obb.
 *
 * [treeUriString] is the exact tree Uri granted by the system.
 * [rootPath] is the filesystem path that tree represents, e.g.
 *   /storage/emulated/0/Android/data/com.example.app/files
 *
 * On Android 11+ the system does not allow granting the Android/data root
 * itself; only concrete app subdirectories can be granted. So this helper
 * works with whatever subtree the user actually selected instead of assuming
 * the tree root is Android/data (which is what the commons helpers wrongly do).
 */
data class AndroidDataTreeGrant(val treeUriString: String, val rootPath: String)

/**
 * Read all persisted URI permissions from the system and keep the ones that
 * point to Android/data or Android/obb. We rely on the OS-managed grant list
 * so no extra app-side persistence is required and multiple granted app
 * directories are supported at the same time.
 */
fun Context.getAndroidDataTreeGrants(): List<AndroidDataTreeGrant> {
    val basePath = internalStoragePath.trimEnd('/')
    return contentResolver.persistedUriPermissions
        .filter { it.isReadPermission }
        .mapNotNull { permission ->
            val uri = permission.uri
            if (uri.authority != EXTERNAL_STORAGE_PROVIDER_AUTHORITY) return@mapNotNull null

            val treeDocumentId = try {
                DocumentsContract.getTreeDocumentId(uri)
            } catch (_: Exception) {
                return@mapNotNull null
            }

            val marker = when {
                treeDocumentId.contains(":Android/data", true) -> ":Android/data"
                treeDocumentId.contains(":Android/obb", true) -> ":Android/obb"
                else -> return@mapNotNull null
            }

            // Keep the path from the storage root, e.g. "Android/data/com.app/files".
            val colonIndex = treeDocumentId.indexOf(':')
            if (colonIndex < 0) return@mapNotNull null
            val markerIndex = treeDocumentId.indexOf(marker, colonIndex, true)
            if (markerIndex < 0) return@mapNotNull null

            // getTreeDocumentId already returns a decoded id, e.g.
            // "primary:Android/data/com.xunlei.../ThunderDownload".
            val relativePath = treeDocumentId.substring(colonIndex + 1)

            // The granted Uri is the primary/internal storage in the common case,
            // so its filesystem path starts at the internal storage base.
            AndroidDataTreeGrant(uri.toString(), "$basePath/$relativePath")
        }
}

/** Find the most specific granted tree that covers [path]. */
fun Context.getAndroidDataTreeGrantForPath(path: String): AndroidDataTreeGrant? {
    val normalized = path.trimEnd('/')
    return getAndroidDataTreeGrants()
        .filter { grant ->
            val root = grant.rootPath.trimEnd('/')
            normalized.equals(root, true) || normalized.startsWith("$root/", true)
        }
        .maxByOrNull { it.rootPath.length }
}

/** Whether [path] is under a currently granted Android/data or Android/obb tree. */
fun Context.hasAndroidDataTreeAccess(path: String): Boolean =
    getAndroidDataTreeGrantForPath(path) != null

/**
 * Resolve [path] to a DocumentFile by walking down from the granted tree root.
 * DocumentFile.findFile is used so the provider handles document ids correctly
 * even when the granted root is a deep subdirectory.
 */
fun Context.getAndroidDataDocument(path: String): DocumentFile? {
    val grant = getAndroidDataTreeGrantForPath(path) ?: return null
    val treeUri = try {
        Uri.parse(grant.treeUriString)
    } catch (_: Exception) {
        return null
    }

    var document = try {
        DocumentFile.fromTreeUri(this, treeUri)
    } catch (_: Exception) {
        null
    } ?: return null

    val root = grant.rootPath.trimEnd('/')
    val normalized = path.trimEnd('/')
    if (normalized.equals(root, true)) {
        return document
    }

    val relative = normalized.removePrefix(root).trim('/')
    for (segment in relative.split('/').filter { it.isNotEmpty() }) {
        document = try {
            document.findFile(segment)
        } catch (_: Exception) {
            null
        } ?: return null
    }
    return document
}

/** Content Uri for [path] that can be opened with ContentResolver, or null when not granted. */
fun Context.getAndroidDataUri(path: String): Uri? =
    try {
        // Build the document Uri directly via DocumentsContract instead of walking
        // down with DocumentFile.findFile(). findFile issues a child query whose
        // documentId is wrongly encoded for a deep subtree grant ("No root for ...").
        getAndroidDataDocumentUri(path) ?: getAndroidDataDocument(path)?.uri
    } catch (_: Exception) {
        null
    }

/**
 * Build a document Uri from the granted tree document id plus the relative
 * path. The Uri MUST be built with [DocumentsContract.buildDocumentUriUsingTree]
 * so it carries the persisted tree grant as a prefix. A plain
 * [DocumentsContract.buildDocumentUri] produces a "bare" document Uri that
 * does NOT inherit the tree permission and every read/write is rejected with
 * `SecurityException: Permission Denial` by ExternalStorageProvider.
 *
 * We avoid DocumentFile.findFile() here because its child query generates a
 * wrongly-encoded documentId for a deep subtree grant ("No root for ...").
 */
fun Context.getAndroidDataDocumentUri(path: String): Uri? {
    val grant = getAndroidDataTreeGrantForPath(path) ?: return null
    val treeUri = try {
        Uri.parse(grant.treeUriString)
    } catch (_: Exception) {
        return null
    }
    val treeDocumentId = try {
        DocumentsContract.getTreeDocumentId(treeUri)
    } catch (_: Exception) {
        return null
    }
    val root = grant.rootPath.trimEnd('/')
    val relative = path.trimEnd('/').removePrefix(root).trim('/')
    val documentId = if (relative.isEmpty()) treeDocumentId else "$treeDocumentId/$relative"
    return try {
        DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
    } catch (_: Exception) {
        null
    }
}

/** Delete an Android/data file/folder through SAF, without java.io.File. */
fun Context.deleteAndroidDataDocument(path: String): Boolean {
    val uri = getAndroidDataDocumentUri(path) ?: return false
    return try {
        DocumentsContract.deleteDocument(contentResolver, uri)
        true
    } catch (_: Exception) {
        false
    }
}

/**
 * Rename an Android/data file/folder through SAF. [newName] must be the
 * display name only (no path). Uses the tree-scoped document Uri so the
 * persisted grant is inherited; the commons renameAndroidSAFDocument builds
 * a wrongly-encoded document id for a deep subtree grant and fails.
 * Returns the new full filesystem path on success, null on failure.
 */
fun Context.renameAndroidDataDocument(path: String, newName: String): String? {
    val uri = getAndroidDataDocumentUri(path) ?: return null
    return try {
        val renamed = DocumentsContract.renameDocument(contentResolver, uri, newName) ?: return null
        val parent = path.getParentPath()
        val displayName = DocumentsContract.getDocumentId(renamed).substringAfterLast('/')
        "$parent/$displayName"
    } catch (_: Exception) {
        null
    }
}

/** Size of an Android/data document via SAF OpenableColumns, or -1 on failure. */
fun Context.getAndroidDataDocumentSize(path: String): Long {
    val uri = getAndroidDataDocumentUri(path) ?: return -1L
    return try {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
            } else {
                -1L
            }
        } ?: -1L
    } catch (_: Exception) {
        -1L
    }
}

/**
 * List direct children of [path] using SAF only. Returns an empty list when
 * there is no matching grant, so callers degrade gracefully instead of
 * throwing "No root for ..." from DocumentFile.
 */
fun Context.listAndroidDataChildren(path: String, showHidden: Boolean): List<FileDirItem> {
    val directory = try {
        getAndroidDataDocument(path)
    } catch (_: Exception) {
        null
    } ?: return emptyList()

    if (!directory.isDirectory) {
        return emptyList()
    }

    val normalizedPath = path.trimEnd('/')
    return try {
        directory.listFiles()
            .filter { file -> showHidden || !file.name.orEmpty().startsWith(".") }
            .map { file ->
                val name = file.name.orEmpty()
                FileDirItem(
                    path = "$normalizedPath/$name",
                    name = name,
                    isDirectory = file.isDirectory,
                    children = 0,
                    size = if (file.isFile) {
                        try { file.length() } catch (_: Exception) { 0L }
                    } else {
                        0L
                    },
                    modified = try { file.lastModified() } catch (_: Exception) { 0L }
                )
            }
    } catch (_: Exception) {
        emptyList()
    }
}
