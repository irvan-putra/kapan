# kapan

developer events & film dates in jakarta, jogja, surabaya & bandung, on one page - and one app.

kapan gathers upcoming developer events (meetups, talks, workshops, hackathons) from public community pages, and tracks films, festivals and streaming dates for moviegoers (the easy-to-miss ones especially). two audience tabs on one calendar: **developers** and **moviegoers**. every entry links back to its source page - registration and tickets always happen there, not here.

live site: https://vanipy.com/kapan/ (tabs: developers · moviegoers; `#moviegoers` opens the film tab directly)
combined developer feed: https://vanipy.com/kapan/events.ics (subscribe by url in any calendar app)
android app (APK + home-screen widget): [latest release](https://github.com/irvan-putra/kapan/releases) - gallery card at https://vanipy.com/kaji/apk/

The roadmap is the [roadmap](#roadmap): one line per item, each pointing at its issue.

## how it works

- a github actions job refreshes the listings monthly (and on demand); github may delay scheduled runs, so events can be up to a month stale unless refreshed manually. it revalidates what the last run stored (etag / last-modified) and keeps poster lookups cached, so an unchanged source costs one conditional request, and a throttle stops the run instead of retrying
- a change to `scripts/` or `sources.json` builds the page offline from the committed data (`python3 scripts/fetch.py --render-only`); no external requests, so editing a script never scrapes the sources
- the public luma profile check (https://luma.com/user/irvanipy, `site/luma-profile.json`) is manual-only: start it from the workflow's actions tab when a hosted-event check is wanted. it used to run daily until 2026-12-10; the signed-in registrations list stays an agent-side check, not CI. this watch moved into this repo on 2026-12-01
- `scripts/fetch.py` (python, standard library only) reads `sources.json`, fetches each source, and rewrites `site/events.json`, `site/films.json`, `site/care.json`, `site/events.ics` and the static pages
- github pages serves `site/` - fully static, no server, no keys, no accounts
- your countdowns (picked by instinct, an ai assistant, from what it knows - hosted/going events from `care.events`, films flagged `care` - plus on-device i'm-going stars) tick above the list; the next event/film countdown sits above the list too; the tab choice sticks (url hash + saved preference)

## sources

developer events come from public, keyless feeds:

- **luma**: the city discover pages (https://lu.ma/jakarta, /surabaya, /bandung) plus the public ical feed of every calendar that appears there. luma has no jogja city page, so jogja coverage comes from other sources.
- **meetup**: each group's public ical feed (`https://www.meetup.com/<group>/events/ical/`), for a chosen list of jakarta and jogja developer groups in `sources.json`.
- **gdg**: chapter pages on gdg.community.dev.
- **hand-checked entries**: a community that publishes only on telegram or its own site
  (the jktlug coffee socials, the BRIN innovation expo, online hackathons) is listed from
  `events.entries` in `sources.json`: each entry names the page its date came from and the
  day it was checked, the same rule the film entries follow.

an event is only listed when its venue or title shows one of the covered cities (jakarta, jogja, surabaya, bandung), or when it is online. the city list lives in `sources.json`; adding one there adds its chip, its page and its place in the listing. developer relevance is checked against the keyword list in `sources.json`.

moviegoer entries are tracked in `sources.json`: cinema chains (xxi, cgv, cinepolis) block automated fetches, so each film/festival entry names the public page its date came from and when it was last checked (checks are done by instinct, an ai assistant, not a person). entries without a confirmed date stay listed, labeled **date unconfirmed**.

## android app

`app/` builds `com.vanipy.kapan`: the same two tabs over the public listings, cached on the phone for offline reading (a download asks the site "still the same?" with the ETag or date it stored, so an unchanged listing costs one conditional request and no bytes; his review choice 2026-12-11), plus a personal countdown panel (every pick, no cap; published care picks + on-device "i'm going" marks, with a "tell instinct" share to add more). the whole app screen is one scrolling page and a resizable home-screen widget (1x1 circular countdown, larger sizes list every pick in a scrollable list (any that do not fit are a swipe away inside the widget), each with a days-and-hours countdown ("2d 10h", under a day "20h"); the OS redraws a widget about every 30 minutes and on app opens, so widget countdowns restate at each redraw instead of ticking every second). one permission (INTERNET). releases are signed with the kapan key (secrets in this repo's actions secrets; keystore backup in the private cadang repo per the family rule) and gated by patuh.

## your own copy

fork this repository and let your own instinct keep it: it collects the listings and writes
your own `site/care.json` (the events you are hosting or going to), and the app reads them
from your fork's site. in the app, the **listings address** under the refresh button is
where you point it. it defaults to kapan's own site, so nothing changes if you never touch
it; an address that is not readable (no `http://` or `https://`, or a bare scheme) is
refused with a message and the last one keeps working, so the screen never goes blank.

your choices stay on your side: which events you care about is your own feed, written by
your own instinct, not a setting baked into the app, and nothing of the maintainer's events
or cities is compiled into it.

## honest limits

- best effort, not exhaustive: an event that is not on a listed source does not appear
- posters come from the organizer's own event page (luma cover images, meetup/gdg event images, festival pages), hotlinked, best effort; entries without one just show text
- sources can fail or change; the site shows per-source status and last successful fetch, and keeps older events (marked) when a source is temporarily broken
- recurring events are expanded up to 60 days ahead and tagged "repeats"
- times are shown in western indonesia time (asia/jakarta)

## add a source

edit `sources.json` (add a meetup group slug, a luma calendar id, or a film entry with its source page) and open a pull request.

## roadmap

ideas, not built yet.

- **event-day countdown pill (idea).** on the day of a countdown the user cares about, an android 16 live update (promoted ongoing notification) shows the hours left as the status-bar chip, with an action that opens the event in kapan. it appears only on the event day - a weeks-long pill would be a re-engagement ping, which live updates are not for - and clears when the event starts. below android 16 it degrades to a normal ongoing notification. background: [continue reading pill](https://vanipy.com/kaji/continue-reading-pill/). nothing built. Tracked as issue #2.

- **the page's own script is measured in a browser (started).** `tools/coverage.mjs` loads `site/` in headless Chrome, drives the audiences, the city chips and the city pages, and prints the ranges the inline script actually ran: 100 of 141 on the front page, 39 of 79 on Jakarta today. the gap is the empty-audience branches and the countdown ticker, which needs a run where something is upcoming. Tracked as issue #6.

- [#5 Drive the site in a real browser before it deploys](https://github.com/irvan-putra/kapan/issues/5)

## license

agpl-3.0. see LICENSE.

## Roadmap

- [#2 Event-day countdown pill](https://github.com/irvan-putra/kapan/issues/2)


---

Built with AI assistance (Instinct and others). Not everything has been reviewed by Irvan.
