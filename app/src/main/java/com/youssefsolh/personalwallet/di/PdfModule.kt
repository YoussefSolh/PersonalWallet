package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.pdf.ReportPages
import com.youssefsolh.personalwallet.presentation.pdf.ReportPainter
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class PdfModule {

    /** New each time, because it holds the pages of one report. */
    @Binds
    abstract fun bindReportPages(impl: ReportPainter): ReportPages
}
