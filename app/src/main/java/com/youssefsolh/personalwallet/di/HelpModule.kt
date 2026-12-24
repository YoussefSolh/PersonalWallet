package com.youssefsolh.personalwallet.di

import android.content.Context
import com.youssefsolh.personalwallet.presentation.help.CrashNotice
import com.youssefsolh.personalwallet.presentation.help.Installation
import com.youssefsolh.personalwallet.presentation.help.WhatsNewNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class HelpModule {

    @Binds
    @IntoSet
    abstract fun crashNotice(impl: CrashNotice): HomeNoticeSource

    @Binds
    @IntoSet
    abstract fun whatsNewNotice(impl: WhatsNewNotice): HomeNoticeSource

    companion object {

        @Provides
        fun provideInstallation(@ApplicationContext context: Context): Installation = Installation {
            val app = context.packageManager.getPackageInfo(context.packageName, 0)
            app.firstInstallTime == app.lastUpdateTime
        }
    }
}
