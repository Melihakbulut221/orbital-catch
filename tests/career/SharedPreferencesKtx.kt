package androidx.core.content

import android.content.SharedPreferences

/** JVM tests model the default asynchronous apply path of AndroidX Core KTX. */
internal inline fun SharedPreferences.edit(action: SharedPreferences.Editor.() -> Unit) {
    val editor = edit()
    editor.action()
    editor.apply()
}
