package com.youssefsolh.personalwallet.presentation.ui.icons

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.youssefsolh.personalwallet.R

/** The parts of the choice of icons. The search finds them by these names too. */
enum class IconGroup(@param:StringRes val nameRes: Int) {
    MONEY(R.string.icon_group_money),
    FOOD(R.string.icon_group_food),
    SHOPPING(R.string.icon_group_shopping),
    TRANSPORT(R.string.icon_group_transport),
    HOME(R.string.icon_group_home),
    HEALTH(R.string.icon_group_health),
    FUN(R.string.icon_group_fun),
    LEARNING(R.string.icon_group_learning),
    TRAVEL(R.string.icon_group_travel)
}

/**
 * The drawn icons for categories and savings goals.
 *
 * What is saved is still the [emoji], as in every version before: backups, tables and older
 * versions of the app go on to work, and the user can go back to emoji. Each of the [others] is shown
 * with the same icon, because it means the same. An emoji that is not here is shown as it is.
 * Never change the first emoji of an icon: it is in people's data.
 */
enum class CategoryIcon(
    val group: IconGroup,
    @param:StringRes val nameRes: Int,
    @param:DrawableRes val image: Int,
    val emoji: String,
    vararg val others: String
) {
    MONEY_BAG(IconGroup.MONEY, R.string.icon_money_bag, R.drawable.symbol_money_bag, "💰", "🤑", "🪙"),
    CASH(IconGroup.MONEY, R.string.icon_cash, R.drawable.symbol_payments, "💵", "💴", "💶", "💷"),
    SPENT(IconGroup.MONEY, R.string.icon_spent, R.drawable.symbol_toll, "💸"),
    CARD(IconGroup.MONEY, R.string.icon_card, R.drawable.symbol_credit_card, "💳"),
    BANK(IconGroup.MONEY, R.string.icon_bank, R.drawable.symbol_account_balance, "🏦"),
    PIGGY_BANK(IconGroup.MONEY, R.string.icon_piggy_bank, R.drawable.symbol_savings, "🐷", "🐖"),
    INVESTMENT(IconGroup.MONEY, R.string.icon_investment, R.drawable.symbol_trending_up, "📈", "💹"),
    TRANSFER(IconGroup.MONEY, R.string.type_transfer, R.drawable.symbol_swap_horiz, "🔁"),
    EXCHANGE(IconGroup.MONEY, R.string.icon_exchange, R.drawable.symbol_currency_exchange, "💱"),
    RECEIPT(IconGroup.MONEY, R.string.icon_receipt, R.drawable.symbol_receipt_long, "🧾"),
    REFUND(IconGroup.MONEY, R.string.icon_refund, R.drawable.symbol_undo, "↩️"),
    PRICE_TAG(IconGroup.MONEY, R.string.icon_price_tag, R.drawable.symbol_sell, "🏷️"),
    FORM(IconGroup.MONEY, R.string.icon_form, R.drawable.symbol_assignment, "📋"),
    WORK(IconGroup.MONEY, R.string.icon_work, R.drawable.symbol_work, "💼"),
    SCALES(IconGroup.MONEY, R.string.icon_scales, R.drawable.symbol_balance, "⚖️"),
    HANDSHAKE(IconGroup.MONEY, R.string.icon_handshake, R.drawable.symbol_handshake, "🤝"),
    DONATION(IconGroup.MONEY, R.string.icon_donation, R.drawable.symbol_volunteer_activism, "🤲"),
    GIFT(IconGroup.MONEY, R.string.icon_gift, R.drawable.symbol_redeem, "🎁"),
    RESTAURANT(IconGroup.FOOD, R.string.icon_restaurant, R.drawable.symbol_restaurant, "🍽️", "🍴"),
    GROCERIES(IconGroup.FOOD, R.string.icon_groceries, R.drawable.symbol_shopping_cart, "🛒"),
    FRUIT(IconGroup.FOOD, R.string.icon_fruit, R.drawable.symbol_nutrition, "🍎", "🍏"),
    BAKERY(IconGroup.FOOD, R.string.icon_bakery, R.drawable.symbol_bakery_dining, "🥐", "🍞", "🥖"),
    PIZZA(IconGroup.FOOD, R.string.icon_pizza, R.drawable.symbol_local_pizza, "🍕"),
    BURGER(IconGroup.FOOD, R.string.icon_burger, R.drawable.symbol_lunch_dining, "🍔", "🍟"),
    NOODLES(IconGroup.FOOD, R.string.icon_noodles, R.drawable.symbol_ramen_dining, "🍜"),
    CAKE(IconGroup.FOOD, R.string.icon_cake, R.drawable.symbol_cake, "🎂", "🍰", "🧁"),
    COFFEE(IconGroup.FOOD, R.string.icon_coffee, R.drawable.symbol_local_cafe, "☕", "🍵"),
    BEER(IconGroup.FOOD, R.string.icon_beer, R.drawable.symbol_sports_bar, "🍺", "🍻"),
    WINE(IconGroup.FOOD, R.string.icon_wine, R.drawable.symbol_wine_bar, "🍷", "🥂", "🍾"),
    SHOPPING_BAG(IconGroup.SHOPPING, R.string.icon_shopping_bag, R.drawable.symbol_shopping_bag, "🛍️", "👜"),
    SHOP(IconGroup.SHOPPING, R.string.icon_shop, R.drawable.symbol_storefront, "🏪", "🏬"),
    CLOTHES(IconGroup.SHOPPING, R.string.icon_clothes, R.drawable.symbol_apparel, "👕", "👚"),
    HANGER(IconGroup.SHOPPING, R.string.icon_hanger, R.drawable.symbol_checkroom, "👔", "👗", "🧥"),
    SHOES(IconGroup.SHOPPING, R.string.icon_shoes, R.drawable.symbol_steps, "👟", "👠", "👞"),
    COMPUTER(IconGroup.SHOPPING, R.string.icon_computer, R.drawable.symbol_laptop_mac, "💻", "🖥️", "⌨️", "🖱️"),
    PHONE(IconGroup.SHOPPING, R.string.icon_phone, R.drawable.symbol_smartphone, "📱", "📲"),
    PARCEL(IconGroup.SHOPPING, R.string.icon_parcel, R.drawable.symbol_package_2, "📦"),
    DIAMOND(IconGroup.SHOPPING, R.string.icon_diamond, R.drawable.symbol_diamond, "💎", "💍"),
    CAR(IconGroup.TRANSPORT, R.string.icon_car, R.drawable.symbol_directions_car, "🚗", "🚙", "🏎️"),
    TAXI(IconGroup.TRANSPORT, R.string.icon_taxi, R.drawable.symbol_local_taxi, "🚕"),
    BUS(IconGroup.TRANSPORT, R.string.icon_bus, R.drawable.symbol_directions_bus, "🚌", "🚎", "🚐"),
    TRAIN(IconGroup.TRANSPORT, R.string.icon_train, R.drawable.symbol_train, "🚆", "🚇", "🚊", "🚝"),
    BICYCLE(IconGroup.TRANSPORT, R.string.icon_bicycle, R.drawable.symbol_pedal_bike, "🚲", "🚴", "🚵"),
    MOTORCYCLE(IconGroup.TRANSPORT, R.string.icon_motorcycle, R.drawable.symbol_two_wheeler, "🏍️", "🛵"),
    FUEL(IconGroup.TRANSPORT, R.string.icon_fuel, R.drawable.symbol_local_gas_station, "⛽"),
    CHARGING(IconGroup.TRANSPORT, R.string.icon_charging, R.drawable.symbol_ev_station, "🔌"),
    PARKING(IconGroup.TRANSPORT, R.string.icon_parking, R.drawable.symbol_local_parking, "🅿️"),
    TRUCK(IconGroup.TRANSPORT, R.string.icon_truck, R.drawable.symbol_local_shipping, "🚚", "🚛"),
    PLANE(IconGroup.TRANSPORT, R.string.icon_plane, R.drawable.symbol_flight, "✈️"),
    HOUSE(IconGroup.HOME, R.string.icon_house, R.drawable.symbol_home, "🏠"),
    GARDEN(IconGroup.HOME, R.string.icon_garden, R.drawable.symbol_cottage, "🏡"),
    APARTMENT(IconGroup.HOME, R.string.icon_apartment, R.drawable.symbol_apartment, "🏢", "🏘️"),
    KEY(IconGroup.HOME, R.string.icon_key, R.drawable.symbol_key, "🔑", "🗝️"),
    SOFA(IconGroup.HOME, R.string.icon_sofa, R.drawable.symbol_weekend, "🛋️", "🪑"),
    LAUNDRY(IconGroup.HOME, R.string.icon_laundry, R.drawable.symbol_local_laundry_service, "🧺"),
    CLEANING(IconGroup.HOME, R.string.icon_cleaning, R.drawable.symbol_cleaning_services, "🧹", "🧽"),
    LIGHT(IconGroup.HOME, R.string.icon_light, R.drawable.symbol_lightbulb, "💡"),
    ELECTRICITY(IconGroup.HOME, R.string.icon_electricity, R.drawable.symbol_bolt, "⚡"),
    WATER(IconGroup.HOME, R.string.icon_water, R.drawable.symbol_water_drop, "💧", "🚰"),
    HEATING(IconGroup.HOME, R.string.icon_heating, R.drawable.symbol_local_fire_department, "🔥"),
    INTERNET(IconGroup.HOME, R.string.icon_internet, R.drawable.symbol_wifi, "📡", "📶"),
    REPAIR(IconGroup.HOME, R.string.icon_repair, R.drawable.symbol_build, "🔧"),
    TOOLS(IconGroup.HOME, R.string.icon_tools, R.drawable.symbol_handyman, "🛠️", "🔨", "🧰"),
    PLANT(IconGroup.HOME, R.string.icon_plant, R.drawable.symbol_potted_plant, "🌱", "🪴"),
    RUBBISH(IconGroup.HOME, R.string.icon_rubbish, R.drawable.symbol_delete, "🗑️"),
    INSURANCE(IconGroup.HOME, R.string.icon_insurance, R.drawable.symbol_shield, "🛡️"),
    HOSPITAL(IconGroup.HEALTH, R.string.icon_hospital, R.drawable.symbol_local_hospital, "🏥", "⚕️"),
    MEDICINE(IconGroup.HEALTH, R.string.icon_medicine, R.drawable.symbol_pill, "💊"),
    DENTIST(IconGroup.HEALTH, R.string.icon_dentist, R.drawable.symbol_dentistry, "🦷"),
    HAIRDRESSER(IconGroup.HEALTH, R.string.icon_hairdresser, R.drawable.symbol_content_cut, "💇", "✂️"),
    COSMETICS(IconGroup.HEALTH, R.string.icon_cosmetics, R.drawable.symbol_health_and_beauty, "💄", "💅"),
    WELLNESS(IconGroup.HEALTH, R.string.icon_wellness, R.drawable.symbol_spa, "🧖", "💆"),
    HEART(IconGroup.HEALTH, R.string.icon_heart, R.drawable.symbol_favorite, "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "💖"),
    BABY(IconGroup.HEALTH, R.string.icon_baby, R.drawable.symbol_child_care, "👶", "🍼"),
    FAMILY(IconGroup.HEALTH, R.string.icon_family, R.drawable.symbol_family_restroom, "👪"),
    PETS(IconGroup.HEALTH, R.string.icon_pets, R.drawable.symbol_pets, "🐾"),
    GYM(IconGroup.FUN, R.string.icon_gym, R.drawable.symbol_fitness_center, "🏋️", "💪"),
    RUNNING(IconGroup.FUN, R.string.icon_running, R.drawable.symbol_directions_run, "🏃"),
    YOGA(IconGroup.FUN, R.string.icon_yoga, R.drawable.symbol_self_improvement, "🧘"),
    SWIMMING(IconGroup.FUN, R.string.icon_swimming, R.drawable.symbol_pool, "🏊"),
    FOOTBALL(IconGroup.FUN, R.string.icon_football, R.drawable.symbol_sports_soccer, "⚽"),
    TENNIS(IconGroup.FUN, R.string.icon_tennis, R.drawable.symbol_sports_tennis, "🎾", "🏸"),
    MOVIE(IconGroup.FUN, R.string.icon_movie, R.drawable.symbol_movie, "🎬", "🎥"),
    GAMES(IconGroup.FUN, R.string.icon_games, R.drawable.symbol_sports_esports, "🎮", "🕹️"),
    TARGET(IconGroup.FUN, R.string.icon_target, R.drawable.symbol_target, "🎯"),
    ART(IconGroup.FUN, R.string.icon_art, R.drawable.symbol_palette, "🎨"),
    PARTY(IconGroup.FUN, R.string.icon_party, R.drawable.symbol_celebration, "🎉", "🎊", "🥳", "🎈"),
    MUSIC(IconGroup.FUN, R.string.icon_music, R.drawable.symbol_music_note, "🎵", "🎶"),
    CAMERA(IconGroup.FUN, R.string.icon_camera, R.drawable.symbol_photo_camera, "📷", "📸"),
    SUBSCRIPTION(IconGroup.FUN, R.string.icon_subscription, R.drawable.symbol_autorenew, "🔄"),
    TROPHY(IconGroup.FUN, R.string.icon_trophy, R.drawable.symbol_trophy, "🏆"),
    SCHOOL(IconGroup.LEARNING, R.string.icon_school, R.drawable.symbol_school, "🎓"),
    BOOK(IconGroup.LEARNING, R.string.icon_book, R.drawable.symbol_menu_book, "📖"),
    BOOKS(IconGroup.LEARNING, R.string.icon_books, R.drawable.symbol_library_books, "📚"),
    MOSQUE(IconGroup.LEARNING, R.string.icon_mosque, R.drawable.symbol_mosque, "🕌"),
    CHURCH(IconGroup.LEARNING, R.string.icon_church, R.drawable.symbol_church, "⛪"),
    LUGGAGE(IconGroup.TRAVEL, R.string.icon_luggage, R.drawable.symbol_luggage, "🧳"),
    HOTEL(IconGroup.TRAVEL, R.string.icon_hotel, R.drawable.symbol_hotel, "🏨"),
    BEACH(IconGroup.TRAVEL, R.string.icon_beach, R.drawable.symbol_beach_access, "🏖️", "⛱️"),
    WORLD(IconGroup.TRAVEL, R.string.icon_world, R.drawable.symbol_public, "🌍", "🌎", "🌏", "🌐"),
    TREE(IconGroup.TRAVEL, R.string.icon_tree, R.drawable.symbol_forest, "🌲", "🌳"),
    FLOWER(IconGroup.TRAVEL, R.string.icon_flower, R.drawable.symbol_local_florist, "🌸", "🌺", "🌻", "🌹", "🌷", "💐"),
    SUN(IconGroup.TRAVEL, R.string.icon_sun, R.drawable.symbol_sunny, "☀️"),
    UMBRELLA(IconGroup.TRAVEL, R.string.icon_umbrella, R.drawable.symbol_umbrella, "☂️", "☔"),
    STAR(IconGroup.TRAVEL, R.string.icon_star, R.drawable.symbol_star, "⭐", "🌟");

    companion object {
        /** Without what only changes the look of an emoji: its style and the colour of a skin. */
        private val LOOK = Regex("[\\x{FE0E}\\x{FE0F}\\x{1F3FB}-\\x{1F3FF}]")

        private val byEmoji: Map<String, CategoryIcon> = entries
            .flatMap { icon -> (icon.others.toList() + icon.emoji).map { it.replace(LOOK, "") to icon } }
            .toMap()

        /** The drawn icon for [emoji], or null when there is none. */
        fun of(emoji: String): CategoryIcon? = byEmoji[emoji] ?: byEmoji[emoji.replace(LOOK, "")]
    }
}
