package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf

/** For lists: only the transactions and debts with these ids have a photo. */
fun photosOf(vararg recordIds: String): AttachmentRepository = mockk {
    every { observeRecordsWithPhotos() } returns flowOf(recordIds.toSet())
}
