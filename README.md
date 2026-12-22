# FuelUp

[![Latest release](https://img.shields.io/github/v/release/filbeq/FuelUp?include_prereleases&label=release)](https://github.com/filbeq/FuelUp/releases)
[![CI](https://github.com/filbeq/FuelUp/actions/workflows/ci.yml/badge.svg)](https://github.com/filbeq/FuelUp/actions/workflows/ci.yml)
[![Published data](https://github.com/filbeq/FuelUp/actions/workflows/publish-data.yml/badge.svg?event=schedule)](https://github.com/filbeq/FuelUp/actions/workflows/publish-data.yml)
[![Licence: GPL-3.0](https://img.shields.io/badge/licence-GPL--3.0-blue)](LICENSE)

FuelUp is an Android app that shows the prices of about 21,000 Italian fuel
stations on a map. The prices are open data, published once a day by the Italian
Ministry of Enterprises and Made in Italy (MIMIT).

This is an unofficial app. It is not affiliated with or endorsed by the
Ministry.

<p>
  <img src="docs/screenshots/map.webp" width="32%" alt="Map of western Milan with petrol prices: green markers for cheap stations, grey for average, orange for expensive, and circles that group several stations">
  <img src="docs/screenshots/nearby.webp" width="32%" alt="Stations within 5 km of a position in Milan, listed from the cheapest, with a circle on the map showing the area">
  <img src="docs/screenshots/station.webp" width="32%" alt="A station selected on the map, with its petrol price, how it compares with stations nearby, and a Navigate button">
</p>

Choose petrol, diesel, LPG, methane or LNG, and the map marks stations as cheap,
average or expensive compared with the ones nearby. You can also:

- list the stations within 5, 10 or 20 km of you, by price or by distance
- search for a station or a town
- save favourite stations
- open a station in your navigation app

The app keeps the last prices it downloaded, so you can look them up offline.
It is in English and Italian.

## Install

FuelUp needs Android 8 or later. It is still a pre-release and is not on the
Play Store.

1. On your phone, open the
   [releases page](https://github.com/filbeq/FuelUp/releases) and download
   `FuelUp-<version>.apk` from the newest release.
2. Open the file. If Android blocks it, allow your browser or file manager to
   install unknown apps, then go back.
3. Tap **Install**. Google Play Protect may warn you because the app isn't from
   the Play Store: tap **Scan app** if it offers that, otherwise **More
   details**, then **Install anyway**.

When a new version is out, the app tells you and links to its page. Install it
the same way: your favourites and settings are kept.

## Prices

The app shows the prices in force at 08:00 on the day shown at the top of the
map, usually the day before. They are not real time, and the price at the pump
may be different. Stations with no price reported in the previous 8 days are
left out.

## Privacy

FuelUp has no accounts, ads or analytics. It connects to:

- `www.mimit.gov.it` and `filbeq.github.io` for the prices. The second is
  FuelUp's own copy of the Ministry's data, hosted on GitHub Pages.
- `tiles.openfreemap.org` for the map.
- `api.github.com`, once a day, to check for a new version of the app.

These servers see your IP address, and OpenFreeMap can tell which part of the
map you are looking at.

Location is optional. If you allow it, the app reads your position when it
starts and when you ask for the stations near you. It does not save the position
or send it to anyone.

Favourites are stored on your phone. If Android's backup is on, they are also
saved in your Google account.

## Credits and licence

Fonte dati: Ministero delle Imprese e del Made in Italy — Osservaprezzi Carburanti
([dataset](https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-prezzi-praticati-e-anagrafica-degli-impianti)),
under the
[Italian Open Data License 2.0](https://www.dati.gov.it/content/italian-open-data-license-v20)
(IODL 2.0).

Map data [© OpenStreetMap contributors](https://www.openstreetmap.org/copyright),
tiles by [OpenFreeMap](https://openfreemap.org),
[© OpenMapTiles](https://www.openmaptiles.org).

FuelUp is © 2026 filbeq, under the
[GNU General Public License, version 3](LICENSE) (GPL-3.0). The libraries it uses
are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Problems and development

Report problems on the [issues page](https://github.com/filbeq/FuelUp/issues).
To build the app, see [DEVELOPMENT.md](DEVELOPMENT.md).
