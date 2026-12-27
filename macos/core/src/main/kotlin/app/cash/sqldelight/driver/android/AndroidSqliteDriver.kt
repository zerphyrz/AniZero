package app.cash.sqldelight.driver.android

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import org.sqlite.SQLiteConfig

/**
 * The same database as on Android, through SQLite's Java driver.
 */
@Suppress("UNUSED_PARAMETER")
class AndroidSqliteDriver private constructor(driver: JdbcSqliteDriver) : SqlDriver by driver {

    constructor(
        schema: SqlSchema<QueryResult.Value<Unit>>,
        context: Context,
        name: String,
        factory: Any,
        callback: Callback,
    ) : this(
        JdbcSqliteDriver(
            url = "jdbc:sqlite:${context.getDatabasePath(name).path}",
            properties = SQLiteConfig().apply {
                enforceForeignKeys(true)
                setJournalMode(SQLiteConfig.JournalMode.WAL)
                setSynchronous(SQLiteConfig.SynchronousMode.NORMAL)
                setTempStore(SQLiteConfig.TempStore.MEMORY)
                setBusyTimeout(30_000)
            }.toProperties(),
            schema = schema,
        ),
    )

    abstract class Callback(schema: SqlSchema<QueryResult.Value<Unit>>) {
        open fun onOpen(db: SupportSQLiteDatabase) = Unit
    }
}
