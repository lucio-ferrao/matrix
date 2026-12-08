/*
 * Copyright (c) 2026 Lúcio Ferrão.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.display

import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream

/**
 * MatriX: the frames between the display of Viewarchy and a conversation open for one of its tiles, both ways over the
 * socket [DisplayWindowsProvider] opens: the type (one byte), the payload's length (four, big-endian) and the payload.
 * A conversation sends [JSON] only, its last messages ({"type":"chat",…}) each time they change; the other way come
 * the messages written in the tile ({"type":"send","text":…}) and a tile's new size, of no matter to it.
 */
internal object WindowFrames {
    const val JSON = 1
    private const val HEADER = 5
    private const val MAX = 16 shl 20

    fun write(output: OutputStream, type: Int, data: ByteArray) {
        val frame = ByteArray(HEADER + data.size)
        frame[0] = type.toByte()
        for (i in 0 until 4) frame[1 + i] = (data.size ushr (24 - 8 * i)).toByte()
        System.arraycopy(data, 0, frame, HEADER, data.size)
        synchronized(output) {
            output.write(frame)
            output.flush()
        }
    }

    /** The next frame, or null once the other end closed. */
    fun read(input: DataInputStream): Pair<Int, ByteArray>? {
        val type = input.read()
        if (type < 0) return null
        val length = input.readInt()
        if (length !in 0..MAX) throw IOException("Frame too long")
        return type to ByteArray(length).also(input::readFully)
    }
}
