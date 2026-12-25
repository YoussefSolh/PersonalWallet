package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.backup.AutoBackupTarget
import com.youssefsolh.personalwallet.data.backup.DriveBackupTarget
import com.youssefsolh.personalwallet.data.backup.FolderBackupTarget
import com.youssefsolh.personalwallet.data.remote.drive.DriveClient
import com.youssefsolh.personalwallet.data.remote.drive.DriveConnection
import com.youssefsolh.personalwallet.data.remote.drive.DriveFiles
import com.youssefsolh.personalwallet.data.remote.drive.GoogleAuthorization
import com.youssefsolh.personalwallet.data.remote.drive.PlayServicesAuthorization
import com.youssefsolh.personalwallet.data.repository.BackupRepositoryImpl
import com.youssefsolh.personalwallet.domain.repository.BackupRepository
import com.youssefsolh.personalwallet.domain.repository.DriveAccount
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BackupModule {

    @Binds
    @Singleton
    abstract fun bindBackupRepository(
        backupRepositoryImpl: BackupRepositoryImpl
    ): BackupRepository

    @Binds
    abstract fun bindGoogleAuthorization(impl: PlayServicesAuthorization): GoogleAuthorization

    @Binds
    abstract fun bindDriveFiles(impl: DriveClient): DriveFiles

    @Binds
    abstract fun bindDriveAccount(impl: DriveConnection): DriveAccount

    /** Automatic backups go to every target in this set that is turned on. */
    @Binds
    @IntoSet
    abstract fun bindDriveBackupTarget(impl: DriveBackupTarget): AutoBackupTarget

    @Binds
    @IntoSet
    abstract fun bindFolderBackupTarget(impl: FolderBackupTarget): AutoBackupTarget
}
