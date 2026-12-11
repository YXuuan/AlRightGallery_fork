package com.goodwy.gallery.dialogs

import androidx.appcompat.app.AlertDialog
import com.goodwy.commons.activities.BaseSimpleActivity
import com.goodwy.commons.databinding.DialogRenameItemBinding
import com.goodwy.commons.extensions.beGone
import com.goodwy.commons.extensions.getAlertDialogBuilder
import com.goodwy.commons.extensions.getFilenameFromPath
import com.goodwy.commons.extensions.isAValidFilename
import com.goodwy.commons.extensions.setupDialogStuff
import com.goodwy.commons.extensions.showKeyboard
import com.goodwy.commons.extensions.toast
import com.goodwy.commons.extensions.value
import com.goodwy.commons.helpers.ensureBackgroundThread
import com.goodwy.gallery.extensions.renameAndroidDataDocument

/**
 * Rename dialog for a file/folder under a granted Android/data SAF tree.
 *
 * The commons RenameItemDialog cannot be used here: it calls
 * getDoesFilePathExist()/getIsPathDirectory()/renameFile(), all of which go
 * through commons' SAF helpers that assume the tree root is Android/data and
 * build wrongly-encoded documents for a deep subtree grant ("No root for ...").
 * This dialog mirrors its UI but performs the rename with DocumentsContract
 * through our grant-aware helper.
 */
class AndroidDataRenameDialog(
    val activity: BaseSimpleActivity,
    val path: String,
    val isDirectory: Boolean,
    val callback: (newPath: String) -> Unit
) {
    private var ignoreClicks = false

    init {
        val fullName = path.getFilenameFromPath()
        val dotAt = fullName.lastIndexOf(".")
        var name = fullName

        val view = DialogRenameItemBinding.inflate(activity.layoutInflater, null, false).apply {
            if (dotAt > 0 && !isDirectory) {
                name = fullName.substring(0, dotAt)
                val extension = fullName.substring(dotAt + 1)
                renameItemExtension.setText(extension)
            } else {
                renameItemExtensionHint.beGone()
            }
            renameItemName.setText(name)
        }

        activity.getAlertDialogBuilder()
            .setPositiveButton(com.goodwy.commons.R.string.ok, null)
            .setNegativeButton(com.goodwy.commons.R.string.cancel, null)
            .apply {
                activity.setupDialogStuff(view.root, this, com.goodwy.commons.R.string.rename) { alertDialog ->
                    alertDialog.showKeyboard(view.renameItemName)
                    alertDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        if (ignoreClicks) {
                            return@setOnClickListener
                        }

                        var newName = view.renameItemName.value
                        val newExtension = view.renameItemExtension.value

                        if (newName.isEmpty()) {
                            activity.toast(com.goodwy.commons.R.string.empty_name)
                            return@setOnClickListener
                        }

                        if (!newName.isAValidFilename()) {
                            activity.toast(com.goodwy.commons.R.string.invalid_name)
                            return@setOnClickListener
                        }

                        if (newExtension.isNotEmpty()) {
                            newName += ".$newExtension"
                        }

                        if (newName == fullName) {
                            activity.toast(com.goodwy.commons.R.string.name_taken)
                            return@setOnClickListener
                        }

                        ignoreClicks = true
                        ensureBackgroundThread {
                            val newPath = activity.renameAndroidDataDocument(path, newName)
                            activity.runOnUiThread {
                                ignoreClicks = false
                                if (newPath != null) {
                                    callback(newPath)
                                    alertDialog.dismiss()
                                } else {
                                    activity.toast(com.goodwy.commons.R.string.unknown_error_occurred)
                                }
                            }
                        }
                    }
                }
            }
    }
}
