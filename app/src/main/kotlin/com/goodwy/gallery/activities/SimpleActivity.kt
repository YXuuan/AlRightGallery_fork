package com.goodwy.gallery.activities

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore.Images
import android.provider.MediaStore.Video
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import com.goodwy.commons.activities.BaseSimpleActivity
import com.goodwy.commons.dialogs.ConfirmationAdvancedDialog
import com.goodwy.commons.dialogs.FilePickerDialog
import com.goodwy.commons.extensions.*
import com.goodwy.commons.helpers.OPEN_DOCUMENT_TREE_FOR_ANDROID_DATA_OR_OBB
import com.goodwy.commons.helpers.ensureBackgroundThread
import com.goodwy.commons.helpers.isPiePlus
import com.goodwy.commons.helpers.isRPlus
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

    protected fun showAddIncludedFolderDialog(callback: () -> Unit) {
        val androidDataPath = "${config.internalStoragePath}/Android/data/"
        val pathNeedsPermission = listOf(config.lastFilepickerPath, androidDataPath).firstOrNull {
            isRPlus() && isRestrictedSAFOnlyRoot(it) && !hasProperStoredAndroidTreeUri(it)
        }

        if (pathNeedsPermission == null) {
            showIncludedFolderPicker(callback)
            return
        }

        ConfirmationAdvancedDialog(
            activity = this,
            message = getString(com.goodwy.commons.R.string.confirm_storage_access_restricted_text),
            positive = android.R.string.ok,
            negative = android.R.string.cancel
        ) { addAndroidData ->
            if (addAndroidData) {
                requestAndroidDataTreePermission(pathNeedsPermission) { granted ->
                    if (granted) {
                        config.lastFilepickerPath = pathNeedsPermission
                        showIncludedFolderPicker(callback)
                    }
                }
            } else {
                showIncludedFolderPicker(callback)
            }
        }
    }

    private fun showIncludedFolderPicker(callback: () -> Unit) {
        FilePickerDialog(
            activity = this,
            currPath = config.lastFilepickerPath,
            pickFile = false,
            showHidden = config.shouldShowHidden,
            showFAB = false,
            canAddShowHiddenButton = true,
            // Included folders must allow choosing Android/data subfolders when the OS exposes them.
            enforceStorageRestrictions = false
        ) { pickedPath ->
            storeIncludedFolder(pickedPath, callback)
        }
    }

    private fun requestAndroidDataTreePermission(path: String, callback: (granted: Boolean) -> Unit) {
        checkedDocumentPath = path
        BaseSimpleActivity.funAfterSAFPermission = { granted ->
            callback(granted)
        }

        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, createAndroidDataOrObbUri(path))
            try {
                startActivityForResult(this, OPEN_DOCUMENT_TREE_FOR_ANDROID_DATA_OR_OBB)
            } catch (_: Exception) {
                BaseSimpleActivity.funAfterSAFPermission = null
                callback(false)
            }
        }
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
