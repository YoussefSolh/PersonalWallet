package com.youssefsolh.personalwallet.domain.util

import javax.inject.Qualifier

/**
 * Marks the dispatcher for calculations, which keeps them away from the thread that draws the
 * screen. Tests pass one of their own.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class Background
