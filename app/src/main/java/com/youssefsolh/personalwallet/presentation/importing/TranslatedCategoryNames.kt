package com.youssefsolh.personalwallet.presentation.importing

import android.content.Context
import android.content.res.Configuration
import com.youssefsolh.personalwallet.domain.importing.BuiltInCategoryNames
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import com.youssefsolh.personalwallet.presentation.ui.common.builtInCategoryNameRes
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** The names of the built-in categories, from the texts of the app in all its languages. */
@Singleton
class TranslatedCategoryNames @Inject constructor(
    @ApplicationContext private val context: Context
) : BuiltInCategoryNames {

    private val names: Map<String, Set<String>> by lazy {
        val languages = AppLanguage.entries.map { language ->
            val configuration = Configuration(context.resources.configuration)
            configuration.setLocale(Locale.forLanguageTag(language.tag))
            context.createConfigurationContext(configuration)
        }
        DefaultCategories.getDefaultCategories().associate { category ->
            val name = builtInCategoryNameRes(category.id)
            category.id to if (name == null) emptySet() else languages.mapTo(HashSet()) { it.getString(name) }
        }
    }

    override fun get(): Map<String, Set<String>> = names
}
