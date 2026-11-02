package com.cephcoding.easydrop.core.transfer.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [TransferEntity::class, PeerBindingEntity::class, PeerSessionEntity::class],
    version = 1,
    exportSchema = true
)
abstract class EasyDropDatabase : RoomDatabase() {
    abstract fun transferDao(): TransferDao
}
