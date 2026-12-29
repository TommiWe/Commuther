# Commuther

Weather for your daily bicycle commute. An MVP built for the course CSM-13401 Human–Computer Interaction.

## Install on a phone

1. Open the **Actions** tab, then the latest **Build APK** run.
2. Download the `commuther-apk` artifact and unzip it.
3. Open `app-debug.apk` on an Android 8.0 or newer phone and allow installing from that source.

Or open the project in Android Studio and press Run.

## Features

- Temperature, rain, wind and daylight along the route, per departure time, with graphs.
- Commutes from a GPX file, from two points tapped on the map, or from an existing commute.
- Recurring weekdays or single dates, each with a departure time window.
- Paired commutes: swipe the lower half of the screen to switch.

Not included yet: notifications.

## How the numbers are worked out

- The ride is assumed to have a steady pace over the set duration.
- The FMI HARMONIE forecast is read at up to six points along the route.
- **Rain** is the amount expected during the ride. The drops show the heaviest intensity met.
- **Wind** is split into tailwind or headwind using the direction of each stretch of the route.
- **Daylight** is the share of the ride between sunrise and sunset. Clouds are not considered.
- **Optimal window**: least rain, then most tailwind, then most daylight. It is named only
  when the departure window starts less than six hours from now.

## Data and privacy

Commutes are stored only on the phone, and cloud backup is turned off. To work, the app sends
coordinates to outside services:

| Service | Receives |
|---|---|
| [FMI open data](https://en.ilmatieteenlaitos.fi/open-data) (CC BY 4.0) | points along the route |
| [OpenStreetMap](https://www.openstreetmap.org/copyright) tile servers | the map area shown |
| [FOSSGIS routing](https://routing.openstreetmap.de) | start and finish, when picked on the map |

These free OpenStreetMap servers suit testing and light use, not a widely distributed app.

## Layout

- `app/src/main/java/fi/commuther/core` – calculations and file formats, no Android code
- `app/src/main/java/fi/commuther/data` – storage and network
- `app/src/main/java/fi/commuther/ui` – screens
- `app/src/test` – tests of the core: `./gradlew testDebugUnitTest`
- `smoke/` – launches the app on an emulator and prints screenshots into the log (**Smoke test** workflow)
