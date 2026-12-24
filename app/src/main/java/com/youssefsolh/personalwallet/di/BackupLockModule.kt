package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.backup.lock.BackupLockImpl
import com.youssefsolh.personalwallet.domain.repository.BackupLock
import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class BackupLockModule {

    @Binds
    abstract fun bindBackupLock(impl: BackupLockImpl): BackupLock

    @Binds
    abstract fun bindBackupLockControl(impl: BackupLockImpl): BackupLockControl
}
