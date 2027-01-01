package com.bidunnn.musehub.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): MuseHubDatabase =
        Room.databaseBuilder(context, MuseHubDatabase::class.java, "musehub.db")
            .addMigrations(
                MuseHubMigrations.MIGRATION_1_2,
                MuseHubMigrations.MIGRATION_2_3,
                MuseHubMigrations.MIGRATION_3_4,
                MuseHubMigrations.MIGRATION_4_5,
                MuseHubMigrations.MIGRATION_5_6,
            )
            .build()

    @Provides fun provideAccountDao(db: MuseHubDatabase): AccountDao = db.accountDao()
    @Provides fun provideFolderDao(db: MuseHubDatabase): FolderDao = db.folderDao()
    @Provides fun provideTunnelDao(db: MuseHubDatabase): TunnelDao = db.tunnelDao()
    @Provides fun provideApprovalDao(db: MuseHubDatabase): ApprovalDao = db.approvalDao()
    @Provides fun provideVaultDao(db: MuseHubDatabase): VaultDao = db.vaultDao()
    @Provides fun provideTaskDao(db: MuseHubDatabase): TaskDao = db.taskDao()
    @Provides fun provideDownloadStatsDao(db: MuseHubDatabase): DownloadStatsDao = db.downloadStatsDao()
    @Provides fun provideQuotaDao(db: MuseHubDatabase): QuotaDao = db.quotaDao()

    @Provides
    @Singleton
    fun provideUtcClock(): Clock = Clock.systemUTC()

    @Provides
    @Singleton
    fun provideQuotaUsageExtractor(): com.bidunnn.musehub.core.common.quota.QuotaUsageExtractor =
        com.bidunnn.musehub.core.common.quota.QuotaUsageParser

    @Provides
    @Singleton
    fun providePreferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create {
            context.preferencesDataStoreFile("musehub_prefs")
        }
}
