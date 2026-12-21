# Changelog

## [0.4.0] - 2026-12-21

### New

- **The editor** shows templates at the sizes your widgets really have, also in landscape, and warns when text gets cut off.

### Better

- **Built-in templates** fit their text at every size.
- **Template previews** show the size a new widget gets.
- **Loading and setup messages** sit in the middle of the widget and fit every size.

## [0.3.2] - 2026-12-20

### New

- **Diagnostic info** in Settings, to copy into a bug report.

### Fixed

- **Widgets and previews** no longer fail on some phones with Android 12 or 13.

## [0.3.1] - 2026-12-18

### Better

- **Error messages** say more clearly what went wrong.
- **Slow Home Assistant images** no longer hold up a widget, which shows their last copy instead.
- **Large templates** load and highlight faster.

### Fixed

- **Widgets and previews** no longer fail on some phones with "Couldn't capture the template's image".
- **Templates** reach Home Assistant only with your permission, also with live updates on.
- **Widgets restored from a backup** keep the right template.
- **Full storage** no longer crashes the app.

## [0.3.0] - 2026-12-02

### New

- **Windows and doors** in the Smart Home widget, with a warning when one is open.
- **Music** in the Smart Home widget, with play and pause.

### Better

- **Smart Home** got a new, calmer design.
- **Room tiles** no longer ask for confirmation on every tap.

## [0.2.0] - 2026-12-01

### New

- **Tiles widget** with clock, calendar, notes and weather.
- **Copy and paste** in the editor.

### Better

- **Widgets** got reworked and look a lot cleaner.
- **Smart Home** shows room temperatures and which lights are on.
- **Weather** shows the next few hours in the small size.

### Fixed

- **Older widgets** now get the new design too.
- **Long names** no longer get cut off.

## [0.1.0] - 2026-12-01

First release.

- Home screen widgets built from HTML, CSS and JavaScript, at any size from 1 × 1 up.
- Four built-in widgets: Clock & Apps, Weather, Next up and Smart Home. Until a location, calendar access or Home Assistant is set up, the template list shows them with sample data.
- Smart Home: rooms and scenes as tiles, one tile to turn all lights off and back on, and a house with the room temperatures.
- Editor with live preview. Tap an element in the preview to choose what a tap on the widget does: open an app, a link or a phone number, or run a Home Assistant action.
- Widgets can show the weather for a location you choose, your upcoming calendar events and your wallpaper colors. They follow dark mode and can refresh every minute while the screen is on.
- Home Assistant: finds your server on the local network, signs in with your account and shows live states. An action asks before it runs until you allow it; locks, alarms and garage doors ask every time.
- Templates get internet access, location, calendar or Home Assistant only with your permission, which you can review and withdraw at any time.
- Import templates from a file or link and share your own.
- Updates install from inside the app.
- In English and German.

Requires Android 12 or newer.
