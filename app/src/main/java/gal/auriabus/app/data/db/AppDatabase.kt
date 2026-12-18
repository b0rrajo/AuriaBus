package gal.auriabus.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        RouteEntity::class, TripEntity::class, StopEntity::class, StopTimeEntity::class,
        ShapePointEntity::class, CalendarEntity::class, CalendarDateEntity::class, OsmStopEntity::class,
        NoticeEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun importDao(): ImportDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun linesDao(): LinesDao
    abstract fun noticesDao(): NoticesDao
}
