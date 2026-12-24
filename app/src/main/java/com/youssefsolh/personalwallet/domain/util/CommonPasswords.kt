package com.youssefsolh.personalwallet.domain.util

import java.text.Normalizer

/*
 * Passwords that every program for guessing them tries first. A short list, from what is regularly found at the top
 * when passwords become public, with some of each language of the app. In small letters and without spaces.
 */

/** Refused as they are. Rows such as 12345678 are not here, because they are recognised without a list. */
internal val COMMON_PASSWORDS: Set<String> = """
    1234qwer qwer1234 1q2w3e4r 1q2w3e4r5t 1q2w3e4r5t6y q1w2e3r4 q1w2e3r4t5 1qaz2wsx 1qaz2wsx3edc 1qazxsw2 zaq12wsx
    zaq1zaq1 xsw2zaq1 qazwsx123 123qweasd 123qwe123 qwe123qwe asdf1234 1234asdf zxcv1234 a1b2c3d4 a1s2d3f4 abcd1234
    1234abcd abc12345 12345abc abc123456 123456abc aa123456 aa12345678 qq123456 a1234567 a12345678 a123456789
    1234567a 12345678a 123456789a 1234567q 12345678q 123456789q q1234567 q12345678 q123456789
    12341234 12344321 12345679 1234567891 12345678910 1029384756 10203040 1020304050 11223344 1122334455
    112233445566 147258369 159753456 741852963 789456123 963852741 987456321 123654789 159357456 13579246
    5201314 52013145 1314520520 88888888a passw0rd passw0rd1 pa55word p@ssword p@ssw0rd p@ssw0rd1
    trustno1 blink182 ncc1701d jordan23 letmein1 iloveyou2 iloveyou1314
""".words()

/** Refused also with a few digits or signs around them. */
internal val COMMON_WORDS: Set<String> = """
    password passwort passphrase parola motdepasse contraseña contrasena clave senha minhasenha sandi katasandi rahasia
    пароль parol gfhjkm كلمةالمرور كلمةالسر पासवर्ड পাসওয়ার্ড mima
    qwerty qwertyui qwertyuiop qwertz qwertzuiop azerty azertyui azertyuiop asdf asdfgh asdfghjk asdfghjkl zxcvbn
    zxcvbnm qazwsx qazwsxedc qweasd qweasdzxc йцукен йцукенгш йцукенгшщз abcd abcdef test testtest
    admin administrator root user guest default login welcome letmein changeme secret master
    hello helloworld hola bonjour coucou ghbdtn привет nihao computer internet google facebook samsung iphone android
    iloveyou loveyou lovely love jetaime teamo tequiero teamomucho euteamo amor miamor любовь sayang sayangku cinta
    habibi حبيبي woaini woaiwojia sweetheart babygirl princess princesa princesse angel sunshine soleil солнышко
    butterfly mariposa flower flowers estrella chocolate cookie summer winter freedom forever family familia friends
    football futbol baseball basketball soccer hockey liverpool chelsea arsenal barcelona realmadrid manchester
    juventus marseille flamengo corinthians palmeiras superman batman spiderman pokemon naruto starwars dragon monkey
    tigger shadow killer matrix mustang ferrari mercedes money wallet christmas
    michael michelle jennifer jessica ashley daniel daniela charlie samantha elizabeth alejandro alejandra carlos
    fernando gabriel nicolas natasha maxim наташа максим mohamed mohammed muhammad ahmed mahmoud محمد احمد
    allah allahuakbar alhamdulillah bismillah اللهاكبر الحمدلله بسمالله jesus jesuschrist godisgood krishna ganesh
    saibaba omsairam jaimatadi jaishreeram
    india bharat भारत bangladesh বাংলাদেশ indonesia jakarta persib egypt jordan مصر palestine فلسطين colombia mexico
    argentina venezuela brasil saopaulo france russia zhongguo
""".words()

private fun String.words(): Set<String> = Normalizer.normalize(trim(), Normalizer.Form.NFKC).split(Regex("\\s+")).toSet()
