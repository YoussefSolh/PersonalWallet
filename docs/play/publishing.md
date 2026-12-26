# From GitHub to the testers in Google Play

When this is set up, GitHub tests, builds and signs the app and gives it to the testers in Google Play:

- **With a button:** *Actions > Release build > Run workflow*, on `main`. Under *publish* choose `internal` or
  `closed`; `none` is only a rehearsal.
- **With a tag** such as `v0.5.0`, for the internal test.

The release to everybody stays a decision in the Play Console.

There is no key for Google that could be stolen. GitHub confirms with a token that lasts a few minutes
which repository is asking, and Google believes it only for this repository, its environment `play`, and `main` or
a tag that begins with `v`.

Written on 25 December 2026 from Google's and GitHub's pages. Version 0.5.0 went to
the internal test this way on the same day.

## Before

- [The upload key](../RELEASING.md#once-the-upload-key) and the environment `release` on GitHub.
- [The name and the application id](../RELEASING.md#once-the-name-the-application-id-and-the-addresses).

## Once

1. **Create the app** in the [Play Console](https://play.google.com/console): *Create app*, with the name,
   as an app and not a game, free.

2. **Upload the first version by hand.** Only that tells Google which application id belongs to the app,
   and no program can do it. Start *Run workflow* with `internal`, or set the tag, download `release-N` from the run on GitHub, and upload
   `app-release.aab` under *Test and release > Testing > Internal testing > Create new release*. Keep the
   suggested *Play App Signing*.

3. **Choose the testers** on the same page, tab *Testers*: a new email list, up to 100 addresses. *Copy
   link* gives the address where each of them has to agree once.

4. **A project in Google Cloud.** Take the one for [Google Drive](google-cloud.md) or
   [create one](https://console.cloud.google.com/projectcreate). You need its project ID.

5. **Let GitHub in.** Open [Cloud Shell](https://shell.cloud.google.com) with the account that owns the project,
   and paste this with your project ID. The number is the one of this repository on GitHub, which stays
   the same if it is renamed.

   ```bash
   curl -fsSLO https://raw.githubusercontent.com/YoussefSolh/PersonalWallet/1dc79cbe93684195086de266d8b8e0f897ffb28b/scripts/play_access.sh
   bash play_access.sh my-project-id 1068724528
   ```

   It prints a mail address and two values for the next steps. None of them is secret.

6. **Give that address its rights.** Play Console > *Users and permissions* > *Invite new users*. Enter the
   address, add only this app under *App permissions*, and tick *View app information* and *Release apps to
   testing tracks*. Nothing else: it can't release to everybody then. It can take a day until Google knows
   about it everywhere.

7. **On GitHub**, in the settings of the repository:

   - *Environments > New environment* `play`: under *Deployment branches and tags* choose *Selected branches
     and tags* and add two rules: the branch `main`, and tags named `v*`. No reviewers, because you approve the signing already.
   - *Secrets and variables > Actions > Variables*: `PLAY_SERVICE_ACCOUNT` and `PLAY_PROVIDER`, with the
     values from step 5.

## Every time

Start it with the button or a tag and approve the signing, as [RELEASING.md](../RELEASING.md#every-release) describes. The
page of the run says at the end what happened.

## When it fails

| Message | What to do |
|---|---|
| `sts.googleapis.com answered ... rejected by the attribute condition` | The run doesn't come from this repository, the environment `play`, `main` or a tag with `v`. Compare the number in step 5 |
| `iamcredentials.googleapis.com answered 403` | Run the script of step 5 again and wait a few minutes |
| `The caller does not have permission` | Step 6 is missing, or Google does not know about it yet |
| `Package not found` | The first version was not uploaded by hand, or `app.applicationId` is another one |
| `Version code ... has already been used` | Start the run anew with *Run workflow*. "Re-run" keeps the number |
| It is there as a draft | The app itself is still a draft at Google. Start the release in the Play Console. This stops when the [forms](forms.md) are filled in |

After a failure in the last step, "Re-run failed jobs" uploads the same signed bundle again. No new
signing is needed.

**To turn it off**, delete the variable `PLAY_SERVICE_ACCOUNT` on GitHub. To shut GitHub out, remove the
user in the Play Console.
