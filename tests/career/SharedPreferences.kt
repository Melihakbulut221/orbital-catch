package android.content

/** JVM-only substitute for the subset of Android preferences used by the flight log. */
class SharedPreferences {
    private val data = mutableMapOf<String, Any>()
    val all get() = data.toMap()

    fun getInt(key: String, fallback: Int) = (data[key] ?: fallback) as Int
    fun getBoolean(key: String, fallback: Boolean) = (data[key] ?: fallback) as Boolean
    fun getString(key: String, fallback: String) = (data[key] ?: fallback) as String
    fun edit() = Editor()

    inner class Editor {
        private val changes = mutableMapOf<String, Any>()
        fun putInt(key: String, value: Int) = apply { changes[key] = value }
        fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        fun putString(key: String, value: String) = apply { changes[key] = value }
        fun apply() { data.putAll(changes) }
    }
}
