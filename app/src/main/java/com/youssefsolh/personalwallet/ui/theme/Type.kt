package com.youssefsolh.personalwallet.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * One size of the scale, in the phone's own font.
 *
 * All digits are equally wide ("tnum"), so that amounts under each other line up. Most system fonts
 * draw digits that way by themselves; the Arabic one does so only when asked.
 *
 * No extra space between letters: it would pull apart the joined letters of Arabic, Hindi and Bengali.
 */
private fun TextStyle.sized(size: Int, line: Int, weight: FontWeight) = copy(
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = 0.sp,
    fontFeatureSettings = "tnum"
)

private val defaults = Typography()

/**
 * The type scale. Numbers that matter and headings are heavier than the text around them; the size
 * says how much they matter.
 *
 * | Style            | For                                                |
 * |------------------|----------------------------------------------------|
 * | display          | an amount while it is typed, a number on its own   |
 * | headlineLarge    | the balance                                        |
 * | headlineMedium   | the main number of a card                          |
 * | headlineSmall    | the main number of a dialog                        |
 * | titleLarge       | the title of a screen                              |
 * | titleMedium      | the title of a section, an amount in a list        |
 * | titleSmall       | the title of a card                                |
 * | bodyLarge        | the main line of a list, what is in a field        |
 * | bodyMedium       | running text                                       |
 * | bodySmall        | the second line of a list, hints                   |
 * | label            | buttons, chips, tabs, the axes of a chart          |
 */
internal val Typography = Typography(
    displayLarge = defaults.displayLarge.sized(48, 56, FontWeight.SemiBold),
    displayMedium = defaults.displayMedium.sized(40, 48, FontWeight.SemiBold),
    displaySmall = defaults.displaySmall.sized(36, 44, FontWeight.SemiBold),
    headlineLarge = defaults.headlineLarge.sized(32, 40, FontWeight.SemiBold),
    headlineMedium = defaults.headlineMedium.sized(28, 36, FontWeight.SemiBold),
    headlineSmall = defaults.headlineSmall.sized(24, 32, FontWeight.SemiBold),
    titleLarge = defaults.titleLarge.sized(20, 28, FontWeight.SemiBold),
    titleMedium = defaults.titleMedium.sized(16, 24, FontWeight.SemiBold),
    titleSmall = defaults.titleSmall.sized(14, 20, FontWeight.SemiBold),
    bodyLarge = defaults.bodyLarge.sized(16, 24, FontWeight.Normal),
    bodyMedium = defaults.bodyMedium.sized(14, 20, FontWeight.Normal),
    bodySmall = defaults.bodySmall.sized(12, 16, FontWeight.Normal),
    labelLarge = defaults.labelLarge.sized(14, 20, FontWeight.Medium),
    labelMedium = defaults.labelMedium.sized(12, 16, FontWeight.Medium),
    labelSmall = defaults.labelSmall.sized(11, 16, FontWeight.Medium)
)
