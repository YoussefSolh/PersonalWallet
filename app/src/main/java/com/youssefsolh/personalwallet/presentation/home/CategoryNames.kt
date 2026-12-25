package com.youssefsolh.personalwallet.presentation.home

import android.content.Context
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.presentation.ui.common.builtInCategoryNameRes
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Categories, and the fees of transfers, by the names the user reads on the screen, for code that is not on one. */
class CategoryNames @Inject constructor(@ApplicationContext private val context: Context) {

    /** In the language that the app is set to right now. */
    fun inUse(): (Category) -> String {
        val localized = localized()
        return { category -> builtInCategoryNameRes(category.id)?.let { localized.getString(it) } ?: category.name }
    }

    fun ofFees(): String = localized().getString(R.string.fee_title)

    /** Outside an activity the language chosen in the app has to be asked for. */
    private fun localized(): Context = ContextCompat.getContextForLanguage(context)
}
