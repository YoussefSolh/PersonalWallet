# Releasing

How a version gets from this repository to the people who use the app. First the steps for every
release, then what can't be taken back, what to do when a release is bad, and what to set up once.

## Every release

1. **Choose the version.** Raise `versionName` in `app/build.gradle.kts`: the last number for
   corrections (0.3.0 to 0.3.1), the middle one for new functions (0.3.1 to 0.4.0). Google Play
   counts by another number, the version code. The workflow sets it to the number of its run.

2. **Write the changelog.** In `CHANGELOG.md`, turn "Unreleased" into `## [0.4.0] - 2027-01-17` and
   put a new, empty "Unreleased" above it. Say what changes for the people who use the app, one line
   for each change, because GitHub shows every line break. The text goes into the GitHub release and,
   shortened to 500 characters per language, into "What's new" in the store. The app has a list of
   its own, under Settings > What's new. A version with new functions needs an entry there, in
   `WhatsNew.kt` and in `strings_help.xml` of every language; a test fails without it.

3. **Look for a changed database.** `git diff --stat v0.3.1 -- app/schemas` lists a new file if the
   database has changed since that release. If so, the new release contains this change and only
   small things besides ([why](#what-cant-be-taken-back)). Ask as well whether the app now stores or
   sends something new. Then [PRIVACY.md](PRIVACY.md) and the answers under "Data safety" in the Play
   Console have to change with it.

4. **Renew the baseline profile**, unless hardly any screen has changed since the last release. It
   tells Android which code to compile when the app is installed, so that the first starts and the
   first look at a screen are quick. On GitHub, open Actions > Baseline profile > Run workflow and
   choose your branch. After about half an hour the run offers a file `baseline-profile` for download.
   Put the two files in it into `app/src/release/generated/baselineProfiles/` and commit them. The
   release build takes them from there and needs no emulator. An old profile does no harm; it only
   helps less.

   With an emulator of your own (Android 14, set to English) this does the same:
   `./gradlew :app:generateReleaseBaselineProfile`. What the profile brings, and how long each screen
   takes with the data of ten years, shows `scripts/measure.py`.

5. **Merge into `main`** and wait until all checks there are green. They include the tests on
   emulators and the update from an older version. The release workflow doesn't repeat them, it only
   goes on when they have passed for the commit with the tag.

6. **Set the tag**: a `v` and the version.

   ```bash
   git switch main
   git pull
   git tag v0.4.0
   git push origin v0.4.0
   ```

7. **Approve the signing.** The tag starts "Release build" on the Actions page of GitHub. It runs
   the unit tests, builds the app, checks that it works with 16 KB memory pages, and then waits for
   you; if it stops before that, it says what is missing. Open the run, choose "Review deployments",
   tick `release` and approve. A minute later the run offers a file `release-N` for download. N is
   the version code. In it are:

   - `app-release.aab`, the bundle for Google Play
   - `app-release.apk`, the same app to install by cable, for tests only
   - `mapping.txt`, which makes the crash reports of this version readable

   GitHub deletes the file after 90 days. Google Play keeps the bundle, with the mapping inside.

   Once [publishing.md](play/publishing.md) is set up, the run also uploads the bundle to the internal
   test, with the texts from `store/metadata` as "What's new". The testers there get it within minutes.

8. **Closed test.** In the Play Console, create a release in the closed test and take the bundle from the
   library, or upload it.
   Update the app on your own phone from the store, over the version that holds your data, and check
   what no test here can:

   - The balances are the same as before.
   - A Google Drive backup made on one phone can be restored on another.
   - App lock asks as soon as you come back to the app.
   - Everything can be read with the largest font size.

   Then give the testers a few days.

   **If the app on your phone is one you built yourself**, the store can't update it, because it was
   signed with another key. First save a backup to a file and copy the file to a second place. Only
   then uninstall the app, because that deletes its data, and restore the file in the new one.

9. **Release it.** Create a release under Production and take the tested bundle from the library.

   - **The first time**, choose two countries whose people you can answer in their own language
     (Production > Countries/regions). Add more after two quiet weeks.
   - **After that**, go in steps over a week: 5 percent on the first day, 20 on the third, 50 on the
     fifth and 100 on the eighth. Google Play doesn't raise the number by itself. Before each step
     look at crashes and freezes (Android vitals), at the reviews and at your mail.

10. **Publish the text.** The workflow has left a draft on the Releases page of GitHub. Publish it
    when the version is out. The app itself is not attached: Google Play signs it with another key,
    and a phone can't update an app from one key to the other.
    After the first release, also change the sentences in `README.md` and `SECURITY.md` that say the
    app is not in a store yet.

**A rehearsal**: Actions > Release build > Run workflow, on `main`, with "none". It tests and builds, but
signs nothing and releases nothing.

**For testers without a tag**: the same with "internal" or "closed", once
[publishing.md](play/publishing.md) is set up.

**The same version once more**: Google Play takes every version code only once, and "Re-run" keeps
the old one. Use "Run workflow" and choose the tag instead of the branch, with "internal". That gives a new code.

## What can't be taken back

- **The first release.** It [can't go out in steps](https://support.google.com/googleplay/android-developer/answer/6346149)
  and [can't be stopped](https://support.google.com/googleplay/android-developer/answer/16285429).
  Everyone in the chosen countries gets it, which is why it starts in only two.
- **A changed database.** The new version converts the data on the phone, and an older version can't
  open it any more. There is no way back, only forward to a repaired version. So a release with a
  changed database never contains a big new function as well: the more is new, the more can go wrong,
  and nobody can be sent back to the version before.
- **The application id**, once the app is in the store.
- **Version codes** only go up. They would start at 1 again if `release.yml` were renamed or the code
  moved to a new repository, and Google Play would refuse them.

## When a release is bad

1. **Stop it.** Play Console > Production > Releases > Manage rollout > Halt rollout. This works
   during the steps and also after 100 percent, only not for the very first release. No other phone
   gets the version then, but the phones that have it keep it.

2. **Repair it, starting from the tag**, so that nothing unfinished from `main` comes along. CI runs
   for every branch whose name starts with `dev/`:

   ```bash
   git switch -c dev/0.4.1 v0.4.0
   git push -u origin dev/0.4.1
   ```

   Correct the fault and add a test that would have found it. Then go through the steps above; the
   branch takes the place of `main`, and one day of closed test is enough. Afterwards merge the
   branch into `main`.

3. **Reach the people who have the bad version.** Play Console > Test and release > Latest releases
   and bundles > App bundle explorer, choose the bad version, then Recovery tools > "Prompt users to
   update". They are asked at every start until they have
   [the repaired version](https://support.google.com/googleplay/android-developer/answer/13812041).

4. **Tell them.** Answer the reviews and mails, and name the fault under "Fixed" in the changelog.

**If the upload key is lost or may be in the wrong hands:** delete the four secrets on GitHub,
[ask Google for a new upload key](https://support.google.com/googleplay/android-developer/answer/9842756)
and set it up as below. The people who use the app notice nothing, because the app on their phones
is signed with Google's key.

## Once: settings on GitHub

They are in the settings of the repository, unless the table says otherwise.

| What | Where | What to choose |
|---|---|---|
| Two-factor sign-in | The settings of your account > Password and authentication | On, with a passkey or an app. Do the same for the Google account of the Play Console. Keep the recovery codes in a place that isn't your phone. |
| Environment `release` | Environments > New environment | Required reviewers: you. Leave "Prevent self-review" off, because nobody else could approve. Turn "Allow administrators to bypass" off. Deployment branches and tags: "Selected branches and tags", with two rules: the branch `main`, and tags named `v*`. Then add the four secrets [below](#once-the-upload-key). |
| Protected `main` | Rules > Rulesets > New branch ruleset | Active, for the default branch: restrict deletions, block force pushes, require a pull request (0 approvals, because you are alone) and require the status checks `build`, `update` and every `instrumented`. |
| Protected `v*` tags | Rules > Rulesets > New tag ruleset | Active, for `v*`: restrict creations, updates and deletions. Bypass list: Repository admin, which is you. |
| Alerts for unsafe libraries | Advanced Security | Turn on the dependency graph, "Automatic dependency submission", Dependabot alerts and Dependabot security updates. Without the second one GitHub can't see which libraries a Gradle project uses. |
| Secret scanning | Advanced Security | Turn on Secret Protection and push protection. GitHub then refuses a push that contains a kind of key it knows. It doesn't recognize every password. |
| Private vulnerability reports | Advanced Security | On. [SECURITY.md](../SECURITY.md) sends people there. |

Dependabot, the "Run workflow" button and the alerts only look at the default branch, so all of this
starts to work when the code is on `main`.

## Once: the upload key

The upload key proves to Google that a bundle comes from you. Google signs the app for the phones
with a key of its own.

1. Make the key on your computer; `keytool` is part of the JDK. Anyone can read the name in the
   key, so it is a neutral one:

   ```bash
   keytool -genkeypair -keystore upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Upload key"
   ```

2. Keep `upload.jks` and its password in two safe places outside this folder.

3. Add four secrets to the environment `release` on GitHub. If they are under "Secrets and
   variables" as well, delete them there: every workflow could read them.

   | Secret | Value |
   |---|---|
   | `RELEASE_KEYSTORE_BASE64` | `upload.jks` as text, see below |
   | `RELEASE_STORE_PASSWORD` | the password |
   | `RELEASE_KEY_ALIAS` | `upload` |
   | `RELEASE_KEY_PASSWORD` | the same password |

   This copies the file as text. On Windows, in PowerShell:

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path upload.jks))) | Set-Clipboard
   ```

   On macOS `base64 -i upload.jks | pbcopy`, on Linux `base64 -w 0 upload.jks`.

To sign on your own computer, put `storeFile`, `storePassword`, `keyAlias` and `keyPassword` into a
file `keystore.properties` in the project folder, which git ignores, or set `RELEASE_STORE_FILE`,
`RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`. Without them
`assembleRelease` uses the debug key, which is only good for tests. `VERSION_CODE` sets the version
code.

## Once: the name, the application id and the addresses

One command puts them everywhere they belong. Try it with `--dry-run` first: it shows every change and
writes nothing.

```bash
python3 scripts/rename_app.py --name "Tally" --domain tally.example --mail help@tally.example \
  --developer "Sam Sample" --repository https://github.com/sample/tally --dry-run
```

It refuses what Google Play or Android would refuse, measures the titles in the store, and ends with a
list of what is left to do by hand. The application id is the domain backwards, here `example.tally`,
unless you give another one with `--application-id`. **After the first release it can never change
again**, so have the name, the domain and the id settled before. What the command leaves alone, and why,
is in [DECISIONS.md](DECISIONS.md#name-and-application-id).

A new id makes it another app for Android. Your own data comes along with a backup: save one to a file
in the old app, and choose "I have a backup" on the first screen of the new one. Remove the old app only
when you have compared the balances. The settings have to be made again.

The command also fills in `app.supportEmail`, `app.website` and, with `--repository`, `app.sourceUrl` in
`gradle.properties`: the ways in which people reach you. They have to be there before the first release,
which stops without them. While they are empty the app has no "Contact" and no links to the privacy
policy and to the source code.

## Once: Google

- **The closed test** before the first release takes at least 12 people for 14 days in a row:
  [play/closed-test.md](play/closed-test.md) has the plan and the messages to them.
- **The forms of the Play Console**, with the answer to each: [play/forms.md](play/forms.md). Its
  section 6 is a check list for later versions.
- **Uploading by itself** to the internal test: [play/publishing.md](play/publishing.md).
- **Google Drive** only works in a build whose key Google knows:
  [play/google-cloud.md](play/google-cloud.md) has the steps, and what to look at when it fails.
