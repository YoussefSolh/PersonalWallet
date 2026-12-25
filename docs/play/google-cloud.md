# Google Drive: what to set up at Google

The app can keep backups in a hidden folder of the user's own Google Drive. Google allows that only
to apps it knows. You tell it about the app once, in [Google Cloud](https://console.cloud.google.com):
which permission the app asks for, who is behind it, and with which keys it is signed. Nothing secret
goes into the code, and a project on the free tier
[never gets a bill](https://developers.google.com/workspace/drive/api/guides/quotas).

Checked against Google's pages on 24 December 2026. The console itself could not be opened for this,
so a button may have a slightly different name.

**You need first:** the final name and application id, [the website](../../website/README.md) online, a
mail address on your domain, and for step 6 the first upload in the Play Console. It takes about two
hours, plus up to three working days if a person at Google has to look at step 9.

## Set it up

1. **A Google account for the outside.** The permission screen shows every user a support address, and
   Google offers only [the address you are signed in with](https://support.google.com/cloud/answer/15549049)
   or a Google Group of yours. With your private account that would be your private address. So make a
   Google account with the address on your domain
   ([*Use your existing email*](https://support.google.com/accounts/answer/27441)), turn on two-step
   verification, and do everything below with it.

2. **A project.** [Create a new one](https://console.cloud.google.com/projectcreate), named after the app.
   The hidden folder in Drive belongs to the project. Backups that the old version made with the old
   project can't be seen from the new one, so move your own data with a backup file.

3. **The Drive service.** Open the
   [Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) and press *Enable*.

4. **The permission screen.** Open the [Google Auth platform](https://console.developers.google.com/auth/overview)
   and press *Get started*. Enter the name of the app exactly as in the store, the support address from
   step 1, and the same address as contact. As audience choose **External**.
   Do not choose *Personal*. It works only for yourself and
   [can never be changed](https://support.google.com/cloud/answer/15549945).

5. **The permission.** Under [Data Access](https://console.developers.google.com/auth/scopes) press
   *Add or remove scopes*, tick only `https://www.googleapis.com/auth/drive.appdata`, then *Update* and *Save*.
   It has to appear among the *non-sensitive* ones. For this class Google
   [does not review the permission](https://support.google.com/cloud/answer/13463073). The app reads the
   address of the connected account [with the same permission](https://developers.google.com/workspace/drive/api/reference/rest/v3/about/get),
   so no second one is needed.

6. **The fingerprints.** Google recognises the app by its application id and the SHA-1 fingerprint of the
   key it is signed with. There are five keys, not three:

   | Key | Where to find its SHA-1 | Who needs it |
   |---|---|---|
   | Debug | `./gradlew signingReport`, variant *debug*. Each computer has its own key | you, for builds from Android Studio |
   | Upload | `keytool -list -v -keystore <your keystore> -alias <your alias>` | you, for a release build installed by cable |
   | Google Play, up to Android 16 | Play Console, *Protected with Play > Play Store distribution > Play app signing* | nearly all users today |
   | Google Play, from Android 17, classical key | the same page | users with newer phones |
   | Google Play, from Android 17, post-quantum key | the same page | the same |

   New apps get three keys from Google by themselves, and Google asks you to
   [register all three](https://support.google.com/googleplay/android-developer/answer/9842756). If one is
   missing, Drive works on your phone and fails on somebody else's.

7. **One client for each fingerprint.** Under [Clients](https://console.developers.google.com/auth/clients)
   press *Create client* and choose *Android*. Enter a name that says which key it is, the application id
   (`app.applicationId` in `gradle.properties`) and the SHA-1. Leave the box about AI agents empty. Do this
   five times. There is nothing to download and nothing to put into the code. It can take
   [from five minutes to a few hours](https://support.google.com/cloud/answer/15549257) until it works.
   The app needs no client of the type *Web application*.

8. **Open it for everybody.** Under [Audience](https://console.developers.google.com/auth/audience) press
   *Publish app*, so that it says *In production*. Do this before the first tester comes (see below).

9. **Your name and logo.** Until Google has checked them, the permission screen shows
   [only your domain](https://support.google.com/cloud/answer/15549049). That works, but looks strange.
   - Prove that the domain is yours: add it in the
     [Search Console](https://search.google.com/search-console/about) as a *Domain*, with the Google account
     from step 1, and put the TXT record it shows into the settings of your domain provider.
   - Under [Branding](https://console.developers.google.com/auth/branding) enter the logo (square, 120 x 120
     pixels, at most 1 MB), the home page `https://<domain>/`, the privacy policy `https://<domain>/privacy.html`,
     the terms `https://<domain>/terms.html`, and `<domain>` as authorised domain.
   - Press *Verify branding*. The answer usually comes
     [in a few minutes, otherwise in two to three working days](https://developers.google.com/identity/protocols/oauth2/production-readiness/brand-verification).
   - When it says *Ready to publish*, press *Publish branding* **within 7 days**. After that the check has
     to be repeated.

   Google looks for four things that the pages in `website/` already have: a home page on your own domain, a
   description of what the app does, a link to the privacy policy, and in the policy what happens with data
   from Google. In the app it looks at the button that connects Drive. There are
   [rules for name and logo](https://developers.google.com/workspace/drive/api/guides/branding): always the full
   name "Google Drive", a verb in front ("Back up to Google Drive"), and the logo unchanged.

10. **Try it** with a Google account that has nothing to do with the project:
    - [ ] Connect Drive in the version from Google Play on a phone with Android 16 or older.
    - [ ] The same on a phone or emulator with Android 17.
    - [ ] The permission screen shows the name, the logo and the support address from step 1.
    - [ ] With several accounts on the phone, Google asks which one. Afterwards the app shows the right
          address. It comes from Drive itself: if the app says that Google Drive didn't respond as expected,
          that is the place to look.
    - [ ] Close Google's question once, and once leave out the permission, if it has a box of its own. The app
          goes on working and says what is missing.
    - [ ] Make a backup, with a photo on one of the entries, and restore it on a second phone, from its first
          screen ("I have a backup"). The photo comes a little later than the rest. Do the same with a file,
          also with one from the version you use today, which has the oldest format.
    - [ ] Undo the restore. Delete a backup.
    - [ ] Leave the phone alone for ten days. Automatic backups still work.
    - [ ] Disconnect in the app and connect again: the backups are still there. The app only forgets the
          account and leaves the permission, because Google deletes the hidden folder
          [when a user removes the app from their Drive](https://developers.google.com/workspace/drive/api/guides/appdata).
    - [ ] While the app is connected, take the permission back at
          [myaccount.google.com/permissions](https://myaccount.google.com/permissions). The backup screen then
          offers "Allow access", and that repairs it. Are the backups still there?
    - [ ] Would they survive `revokeAccess` as well? The app calls it only after deleting them. To find out,
          let "Disconnect" call `giveBackPermission()` instead of `disconnect()` in a build of your own, make a
          backup, disconnect and connect again.
    - [ ] "Back up now" in airplane mode, and with a test account whose Drive is full: the app says what is wrong.
    - [ ] "Delete all my data", once without the box for the backups and once with it. Without it, connecting
          again finds them. With it they are gone, and the app is no longer listed at
          [myaccount.google.com/permissions](https://myaccount.google.com/permissions).
    - [ ] Update a phone on which the old version was signed in with Google. It opens with the same wallets.
          With the old project the list of backups is there as well, without a question. A new project has to
          ask once, and does not see the old backups.
    - [ ] The steps under "Backups in Google Drive, without the app" on the help page are still right.

## What "Testing" would mean

A new permission screen starts in *Testing*. That is not for test groups like ours:

| | Testing | In production |
|---|---|---|
| Who can connect | [up to 100 people](https://support.google.com/cloud/answer/15549945) whom you add by hand | everybody with a Google account |
| What they see | a warning that the app is not checked | the normal screen |
| How long it lasts | [seven days](https://developers.google.com/identity/protocols/oauth2#expiration). Then automatic backups stop until the person connects again | until the person takes the permission back |

Our permission is non-sensitive. So *In production* needs no review, and the limit of 100 users does not
count: it is only for [sensitive permissions that Google has not approved](https://support.google.com/cloud/answer/15549945).

## Afterwards

- **Read the mails from Google.** They go to the contact address of step 4.
- **Clients that nobody uses are deleted** [after six months](https://support.google.com/cloud/answer/15549257),
  with a mail 30 days before. That will happen to the ones for the debug and the upload key. If Drive
  suddenly fails in your own builds, look there first.
- **A new signing key** in the Play Console means new fingerprints: repeat steps 6 and 7 before the first
  version with it goes out.
- **A new name, logo or address** has to be checked again (step 9). Users see the old one until then.
- **Keep the domain.** Without it the permission screen loses its name, and the store its privacy policy.

## When it does not work

| What happens | Look at |
|---|---|
| Error 10, `DEVELOPER_ERROR` | There is [no client](https://developers.google.com/android/reference/com/google/android/gms/common/api/CommonStatusCodes) for this application id and this key. `keytool -printcert -jarfile app.apk` shows the key of an APK |
| It works in your build but not in the one from Google Play | the three fingerprints from the Play Console |
| It works on one phone but not on a newer one | the two fingerprints for Android 17 |
| "Access blocked", error 403 | The screen is still in *Testing* (step 8) |
| Drive says that the service is not enabled | step 3 |
| A person with an account from work or school can't connect | Their administrator, or Google's Advanced Protection, [may forbid it](https://support.google.com/cloud/answer/15549945). They can use a folder or a file for their backups |
