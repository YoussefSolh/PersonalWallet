package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.data.local.ReceiptReadingStore
import com.youssefsolh.personalwallet.data.photos.PhotoFilesImpl
import com.youssefsolh.personalwallet.data.receipts.ReceiptPictureReader
import com.youssefsolh.personalwallet.domain.receipt.PictureReader
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReading
import com.youssefsolh.personalwallet.data.repository.AttachmentRepositoryImpl
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.PhotoFiles
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class PhotoModule {

    @Binds
    abstract fun bindAttachmentRepository(impl: AttachmentRepositoryImpl): AttachmentRepository

    @Binds
    abstract fun bindPhotoFiles(impl: PhotoFilesImpl): PhotoFiles

    @Binds
    abstract fun bindPictureReader(impl: ReceiptPictureReader): PictureReader

    @Binds
    abstract fun bindReceiptReading(impl: ReceiptReadingStore): ReceiptReading
}
