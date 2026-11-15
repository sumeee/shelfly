# Shelfly

<img src="fastlane/metadata/android/en-US/images/icon.png" align="left" width="180" hspace="16" vspace="6" alt="Shelfly Logo" />

Shelfly is a TV shows and movies tracker for Android that syncs to infrastructure you control.

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.sumeee.shelfly%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fsumeee%2Fshelfly%22%2C%22author%22%3A%22sumeee%22%2C%22name%22%3A%22Shelfly%22%2C%22preferredApkIndex%22%3A0%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22verifyLatestTag%5C%22%3Afalse%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22appName%5C%22%3A%5C%22Shelfly%5C%22%7D%22%7D"><img alt="Get it on Obtainium" height="80" src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" /></a>
&nbsp;&nbsp;

<br clear="left" />
<br>

> [!WARNING]
> **Heads up:** this fork was built almost entirely by an AI coding agent, with a human directing it and reviewing the results. Read the code before you trust it with anything you care about, and keep your own backups.

Shelfly is a fork of [Showly](https://github.com/trakt/showly) (a TV shows and movies tracker for Android) that syncs to infrastructure you control. You can track releases with [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.sumeee.shelfly%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fsumeee%2Fshelfly%22%2C%22author%22%3A%22sumeee%22%2C%22name%22%3A%22Shelfly%22%2C%22preferredApkIndex%22%3A0%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22verifyLatestTag%5C%22%3Afalse%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22appName%5C%22%3A%5C%22Shelfly%5C%22%7D%22%7D), or grab the APK straight from the [latest release](https://github.com/sumeee/shelfly/releases/latest).

## This fork

This repository is a fork of [stignarnia/shelfly](https://github.com/stignarnia/shelfly). It adds the following on top of it:

- **Trakt is back, for episode air times only.** TMDB knows the day an episode airs but not the time. With an optional Trakt client ID, set alongside the other API keys in Settings, the app looks up the time of day for each episode and shows it next to the air date. Nothing is synced to Trakt, and without a client ID episodes only show their air date.
- **Alternative season groupings.** Some shows are split into seasons differently on TMDB than the way they aired, and TMDB keeps the other split as an episode group. For shows that have one, the app reads it and uses its seasons and episode numbers everywhere: show details, progress, calendar, history, widgets and notifications. Watched state is kept per episode, so nothing is lost when a show's grouping changes.
- **Fixes and small tweaks.** Among them: the default light and dark themes use the Catppuccin palette, WebDAV servers can be reached over plain HTTP, and several scrolling and list-update bugs in Progress and Discover are fixed.

The Obtainium and release links above point at this fork's GitHub releases.
This fork installs under its own application ID, `io.github.sumeee.shelfly`, so Android treats it as a separate app from the original Shelfly and the two can be installed side by side. It does not see the original's data: to move over, export a backup in the original (Settings → Backup & Restore) and import it here.

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/01.png" width="24%" alt="Shelfly screenshot 1" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02.png" width="24%" alt="Shelfly screenshot 2" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03.png" width="24%" alt="Shelfly screenshot 3" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/04.png" width="24%" alt="Shelfly screenshot 4" />
</p>
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/05.png" width="24%" alt="Shelfly screenshot 5" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/06.png" width="24%" alt="Shelfly screenshot 6" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/07.png" width="24%" alt="Shelfly screenshot 7" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/08.png" width="24%" alt="Shelfly screenshot 8" />
</p>

## Why this exists

Showly kept your watch history on Trakt, but they now charge for API access, so downloading your history via an automatic script becomes paid. You can still do so manually via Showly's export feature but I didn't like the move and decided to fix it myself.

Shelfly replaces Trakt sync with **WebDAV backup to your own server**. Point it at a Nextcloud instance, a NAS, an online storage service or anything that speaks WebDAV, and the app backs your collection up there on a schedule and restores from it. There is no account, no subscription and no middleman: your history lives on your device and on hardware you already run.

Showly could also do scheduled exports, but only via the Android Storage Framework, which means it could only reliably do so to the phone itself, not a network resource.

The catalog comes from [TMDB](https://www.themoviedb.org) instead, using a free API key you supply yourself on first run. No keys are compiled into the APK.

## Why not a Pull Request instead?

I think there is little chance this gets merged upstream given the repository's acquisition by Trakt itself. The original aim was the WebDAV feature which would already undercut the revenue they could get by integrating with the ecosystem. Then I started reimplementing some of the premium features as open source so now it would likely be impossible.

## Differences from upstream

- **Trakt sync is gone.** TMDB is the only catalog source and all tracking state is local. Trakt is contacted for one thing only, episode air times, and only when you supply a Trakt client ID.
- **WebDAV backup.** Scheduled backup and restore against your own server, alongside the existing local folder target.
- **You supply the API keys**, at runtime, rather than the build shipping someone else's.
- The paid tier has been removed, and I aim to reimplement what is possible from scratch and make it open source.
- Episode notifications fire on the air date rather than at the exact airtime, unless a Trakt client ID is set. TMDB exposes a date but no time of day, so the precision is only available when Trakt supplies it.
- **Streaming service filters.** Filters across Discover and your collection use TMDB watch providers for your region rather than fixed TV networks, so availability matches what is actually streamable and works on shows and movies alike.
- **Themes**, plus a pure-black switch. Light, dark and follow-system, each also available in Material You on Android 14 and later, and AMOLED backgrounds can be turned on for whichever of them ends up dark.
- **Themed widgets.** The widgets follow the app's theme and pure-black switch instead of being fixed dark, and each one can be customized on its own from its settings on the home screen: hold the widget, tap the settings button to pick a theme or adjust background transparency for that widget alone.
- **Android 7.0 is the floor**, where upstream still supports Android 6.0. The fork's `minSdk` is 24 rather than 23, because AndroidX Navigation requires it from 2.10.0 onward and staying behind would mean pinning a dependency the rest of the stack has moved past. Android 6.0 devices cannot install this fork.
- **Widgets need Android 12**, and are not offered below it. Their rows are carried inside the widget's own views rather than served by a `RemoteViewsService`: recent Android versions never deliver an update for views that name such a service, only announce it, which leaves a widget that cannot repaint - no theme change, no labels toggle, no calendar mode. The collection API that replaces it, and the `RemoteViews` tinting the themes are painted with, both arrive in Android 12. Carrying the rows along means they all travel at once, so a long list is measured against the framework's own budgets as it is built and cut where they run out.
- **Original branding and iconography.** Custom 3D isometric shelf logo, adaptive launcher icons, and themed widget assets replace upstream artwork.
- **Tablet, foldable, and landscape support.** Full screen rotation and responsive layouts across all screens, with no fixed portrait locks on large form factors.
- **Full restore of archived shows.** Upstream Showly omitted season and episode progress when restoring hidden/archived shows from a backup, silently discarding their watch history. Shelfly restores all seasons and watched episodes for archived shows, keeping watch statistics consistent.

## Building it yourself

You need a JDK (any recent one) and either Android Studio or the command-line SDK tools. Gradle downloads the JDK 21 toolchain the build compiles against, so the JDK you launch it with does not have to match.

1. Clone the repository and open it in a recent Android Studio. A fresh clone builds as it is — there is no signing or key setup to do first.

2. Optionally add API keys to `local.properties` in the project root. These only prefill debug builds; release builds ship without keys and ask for your own on first run:

   ```ini
   tmdbApiKey="your tmdb api key (v3 auth)"
   omdbApiKey="your omdb api key"
   traktApiKey="your trakt client id"
   ```

   Get them from [TMDB](https://www.themoviedb.org/settings/api) and [OMDB](https://www.omdbapi.com/apikey.aspx). Both are free. OMDB is optional and only supplies IMDb ratings. `traktApiKey` is optional too: it is the client ID of an app you create at [trakt.tv/oauth/applications](https://trakt.tv/oauth/applications), and it only adds episode air times.

3. Build it:

   ```bash
   ./gradlew :app:assembleDebug     # APK in app/build/outputs/apk/debug
   ./gradlew :app:installDebug      # or straight onto a connected device
   ```

For a *signed* release build, put a keystore at `app/keystore` and its credentials in `app/keystore.properties` (`keyAlias`, `keyPassword`, `storePassword`). Both files are gitignored; with either one missing `:app:assembleRelease` still builds, just unsigned.

## Contributing

[CLAUDE.md](CLAUDE.md) is the contributor guide: which checks to run for which kind of change, the commit and localization conventions, and the release checklist. Read it before sending a patch — several of the conventions are enforced by tooling rather than by review.

## Backing up to WebDAV

Set the server up in Settings → Backup & Restore → WebDAV server: the URL of the folder backups go into, plus credentials. "Test connection" tells you specifically what is wrong — wrong password, folder not found, rejected certificate, unreachable host — rather than just failing. The folder is created for you if the parent allows it.

Saving a server does not start using it. Pick it under "Backup destination", which appears once a server is configured, then choose a cadence under Export data. Backups are verified by reading them back and parsing them before the timestamp is recorded. "Backups to keep" controls how many are retained at the destination — set it to 0 to keep every one and never delete anything.

Pulling down on the progress list runs a backup immediately.

To restore, use Import data → Import from WebDAV and pick which backup you want.

## Importing from Showly

Shelfly reads Showly's backup files. Export from Showly, then use Settings → Backup & Restore → Import data.

Older backups are keyed by ids from a catalog source this fork no longer uses, so they are re-keyed onto TMDB ids on the way in. Anything that cannot be matched is dropped and counted, and the totals are shown when the import finishes — the numbers are never silently wrong. Unlike upstream Showly (which silently discarded watched episodes belonging to archived/hidden shows on restore), Shelfly restores full episode history and statistics for all archived shows.

## Attribution

This product uses the TMDB API but is not endorsed or certified by TMDB.

Streaming availability data is provided by JustWatch.

## Licence

Shelfly is a fork of [Showly](https://github.com/trakt/showly), created by Michał Drabik and now maintained by Trakt. It is used here under the GNU General Public License v3.0, and Shelfly remains GPL-3.0. This repository is in turn a fork of [Shelfly](https://github.com/stignarnia/shelfly) by stignarnia, under the same licence. See [LICENSE](LICENSE).

Copyright (C) Michał Drabik and Trakt — original Showly work.

Copyright (C) 2026 stignarnia — Shelfly modifications.

Copyright (C) 2026 sumeee — modifications in this fork of Shelfly.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
