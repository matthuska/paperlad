package io.github.matthuska.paperlad.data.uploads

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * The app's SQLite database. Bump [version] and add a migration when the
 * schema changes; the exported schemas in app/schemas/ show what changed.
 * Simple changes (like a new nullable column) can be auto-migrations, which
 * Room derives by comparing those exported schemas.
 */
@Database(
    entities = [Upload::class],
    version = 4,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), // + uploads.documentId
        AutoMigration(from = 2, to = 3), // + uploads.tagIds
        AutoMigration(from = 3, to = 4), // + uploads.lowText
    ],
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun uploadDao(): UploadDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "paperlad.db").build()
    }
}
