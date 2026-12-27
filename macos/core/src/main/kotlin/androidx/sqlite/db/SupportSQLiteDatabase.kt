package androidx.sqlite.db

/** Never created: the database driver of the Mac app sets everything itself. */
interface SupportSQLiteDatabase {
    fun query(query: String): Cursor

    interface Cursor {
        fun moveToFirst(): Boolean
        fun close()
    }
}
