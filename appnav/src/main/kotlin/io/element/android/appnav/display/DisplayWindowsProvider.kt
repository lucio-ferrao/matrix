/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.display

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import io.element.android.libraries.architecture.bindings
import java.io.FileNotFoundException

/**
 * MatriX: the conversations for the display of Viewarchy ([DisplayWindows]), at content://<package>.windows:
 * - windows: one row per conversation left on the phone (id, title, kind "chat", state, left, since, front), observed;
 * - window?id=: the conversation opened for a tile, a socket with [WindowFrames], its messages as they change;
 * - media?id=&item=: an image of a conversation open in a tile, and its type.
 * Only Viewarchy may use it, by the UID Android stamps on the call; any other caller gets a [SecurityException].
 */
class DisplayWindowsProvider : ContentProvider() {
    override fun onCreate() = true

    private fun windows(): DisplayWindows {
        val packages = context?.packageManager?.getPackagesForUid(Binder.getCallingUid())
        if (packages.isNullOrEmpty() || VIEWARCHY !in packages) {
            throw SecurityException("Only Viewarchy may show the conversations of MatriX")
        }
        return requireNotNull(context).bindings<DisplayWindowsBindings>().displayWindows()
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?,
                       sortOrder: String?): Cursor {
        val windows = windows().windows()
        return MatrixCursor(COLUMNS).apply {
            windows.forEach { addRow(arrayOf<Any>(it.id, it.title, "chat", "", it.left, it.left, if (it.front) 1 else 0)) }
        }
    }

    override fun getType(uri: Uri): String? {
        val windows = windows()
        if (uri.lastPathSegment != MEDIA_PATH) return null
        val id = uri.getQueryParameter("id") ?: return null
        val item = uri.getQueryParameter("item") ?: return null
        return windows.media(id, item)?.type
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val windows = windows()
        val id = uri.getQueryParameter("id") ?: throw FileNotFoundException(uri.toString())
        return when (uri.lastPathSegment) {
            WINDOW_PATH -> windows.open(id)
            MEDIA_PATH -> uri.getQueryParameter("item")?.let { windows.media(id, it) }?.let { windows.openMedia(id, it) }
            else -> null
        } ?: throw FileNotFoundException(uri.toString())
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    companion object {
        private const val VIEWARCHY = "org.ferrao.viewarchy"
        private const val WINDOW_PATH = "window"
        private const val MEDIA_PATH = "media"
        private val COLUMNS = arrayOf("id", "title", "kind", "state", "left", "since", "front")

        /** Tells the observers (Viewarchy) that the conversations changed: one left, another on the phone's screen. */
        fun notifyChanged(context: Context) =
            context.contentResolver.notifyChange(Uri.parse("content://${context.packageName}.windows/windows"), null)
    }
}
