package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LocalScanHistoryRow::class,
        LocalFavoriteRow::class,
        OfflineScanQueueRow::class,
        DailySugarLogRow::class,
        PriceHistoryRow::class,
        ScanTelemetryRow::class,
        VisualProductEmbeddingRow::class
    ],
    version = 2,
    exportSchema = false
)
abstract class RakLensDatabase : RoomDatabase() {
    abstract fun dao(): RakLensDao

    companion object {
        @Volatile
        private var instance: RakLensDatabase? = null

        fun getInstance(context: Context): RakLensDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RakLensDatabase::class.java,
                    "raklens_local.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
