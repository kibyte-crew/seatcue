package app.seatcue.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [AlertEntity::class, WatchStateEntity::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun alertDao(): AlertDao

    companion object {
        fun create(context: Context): Db = Room.databaseBuilder(context.applicationContext, Db::class.java, "seatcue.db").build()
    }
}
