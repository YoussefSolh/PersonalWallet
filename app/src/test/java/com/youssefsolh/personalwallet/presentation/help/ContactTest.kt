package com.youssefsolh.personalwallet.presentation.help

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.MailTo
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ContactTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val activity = Robolectric.buildActivity(Activity::class.java).create().get()

    @Test
    fun `a question starts with the versions of the app and of Android, and with nothing else`() {
        val message = Contact.question(context)
        assertThat(message.subject).isEqualTo("Question about ${context.getString(R.string.app_name)}")
        assertThat(message.text).isEqualTo(
            "\n\n\nApp version: ${BuildConfig.VERSION_NAME}\nAndroid version: ${Build.VERSION.RELEASE}"
        )
    }

    @Test
    fun `the versions are filled in in every language, in digits everybody can read`() {
        AppLanguage.entries.forEach { language ->
            RuntimeEnvironment.setQualifiers("+${language.tag}")
            val message = Contact.question(context)
            assertThat(message.text.lines().takeLast(2).map { it.substringAfterLast(' ').substringAfterLast('：') })
                .containsExactly(BuildConfig.VERSION_NAME, Build.VERSION.RELEASE).inOrder()
            assertThat(message.subject).doesNotContain("%")
        }
    }

    @Test
    fun `a mail has the address, the subject and the text in both places where mail apps look`() {
        val message = Message("Question about Wallets", "\n\nApp: 0.3.0 (12)\n  at a.b\$c.<init>(SourceFile:7)\nÄ ي")
        assertThat(Contact.mail(activity, "help@example.org", message)).isTrue()

        val intent = shadowOf(activity).nextStartedActivity
        assertThat(intent.action).isEqualTo(Intent.ACTION_SENDTO)
        val address = MailTo.parse(intent.dataString!!)
        assertThat(address.to).isEqualTo("help@example.org")
        assertThat(address.subject).isEqualTo(message.subject)
        assertThat(address.body).isEqualTo(message.text)
        assertThat(intent.getStringExtra(Intent.EXTRA_SUBJECT)).isEqualTo(message.subject)
        assertThat(intent.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo(message.text)
    }

    @Test
    fun `without a mail app it says so`() {
        val phone = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) = throw ActivityNotFoundException()
        }
        assertThat(Contact.mail(phone, "help@example.org", Message("a", "b"))).isFalse()
    }

    @Test
    fun `without an address the user chooses the app`() {
        Contact.share(activity, Contact.crashReport(context, "What: crash"))

        val chooser = shadowOf(activity).nextStartedActivity
        assertThat(chooser.action).isEqualTo(Intent.ACTION_CHOOSER)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertThat(send.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(send.getStringExtra(Intent.EXTRA_SUBJECT)).isEqualTo("${context.getString(R.string.app_name)} closed unexpectedly")
        assertThat(send.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo("What: crash")
    }

    @Test
    fun `the website is in Arabic for who uses the app in Arabic`() {
        assertThat(Website.addressOf(Website.PRIVACY, "en", "https://example.org")).isEqualTo("https://example.org/privacy.html")
        assertThat(Website.addressOf(Website.HELP, "ar", "https://example.org/")).isEqualTo("https://example.org/ar/support.html")
        assertThat(Website.addressOf(Website.HELP, "fr", "https://example.org/")).isEqualTo("https://example.org/support.html")
        assertThat(Website.addressOf(Website.HELP, "en", "")).isNull()
    }
}
