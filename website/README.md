# The website and the store texts

Four plain pages (the app, help, privacy policy, terms) in English and Arabic, and the texts for Google Play in ten
languages. Google asks for such a home page and privacy policy in the store and for the
[permission to use Google Drive](../docs/play/google-cloud.md).

The pages are HTML and CSS only. They run no script, set no cookie and load nothing from other servers, as the privacy
policy says. The page with the pictures weighs about 220 kB, the others less than 20 kB.

| | |
|---|---|
| `site.json` | the name of the app, its maker and all addresses on the pages. The app itself takes them from [gradle.properties](../docs/RELEASING.md#once-the-name-the-application-id-and-the-addresses) |
| `build.py` | fills them in, checks everything and writes the results. Needs Python 3.10 or later, nothing else |
| `pages/en`, `pages/ar` | the texts of the pages |
| `layout.html`, `style.css` | what all pages share |
| `../store/metadata/android` | the texts for Google Play, in the folders that fastlane uses |
| `../store/pictures.json` | the pictures the store needs, with their headlines |

## 1. Fill in `site.json`

Everything in [brackets] is still to be chosen. All of this becomes public.
[One command](../docs/RELEASING.md#once-the-name-the-application-id-and-the-addresses) fills in all but `date` and `play`,
here and in the app.

| Field | What to enter |
|---|---|
| `name` | The name of the app, the same in every language. With up to 9 characters, every store title keeps its full addition ("Name: Expense tracker"); with a longer name the script takes a shorter one |
| `developer` | The name Google Play shows as the developer. It [may differ from your legal name](https://support.google.com/googleplay/android-developer/answer/13628312), but Google Play shows that one too |
| `domain` | Your domain without `https://`, for example `example.org`. If the pages go into a folder of a website you have, with the folder: `example.org/app` |
| `mail` | An address on this domain, not your private one. Set up forwarding and send yourself a test mail first |
| `repository` | The address of the source code. It shows your GitHub name. If you do not want that, move the repository to a free GitHub organisation before |
| `date` | The day from which the privacy policy and the terms apply, as `2027-01-14` |
| `play` | Empty while the app is being tested. After the release: `https://play.google.com/store/apps/details?id=<application id>` |

## 2. Build

```bash
python3 website/build.py            # a preview: open website/build/index.html
python3 website/build.py --release  # the real thing: stops while something is in [brackets]
```

On Windows it may be `python` or `py` instead of `python3`. The pages are then in `website/build/`, the store texts in
`store/build/metadata/android/`, one folder for each language. Copy them into the Play Console by hand, or upload them with
[fastlane](https://docs.fastlane.tools/actions/supply/).

The three pictures come from `app/src/test/screenshots`. Names of buttons come from the texts of the app, so the script stops
when the app no longer has such a text. `python3 website/build.py --self-test` tests the script itself.

## 3. Put the pages online

**In a folder of a website you have:** copy everything in `website/build/` into that folder, `app` for `example.org/app`, as it is. The
pages are plain files, so this works beside WordPress as well: a real folder comes before WordPress' own addresses. Then open every
page on your phone and go on with step 9. The rest of this section is for a domain of its own.

[GitHub Pages](https://docs.github.com/en/pages/getting-started-with-github-pages/what-is-github-pages) costs nothing for a
public repository.

1. Buy the domain where you can also set up mail forwarding, and where your name and address stay out of the public register
   ("WHOIS privacy"). Turn on automatic renewal: without the domain, the store and Google Drive lose the privacy policy.
2. Fill in `site.json`, commit it and run `python3 website/build.py --release`.
3. Put the pages into a branch of their own. Each commit shows your mail address to everybody. If yours is private, take the one
   that GitHub offers for this (*Settings > Emails* in your profile) and set it with `git config user.email`. On Windows, use Git Bash:

   ```bash
   git worktree add --orphan -b gh-pages ../site     # needs Git 2.42 or later
   cp -a website/build/. ../site/
   git -C ../site add -A
   git -C ../site commit -m "Publish the website"
   git -C ../site push -u origin gh-pages
   ```

4. On GitHub, open *Settings > Pages* of the repository. Under *Build and deployment* choose
   [*Deploy from a branch*](https://docs.github.com/en/pages/getting-started-with-github-pages/configuring-a-publishing-source-for-your-github-pages-site),
   the branch `gh-pages` and the folder `/ (root)`, then *Save*.
5. On the same page, enter the domain under *Custom domain* and save. Do this **before** the next step. Otherwise
   [somebody else could use your domain](https://docs.github.com/en/pages/configuring-a-custom-domain-for-your-github-pages-site/managing-a-custom-domain-for-your-github-pages-site)
   for their pages.
6. In the settings of your domain provider, create four `A` records for the domain itself, with the values `185.199.108.153`,
   `185.199.109.153`, `185.199.110.153` and `185.199.111.153`, and a `CNAME` record for `www` with the value
   `<your GitHub name>.github.io`. Compare the numbers with
   [GitHub's page](https://docs.github.com/en/pages/configuring-a-custom-domain-for-your-github-pages-site/managing-a-custom-domain-for-your-github-pages-site)
   first. It can take a day until it works everywhere.
7. When GitHub shows a check mark next to the domain, tick *Enforce HTTPS*.
8. Prove to GitHub that the domain is yours: in the settings of your **profile**, not of the repository, choose *Pages > Add a domain*
   and create [the TXT record it shows](https://docs.github.com/en/pages/configuring-a-custom-domain-for-your-github-pages-site/verifying-your-custom-domain-for-github-pages).
   Nobody can then take the domain over, even if the pages are switched off one day.
9. Open every page on your phone, in both languages. Then enter the addresses in the
   [Play Console](../docs/play/forms.md) and in [Google Cloud](../docs/play/google-cloud.md):

   | | |
   |---|---|
   | Home page | `https://<domain>/` |
   | Privacy policy | `https://<domain>/privacy.html` |
   | Help | `https://<domain>/support.html` |
   | Deleting data | `https://<domain>/support.html#delete` |
   | Terms | `https://<domain>/terms.html` |

   Arabic is under `https://<domain>/ar/`. These addresses must not change later: Google and the app point to them.

## 4. When something changes

Change the text in **every** language. If the privacy policy or the terms change, enter a new date in `site.json`. Then:

```bash
python3 website/build.py --release
git -C ../site pull
git -C ../site rm -rq .
cp -a website/build/. ../site/
git -C ../site add -A
git -C ../site commit -m "Update the website"
git -C ../site push
```

After the release, fill in `play`, so that the home page leads to the store.

## 5. Add a language

Copy `pages/en` to a folder with the language code, for example `pages/fr`, and translate the five files. In `page.json`, `app_texts` is
the folder of the app's texts (`values-fr`), `direction` is `ltr` or `rtl`, and `digits` are the ten numerals. The script finds the
folder by itself, links the languages with each other and takes the pictures in that language where there are some.

A placeholder such as `{{app:settings_backup}}` stands for that text of the app. Leave everything in double braces as it is.

## 6. Sentences that only you can confirm

The pages promise some things that depend on you, not on the code. Change what does not fit, in every language:

- Mails are deleted one year after the last message at the latest, or earlier if somebody asks (privacy policy).
- You read every message yourself (help).
- Recording, seeing, protecting and taking out one's own data stays free (home page, terms, store).
- The licence covers neither the name nor the icon (terms).
- If the app is ever to use data in a new way, it says so in the app first (privacy policy).

The terms and the policy were written with care, but not by a lawyer. Have them checked before you sell something, and before the app
comes to the European Union or the United Kingdom.
