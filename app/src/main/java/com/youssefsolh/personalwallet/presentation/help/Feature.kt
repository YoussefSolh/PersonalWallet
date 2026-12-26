package com.youssefsolh.personalwallet.presentation.help

import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.domain.question.QuestionWords
import com.youssefsolh.personalwallet.domain.sentence.SentenceWords

/** What the app offers only in some languages, or not yet. Where it is not offered, neither the news nor the manual nor the privacy page speak of it. */
enum class Feature {
    SENTENCES, QUESTIONS, RECEIPTS;

    /** In a language by its two-letter code. */
    fun isOffered(language: String): Boolean = when (this) {
        SENTENCES -> SentenceWords.isOffered(language)
        QUESTIONS -> QuestionWords.isOffered(language)
        RECEIPTS -> RECEIPTS_ARE_READ
    }

    companion object {
        /** Receipts are read in every language alike. One line in gradle.properties decides about all of it, because the way in for shared texts is in the manifest. */
        const val RECEIPTS_ARE_READ = BuildConfig.READS_RECEIPTS
    }
}
