package com.goodwy.gallery.activities

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore.Images
import android.provider.MediaStore.Video
import android.view.WindowManager
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.goodwy.commons.activities.BaseSimpleActivity
import com.goodwy.commons.extensions.*
import com.goodwy.commons.helpers.ensureBackgroundThread
import com.goodwy.commons.helpers.isPiePlus
import com.goodwy.gallery.R
import com.goodwy.gallery.dialogs.StoragePermissionRequiredDialog
import com.goodwy.gallery.extensions.addPathToDB
import com.goodwy.gallery.extensions.config
import com.goodwy.gallery.extensions.updateDirectoryPath
import com.goodwy.gallery.helpers.getPermissionsToRequest

open class SimpleActivity : BaseSimpleActivity() {

    private var dialog: AlertDialog? = null

    private val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            super.onChange(selfChange, uri)
            if (uri != null) {
                val path = getRealPathFromURI(uri)
                if (path != null) {
                    updateDirectoryPath(path.getParentPath())
                    addPathToDB(path)
                }
            }
        }
    }

    override fun getAppIconIDs() = arrayListOf(
        R.mipmap.ic_launcher,
        R.mipmap.ic_launcher_one,
        R.mipmap.ic_launcher_two,
        R.mipmap.ic_launcher_three,
        R.mipmap.ic_launcher_four,
        R.mipmap.ic_launcher_five,
        R.mipmap.ic_launcher_six,
        R.mipmap.ic_launcher_seven,
        R.mipmap.ic_launcher_eight,
        R.mipmap.ic_launcher_nine,
        R.mipmap.ic_launcher_ten,
        R.mipmap.ic_launcher_eleven
    )

    override fun getAppLauncherName() = getString(R.string.app_launcher_name)

    override fun getRepositoryName() = "Gallery"

    protected fun checkNotchSupport() {
        if (isPiePlus()) {
            val cutoutMode = when {
                config.showNotch -> WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                else -> WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
            }

            window.attributes.layoutInDisplayCutoutMode = cutoutMode
            if (config.showNotch) {
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            }
        }
    }

    protected fun registerFileUpdateListener() {
        try {
            contentResolver.registerContentObserver(Images.Media.EXTERNAL_CONTENT_URI, true, observer)
            contentResolver.registerContentObserver(Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        } catch (ignored: Exception) {
        }
    }

    protected fun unregisterFileUpdateListener() {
        try {
            contentResolver.unregisterContentObserver(observer)
        } catch (ignored: Exception) {
        }
    }

    private var pendingIncludedFolderCallback: (() -> Unit)? = null

    private val includedFolderTreeLauncher: ActivityResultLauncher<Uri?> =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
            handleIncludedFolderTreeResult(treeUri)
        }

    /**
     * SAF document tree is used as the folder picker because on Android 11+
     * it is the only way to grant access to Android/data subdirectories.
     * The user picks the exact folder to include; the granted tree Uri is
     * persisted by the system and later matched by AndroidDataSafHelper.
     */
    protected fun showAddIncludedFolderDialog(callback: () -> Unit) {
        pendingIncludedFolderCallback = callback
        try {
            includedFolderTreeLauncher.launch(null)
        } catch (_: Exception) {
            pendingIncludedFolderCallback = null
            toast(com.goodwy.commons.R.string.no_storage_permissions)
        }
    }

    private fun handleIncludedFolderTreeResult(treeUri: Uri?) {
        val callback = pendingIncludedFolderCallback
        pendingIncludedFolderCallback = null

        if (treeUri == null) {
            callback?.invoke()
            return
        }

        val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            contentResolver.takePersistableUriPermission(treeUri, takeFlags)
        } catch (_: Exception) {
        }

        val path = getFilesystemPathFromTreeUri(treeUri)
        if (path == null) {
            toast(com.goodwy.commons.R.string.no_storage_permissions)
            callback?.invoke()
            return
        }

        storeIncludedFolder(path) {
            callback?.invoke()
        }
    }

    /** Convert a SAF tree Uri (external storage provider) into a filesystem path. */
    private fun getFilesystemPathFromTreeUri(uri: Uri): String? {
        val documentId = try {
            DocumentsContract.getTreeDocumentId(uri)
        } catch (_: Exception) {
            null
        } ?: return null

        val colonIndex = documentId.indexOf(':')
        if (colonIndex <= 0) return null

        val relativePath = documentId.substring(colonIndex + 1).trim('/')
        if (relativePath.isEmpty()) return null

        return "${config.internalStoragePath.trimEnd('/')}/$relativePath"
    }

    private fun storeIncludedFolder(path: String, callback: () -> Unit) {
        config.lastFilepickerPath = path
        config.addIncludedFolder(path)
        callback()
        ensureBackgroundThread {
            scanPathRecursively(path)
        }
    }

    protected fun requestMediaPermissions(enableRationale: Boolean = false, onGranted: () -> Unit) {
        when {
            hasAllPermissions(getPermissionsToRequest()) -> onGranted()
            config.showPermissionRationale -> {
                if (enableRationale) {
                    showPermissionRationale()
                } else {
                    onPermissionDenied()
                }
            }

            else -> {
                handlePartialMediaPermissions(getPermissionsToRequest(), force = true) { granted ->
                    if (granted) {
                        onGranted()
                    } else {
                        config.showPermissionRationale = true
                        showPermissionRationale()
                    }
                }
            }
        }
    }

    private fun showPermissionRationale() {
        dialog?.dismiss()
        StoragePermissionRequiredDialog(
            activity = this,
            onOkay = ::openDeviceSettings,
            onCancel = ::onPermissionDenied
        ) { dialog ->
            this.dialog = dialog
        }
    }

    private fun onPermissionDenied() {
        toast(com.goodwy.commons.R.string.no_storage_permissions)
        finish()
    }
}
