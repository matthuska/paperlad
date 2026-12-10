package io.github.matthuska.paperlad.data.uploads

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * The app's SQLite database. Bump [version] and add a migration when the
 * schema changes; the exported schemas in app/schemas/ show what changed.
 */
@Database(entities = [Upload::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun uploadDao(): UploadDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "paperlad.db").build()
    }
}
