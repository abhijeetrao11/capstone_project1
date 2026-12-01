package com.disastermesh.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter
    fun fromDeliveryStatus(value: DeliveryStatus): String = value.name

    @TypeConverter
    fun toDeliveryStatus(value: String): DeliveryStatus = DeliveryStatus.fromApi(value)

    @TypeConverter
    fun fromAckStatus(value: AcknowledgementStatus): String = value.name

    @TypeConverter
    fun toAckStatus(value: String): AcknowledgementStatus = AcknowledgementStatus.fromApi(value)
}

@Database(
    entities = [
        SosAlertEntity::class,
        SeenPacketEntity::class,
        RelayAckEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class DisasterMeshDatabase : RoomDatabase() {
    abstract fun sosDao(): SosDao

    companion object {
        @Volatile
        private var INSTANCE: DisasterMeshDatabase? = null

        fun getInstance(context: Context): DisasterMeshDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DisasterMeshDatabase::class.java,
                    "disastermesh.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
