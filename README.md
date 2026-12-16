<img src="docs/images/icon.svg" width="72" alt="">

# Ginko

Ginko lets you turn HTML, CSS, and JavaScript into live widgets on your home screen. It's completely free and open source. You can build pretty much anything with it, from a custom clock to a Home Assistant panel for your rooms, lights, and actions. A few examples are already included so you don't have to start from scratch.

<p><a href="https://github.com/hazymorning/Ginko/releases/latest"><img src="docs/images/download.svg" width="263" alt="Download for Android"></a></p>

<br>

<p><img width="800" alt="The top of a home screen with two widgets: a greeting with the date, notes and calendar, and the weather for the coming hours" src="docs/images/home-screen.webp"></p>

<p><img width="800" alt="The top of a tablet home screen with a cat as wallpaper and five widgets: the weather for the week, the audiobook playing in the bedroom, the meal plan for the week, a speaker in the bathroom, and a button to run a bath" src="docs/images/tablet.webp"></p>

<br>

> [!TIP]
> Don't feel like building widgets on your phone? AI is pretty useful for this, since a widget is basically just a small website. Give it the [template format](docs/WIDGET-FORMAT.md) and paste the result into the editor.

<br>

<details>
<summary><b>Features</b></summary>

<br>

- Editor with a live preview at every widget size
- Tap something in the preview to choose what it does on your home screen, like opening an app, a link, or a phone number, or running a Home Assistant action
- Weather for a place you pick, your next events, battery, and alarm
- Colors from your wallpaper and dark mode
- Home Assistant: finds your server on your network, signs in with your account, and shows live states
- Import templates from a file or a link, and share your own
- Sample data in the template list until weather, calendar, or Home Assistant are set up
- English and German

</details>
<details>
<summary><b>Example</b></summary>

<br>

The two widgets in the first picture:

<details>
<summary>Date, notes and calendar</summary>

```html
<!doctype html>
<html lang="de">
<head>
<meta charset="utf-8">
<meta name="widget-refresh" content="60">
<meta name="widget-async">
<style>
:root {
  --r: var(--sys-widget-radius, 24px);
  /* Fog: a milky veil over the wallpaper */
  --veil: linear-gradient(180deg, color-mix(in srgb, var(--sys-surface-container-low) 82%, transparent),
    color-mix(in srgb, var(--sys-surface-container) 75%, transparent));
  --on-fog: var(--sys-on-surface);
  --fog-edge: inset 0 1px 0 color-mix(in srgb, var(--sys-surface-container-lowest) 65%, transparent),
    inset 0 0 0 1px color-mix(in srgb, var(--sys-surface-container-lowest) 28%, transparent);
  --accent: var(--sys-primary);
  /* Forest: a deep tone of the wallpaper */
  --forest-1: color-mix(in srgb, var(--sys-secondary) 58%, var(--sys-on-surface));
  --forest-2: color-mix(in srgb, var(--sys-secondary) 38%, var(--sys-on-surface));
  --on-forest: var(--sys-surface-container);
  --grain: url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='160' height='160'><filter id='n'><feTurbulence type='fractalNoise' baseFrequency='0.85' numOctaves='2' stitchTiles='stitch'/><feColorMatrix values='0 0 0 0 1 0 0 0 0 1 0 0 0 0 1 0 0 0 0.07 0'/></filter><rect width='100%' height='100%' filter='url(%23n)'/></svg>");
}
@media (prefers-color-scheme: dark) {
  :root {
    --veil: linear-gradient(180deg, color-mix(in srgb, var(--sys-surface-container-low) 70%, transparent),
      color-mix(in srgb, var(--sys-surface-container-low) 63%, transparent));
    --fog-edge: inset 0 1px 0 color-mix(in srgb, var(--sys-on-surface) 16%, transparent),
      inset 0 0 0 1px color-mix(in srgb, var(--sys-on-surface) 7%, transparent);
    --forest-1: color-mix(in srgb, var(--sys-secondary-container) 60%, var(--sys-surface-container-lowest));
    --forest-2: color-mix(in srgb, var(--sys-secondary-container) 40%, var(--sys-surface-container-lowest));
    --on-forest: var(--sys-on-secondary-container);
  }
}
* { box-sizing: border-box; }
html, body { margin: 0; width: 100%; height: 100%; overflow: hidden; background: transparent; }
body {
  position: relative; line-height: 1.2;
  font-family: "Google Sans Flex", system-ui, sans-serif; font-variation-settings: "ROND" 0;
  -webkit-font-smoothing: antialiased; text-rendering: geometricPrecision;
}
.tile { position: absolute; overflow: hidden; border-radius: var(--r); }
.fog {
  color: var(--on-fog); box-shadow: var(--fog-edge);
  background-image: var(--grain), var(--veil);
  background-size: 160px 160px, 100% 100%;
  background-repeat: repeat, no-repeat;
}
.forest {
  color: var(--on-forest);
  background: linear-gradient(180deg, var(--forest-1), var(--forest-2));
  box-shadow: inset 0 1px 0 color-mix(in srgb, var(--on-forest) 8%, transparent),
    inset 0 0 0 1px color-mix(in srgb, var(--on-forest) 4%, transparent);
}
.ico { display: block; fill: currentColor; flex: none; }
.ico.at { position: absolute; }
.t { position: absolute; white-space: nowrap; line-height: 1; }
.t i { display: inline-block; width: 0; height: 0; vertical-align: baseline; }
.num { font-variant-numeric: tabular-nums; }
.time { font-size: 20px; font-weight: 550; }
.small { font-size: 16px; font-weight: 600; }
.head { font-size: 11px; font-weight: 650; color: var(--accent); }
.accent { color: var(--accent); }
.button { display: grid; place-items: center; }
.button .row { display: flex; align-items: center; gap: 8px; }
.label { font-size: 14px; font-weight: 600; white-space: nowrap; }
</style>
</head>
<body>
<script>
// Material Symbols Rounded, filled
const ICONS = {
  alarm: 'M512-450v-160q0-13-8.5-21.5T482-640q-13 0-21.5 8.5T452-610v172q0 6 2 11t7 10l118 118q9 9 21 9t21-9q9-9 9-21t-9-21L512-450ZM339.5-110q-65.5-28-114-77t-77-114Q120-366 120-441q0-74 28.5-139.5t77-114.5q48.5-49 114-77T479-800q74 0 139.5 28T733-695q49 49 77 114.5T838-441q0 75-28 140t-77 114q-49 49-114.5 77T479-82q-74 0-139.5-28ZM71-688q-9-9-8.5-21t9.5-21l121-117q9-8 21.5-7.5T235-846q9 9 8.5 21t-9.5 21L113-687q-9 8-21.5 7.5T71-688Zm816 0q-8 8-20.5 8.5T845-687L724-804q-9-8-9.5-20.5T723-846q8-8 20.5-8.5T765-847l121 117q9 8 9.5 20.5T887-688Z',
  calendar_month: 'M180-80q-24 0-42-18t-18-42v-620q0-24 18-42t42-18h65v-28q0-13.6 9-22.8 9-9.2 23.02-9.2t23.5 9.2Q310-861.6 310-848v28h340v-28q0-13.6 9-22.8 9-9.2 23.02-9.2t23.5 9.2Q715-861.6 715-848v28h65q24 0 42 18t18 42v620q0 24-18 42t-42 18H180Zm0-60h600v-430H180v430Zm300-260q-17 0-28.5-11.5T440-440q0-17 11.5-28.5T480-480q17 0 28.5 11.5T520-440q0 17-11.5 28.5T480-400Zm-188.5-11.5Q280-423 280-440t11.5-28.5Q303-480 320-480t28.5 11.5Q360-457 360-440t-11.5 28.5Q337-400 320-400t-28.5-11.5ZM640-400q-17 0-28.5-11.5T600-440q0-17 11.5-28.5T640-480q17 0 28.5 11.5T680-440q0 17-11.5 28.5T640-400ZM480-240q-17 0-28.5-11.5T440-280q0-17 11.5-28.5T480-320q17 0 28.5 11.5T520-280q0 17-11.5 28.5T480-240Zm-188.5-11.5Q280-263 280-280t11.5-28.5Q303-320 320-320t28.5 11.5Q360-297 360-280t-11.5 28.5Q337-240 320-240t-28.5-11.5ZM640-240q-17 0-28.5-11.5T600-280q0-17 11.5-28.5T640-320q17 0 28.5 11.5T680-280q0 17-11.5 28.5T640-240Z',
  keep: 'M634-780v332l77 68q5 5 7 10.6 2 5.59 2 11.56v17.16q0 12.68-8.62 21.18-8.63 8.5-21.38 8.5H510v236q0 12.75-8.68 21.37-8.67 8.63-21.5 8.63-12.82 0-21.32-8.63Q450-62.25 450-75v-236H270q-12.75 0-21.37-8.58-8.63-8.59-8.63-21.28v-17.17q0-5.97 2-11.47 2-5.5 7-10.5l71-68v-332h-20q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32 8.62-8.5 21.37-8.5h354q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5h-20Z',
};
const NOW = new Date(widget.now);
const pad = (n) => String(n).padStart(2, '0');
const DAYS = ['So', 'Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa'];
const WEEKDAYS = ['Sonntag', 'Montag', 'Dienstag', 'Mittwoch', 'Donnerstag', 'Freitag', 'Samstag'];
const MONTHS = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];
const MON = ['Jan.', 'Feb.', 'März', 'Apr.', 'Mai', 'Juni', 'Juli', 'Aug.', 'Sept.', 'Okt.', 'Nov.', 'Dez.'];
const hm = (d) => `${d.getHours()}:${pad(d.getMinutes())}`;
const dayStart = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate());
const dayDiff = (a, b) => Math.round((dayStart(a) - dayStart(b)) / 864e5);

// Longest first; a tile takes the first that fits.
const WD = WEEKDAYS[NOW.getDay()], SD = DAYS[NOW.getDay()], D = NOW.getDate();
const DATE = [
  `${WD}, ${D}. ${MONTHS[NOW.getMonth()]}`,
  `${WD}, ${D}. ${MON[NOW.getMonth()]}`,
  `${SD}., ${D}. ${MONTHS[NOW.getMonth()]}`,
  `${SD}., ${D}. ${MON[NOW.getMonth()]}`,
  `${D}. ${MON[NOW.getMonth()]}`,
  `${SD}., ${D}.`,
];

// Greetings for the same hour take turns by day.
const GREETING = (() => {
  const h = NOW.getHours() + NOW.getMinutes() / 60, day = NOW.getDay(), workday = day > 0 && day < 6;
  const n = Date.UTC(NOW.getFullYear(), NOW.getMonth(), NOW.getDate()) / 864e5;
  const pick = (...words) => words[n % words.length];
  if (h < 5) return pick('Noch wach?', 'Gute Nacht');
  if (h < 11) return workday ? pick('Moin moin 💙', 'Guten Morgen') : pick('Moin moin 💙', 'Ausgeschlafen?');
  if (workday && h >= 11.5 && h < 13.5) return 'Mahlzeit';
  if (h < 17) return pick('Ja hallo!', 'Was geht', 'Na du? :)');
  if (h < 22) return day === 5 ? 'Wochenende!' : workday ? 'Feierabend' : pick('Schönen Abend', 'Na du? :)');
  return pick('Gute Nacht', 'Noch wach?');
})();

const ALARM = (() => {
  const at = widget.nextAlarm ? new Date(widget.nextAlarm) : null;
  if (!at || Number.isNaN(at.getTime()) || at < NOW) return null;
  const n = dayDiff(at, NOW);
  return { time: hm(at), day: n === 0 ? 'heute' : n === 1 ? 'morgen' : n < 7 ? WEEKDAYS[at.getDay()] : `${at.getDate()}.${at.getMonth() + 1}.` };
})();

// Each tile sits on the launcher's cells.
const W = widget.width, H = widget.height;
const G = widget.grid || {};
const KX = G.gapX && G.cellWidth ? G.gapX / G.cellWidth : 0.45;
const KY = G.gapY && G.cellHeight ? G.gapY / G.cellHeight : 0.45;
// Cells under 60 dp hold no tile.
const fewer = (n, length, k) => (n > 1 && length / (n + (n - 1) * k) < 60 ? fewer(n - 1, length, k) : n);
const COLS = fewer(Math.max(1, G.columns || Math.round((W + 30) / 96)), W, KX);
const ROWS = fewer(Math.max(1, G.rows || Math.round((H + 29) / 95)), H, KY);
const CW = W / (COLS + (COLS - 1) * KX), CH = H / (ROWS + (ROWS - 1) * KY);
const GX = CW * KX, GY = CH * KY;
const cell = (c, r, w = 1, h = 1) => ({ x: c * (CW + GX), y: r * (CH + GY), w: w * CW + (w - 1) * GX, h: h * CH + (h - 1) * GY, cols: w, rows: h });

const PAD = 16;
// Height of the digits of Google Sans Flex, in em.
const FIG = 0.728;

const TURN = { keep: 'rotate(45 480 -480)' };
const icon = (name, size, cls = '') =>
  `<svg class="ico ${cls}" viewBox="0 -960 960 960" width="${size}" height="${size}" aria-hidden="true"><path d="${ICONS[name]}" transform="${TURN[name] || ''}"/></svg>`;

function act(el, action, label) {
  if (typeof action === 'string') {
    el.dataset.action = action;
  } else {
    el.dataset.action = action.action || 'intent';
    for (const [key, value] of Object.entries(action)) {
      if (key !== 'action') el.dataset[key] = typeof value === 'string' ? value : JSON.stringify(value);
    }
  }
  if (label) el.setAttribute('aria-label', label);
  return el;
}

function tile(rect, cls, action, label) {
  const el = document.createElement('div');
  el.className = 'tile ' + cls;
  Object.assign(el.style, { left: rect.x + 'px', top: rect.y + 'px', width: rect.w + 'px', height: rect.h + 'px' });
  act(el, action, label);
  document.body.append(el);
  return el;
}

// Text with its first baseline at y.
function text(parent, html, cls, x, y) {
  const s = document.createElement('span');
  s.className = 't ' + cls;
  s.innerHTML = '<i></i>' + html;
  parent.append(s);
  s.style.top = y - (s.firstChild.getBoundingClientRect().top - s.getBoundingClientRect().top) + 'px';
  s.style.left = x + 'px';
  return s;
}
const width = (el) => el.getBoundingClientRect().width;

// An icon centered on the figures of a line of text.
function glyph(parent, name, size, x, baseline, figures, cls = '') {
  parent.insertAdjacentHTML('beforeend', icon(name, size, 'at ' + cls));
  const el = parent.lastElementChild;
  Object.assign(el.style, { left: x + 'px', top: baseline - figures / 2 - size / 2 + 'px' });
  return el;
}

// The first of `options` that fits in `max`.
function fitting(parent, options, cls, x, y, max) {
  for (const option of options) {
    const s = text(parent, option, cls, x, y);
    if (width(s) <= max + 0.5) return s;
    s.remove();
  }
  return null;
}

const CLOCK = { action: 'intent', intentAction: 'android.intent.action.SHOW_ALARMS' };
const clockLabel = () => `Wecker, ${DATE[0]}` + (ALARM ? `, gestellt auf ${ALARM.day} ${ALARM.time}` : ', keiner gestellt');

function clock(rect) {
  const el = tile(rect, 'fog clock', CLOCK, clockLabel());
  const inner = rect.w - 2 * PAD;
  if (rect.cols === 1) {
    // One column: weekday above the day of the month.
    const size = rect.rows === 1 ? 16 : 20, cls = rect.rows === 1 ? 'small num' : 'time num';
    const top = rect.rows === 1 ? (rect.h - 2 * FIG * size - 6) / 2 + FIG * size : PAD + FIG * 11;
    if (rect.rows === 1) {
      for (const s of [text(el, SD, cls, 0, top), text(el, D + '.', cls + ' accent', 0, top + 6 + FIG * size)]) s.style.left = (rect.w - width(s)) / 2 + 'px';
      return;
    }
    text(el, SD, 'head', PAD, top);
    text(el, D + '.', cls, PAD, top + 12 + FIG * size);
    if (ALARM) glyph(el, 'alarm', 20, PAD, rect.h - PAD - 10, 0, 'accent');
    return;
  }
  // The greeting above the date, the alarm icon at its end.
  const gap = rect.rows === 1 ? 9 : 12;
  const top = rect.rows === 1 ? (rect.h - FIG * 11 - gap - FIG * 20) / 2 + FIG * 11 : PAD + FIG * 11;
  fitting(el, DATE, 'time', PAD, top + gap + FIG * 20, inner);
  if (ALARM) glyph(el, 'alarm', 16, rect.w - PAD - 16, top, FIG * 11, 'accent');
  fitting(el, [GREETING], 'head', PAD, top, inner - (ALARM ? 16 + 12 : 0));
}

function button(name, glyphName, action, label) {
  return (rect) => {
    const el = tile(rect, 'forest button ' + name, action, label);
    el.innerHTML = `<div class="row">${icon(glyphName, 24)}<span class="label">${label}</span></div>`;
    const row = el.firstChild;
    if (width(row) > rect.w - 2 * PAD) row.lastChild.remove();
  };
}

const notes = button('notes', 'keep', 'app:com.google.android.keep', 'Notizen');
const calendar = button('calendar', 'calendar_month', 'app:com.google.android.calendar', 'Kalender');

// Small sizes keep what fits.
function plan() {
  if (ROWS === 1) {
    if (COLS === 1) return [[clock, cell(0, 0)]];
    if (COLS === 2) return [[clock, cell(0, 0, 2)]];
    if (COLS === 3) return [[clock, cell(0, 0, 2)], [notes, cell(2, 0)]];
    return [[clock, cell(0, 0, COLS - 2)], [notes, cell(COLS - 2, 0)], [calendar, cell(COLS - 1, 0)]];
  }
  if (COLS === 1) {
    if (ROWS === 2) return [[clock, cell(0, 0)], [notes, cell(0, 1)]];
    return [[clock, cell(0, 0, 1, ROWS - 2)], [notes, cell(0, ROWS - 2)], [calendar, cell(0, ROWS - 1)]];
  }
  const row = cell(0, ROWS - 1, COLS);
  const half = (row.w - GX) / 2;
  return [
    [clock, cell(0, 0, COLS, ROWS - 1)],
    [notes, { ...row, w: half }],
    [calendar, { ...row, x: half + GX, w: half }],
  ];
}

addEventListener('DOMContentLoaded', () => {
  Promise.all([document.fonts.load('550 22px "Google Sans Flex"'), document.fonts.load('650 12px "Google Sans Flex"')])
    .catch(() => null)
    .then(() => { try { for (const [draw, rect] of plan()) draw(rect); } finally { widget.done(); } });
});
</script>
</body>
</html>
```

</details>

<details>
<summary>Weather and events</summary>

```html
<!doctype html>
<html lang="de">
<head>
<meta charset="utf-8">
<meta name="widget-refresh" content="900">
<meta name="widget-async">
<meta name="widget-home-assistant" content="optional">
<style>
:root {
  --r: var(--sys-widget-radius, 24px);
  /* Forest: a deep tone of the wallpaper */
  --forest-1: color-mix(in srgb, var(--sys-secondary) 58%, var(--sys-on-surface));
  --forest-2: color-mix(in srgb, var(--sys-secondary) 38%, var(--sys-on-surface));
  --on-forest: var(--sys-surface-container);
  --on-forest-2: color-mix(in srgb, var(--on-forest) 62%, transparent);
  --forest-accent: var(--sys-primary-container);
  /* Fog: a milky veil over the wallpaper */
  --grain: url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='160' height='160'><filter id='n'><feTurbulence type='fractalNoise' baseFrequency='0.85' numOctaves='2' stitchTiles='stitch'/><feColorMatrix values='0 0 0 0 1 0 0 0 0 1 0 0 0 0 1 0 0 0 0.07 0'/></filter><rect width='100%' height='100%' filter='url(%23n)'/></svg>");
  --veil: linear-gradient(180deg, color-mix(in srgb, var(--sys-surface-container-low) 82%, transparent),
    color-mix(in srgb, var(--sys-surface-container) 75%, transparent));
  --on-fog: var(--sys-on-surface);
  --on-fog-2: var(--sys-on-surface-variant);
  --fog-edge: inset 0 1px 0 color-mix(in srgb, var(--sys-surface-container-lowest) 65%, transparent),
    inset 0 0 0 1px color-mix(in srgb, var(--sys-surface-container-lowest) 28%, transparent);
  --fog-accent: var(--sys-primary);
  --soon: var(--sys-tertiary);
  /* Weather drawings */
  --sun: var(--sys-primary);
  --cloud-top: var(--sys-outline);
  --cloud-low: var(--sys-on-surface-variant);
  --cloud-back: var(--sys-outline-variant);
  --rain: var(--sys-tertiary);
  --snow: var(--sys-tertiary);
  --mist: var(--sys-outline);
}
@media (prefers-color-scheme: dark) {
  :root {
    --forest-1: color-mix(in srgb, var(--sys-secondary-container) 60%, var(--sys-surface-container-lowest));
    --forest-2: color-mix(in srgb, var(--sys-secondary-container) 40%, var(--sys-surface-container-lowest));
    --on-forest: var(--sys-on-secondary-container);
    --forest-accent: var(--sys-primary);
    --veil: linear-gradient(180deg, color-mix(in srgb, var(--sys-surface-container-low) 70%, transparent),
      color-mix(in srgb, var(--sys-surface-container-low) 63%, transparent));
    --fog-edge: inset 0 1px 0 color-mix(in srgb, var(--sys-on-surface) 16%, transparent),
      inset 0 0 0 1px color-mix(in srgb, var(--sys-on-surface) 7%, transparent);
    --cloud-top: var(--sys-on-surface);
    --cloud-low: var(--sys-on-surface-variant);
    --cloud-back: var(--sys-outline);
    --snow: var(--sys-on-surface);
  }
}
* { box-sizing: border-box; }
html, body { margin: 0; width: 100%; height: 100%; overflow: hidden; background: transparent; }
body {
  position: relative; line-height: 1.2;
  font-family: "Google Sans Flex", system-ui, sans-serif; font-variation-settings: "ROND" 0;
  -webkit-font-smoothing: antialiased; text-rendering: geometricPrecision;
}
.tile { position: absolute; overflow: hidden; border-radius: var(--r); }
.fog {
  color: var(--on-fog); box-shadow: var(--fog-edge);
  background-image: var(--grain), var(--veil);
  background-size: 160px 160px, 100% 100%;
  background-repeat: repeat, no-repeat;
}
.fog .dim { color: var(--on-fog-2); }
.forest {
  color: var(--on-forest);
  background: linear-gradient(180deg, var(--forest-1), var(--forest-2));
  box-shadow: inset 0 1px 0 color-mix(in srgb, var(--on-forest) 8%, transparent),
    inset 0 0 0 1px color-mix(in srgb, var(--on-forest) 4%, transparent);
}
.forest .dim { color: var(--on-forest-2); }
.ico { display: block; fill: currentColor; flex: none; }
.t { position: absolute; white-space: nowrap; line-height: 1; }
.t i { display: inline-block; width: 0; height: 0; vertical-align: baseline; }
.t.cut { overflow: hidden; text-overflow: ellipsis; }
.t.wrap { white-space: normal; display: -webkit-box; -webkit-box-orient: vertical; overflow: hidden; line-height: 1.15; hyphens: auto; overflow-wrap: anywhere; }
.head { font-size: 12px; font-weight: 650; color: var(--fog-accent); }
.when { font-size: 12px; font-weight: 600; }
.when.soon { color: var(--soon); }
.dot { display: inline-block; width: 6px; height: 6px; border-radius: 50%; margin-right: 6px; vertical-align: 1px; }
.display { font-size: 52px; font-weight: 400; letter-spacing: -0.02em; font-variation-settings: "ROND" 0, "wdth" 92; margin-left: -0.04em; }
.display.mid { font-size: 36px; }
.title { font-size: 16px; font-weight: 600; }
.sub { font-size: 14px; font-weight: 400; }
.value { font-size: 22px; font-weight: 400; }
.tick { font-size: 11px; font-weight: 500; }
.mark { font-size: 11px; font-weight: 650; }
.button { display: grid; place-items: center; }
.sky { position: absolute; }
.forest .sky, .forest .line { color: var(--forest-accent); }
.fog .sky, .fog .line { color: var(--fog-accent); }
.glow { position: absolute; left: 50%; top: 50%; width: 60px; height: 60px; margin: -30px 0 0 -30px; border-radius: 50%;
  background: radial-gradient(circle, color-mix(in srgb, var(--fog-accent) 45%, transparent), transparent 70%); }
.forest .glow { background: radial-gradient(circle, color-mix(in srgb, var(--forest-accent) 45%, transparent), transparent 70%); }
.light.on .ico { color: var(--fog-accent); }
.forest.light.on .ico { color: var(--forest-accent); }
.chart { position: absolute; left: 0; top: 0; overflow: visible; }
.strip .day { position: absolute; top: 0; bottom: 0; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 4px; white-space: nowrap; }
.strip .name { font-size: 12px; font-weight: 600; }
.strip .hi { font-size: 14px; font-weight: 600; }
.art { display: block; flex: none; overflow: visible; color: var(--sun); }
.art.at { position: absolute; }
.art .sun, .art .moon, .art .bolt { fill: var(--sun); }
.art .cloud-top { stop-color: var(--cloud-top); }
.art .cloud-low { stop-color: var(--cloud-low); }
.art .back { fill: var(--cloud-back); }
.art .rain { fill: var(--rain); }
.art .snow { fill: var(--snow); }
.art .mist { fill: var(--mist); }
</style>
</head>
<body>
<script>
// Material Symbols Rounded, filled
const ICONS = {
  clear_day: 'M458.5-778.63Q450-787.25 450-800v-90q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v90q0 12.75-8.68 21.37-8.67 8.63-21.5 8.63-12.82 0-21.32-8.63ZM685-685q-9-9-9-21.1 0-12.1 9-20.9l63-64q9.07-9 21.53-9 12.47 0 21.47 9 9 9 9 21t-9 21l-64 64q-9 9-21 9t-21-9Zm115 235q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32 8.62-8.5 21.37-8.5h90q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5h-90ZM458.5-48.63Q450-57.25 450-70v-90q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v90q0 12.75-8.68 21.37-8.67 8.63-21.5 8.63-12.82 0-21.32-8.63ZM233-685l-64-63q-9-8.87-9-21.43 0-12.57 9.39-21.57 8.61-9 20.61-9t21 9l64 64q9 9 9 21t-9 21q-9.27 8-21.64 8-12.36 0-20.36-8Zm516 516-64-64q-9-8.8-9-20.9 0-12.1 9-21.1 8.25-8 20.63-8 12.37 0 21.37 8l65 63q9 9 8.63 21.6-.37 12.61-8.53 21.5-8.89 8.9-21.5 8.9-12.6 0-21.6-9ZM70-450q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32Q57.25-510 70-510h90q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5H70Zm99 280.61q-9-8.61-9-20.61t9-21l64-64q8.25-8 20.63-8 12.37 0 21.37 8.25 9 9 9 21.37 0 12.38-9 21.38l-63 63q-8.87 9-21.43 9-12.57 0-21.57-9.39ZM310-310q-70-70-70-170t70-170q70-70 170-70t170 70q70 70 70 170t-70 170q-70 70-170 70t-170-70Z',
  bedtime: 'M484-80q-84 0-157.5-32t-128-86.5Q144-253 112-326.5T80-484q0-132 77.5-238T361-868q17-5 31 5t12 27q-7 88 23.5 169.5T521-522q63 63 145 94t170 24q17-2 26.5 13t4.5 32q-40 125-145.5 202T484-80Z',
  rainy: 'M558-83q-11 5-23.5 1T517-97l-69-138q-5-11-1.5-23.5T461-276q11-5 23.5-1t17.5 15l69 138q5 11 1.5 23.5T558-83Zm240-1q-11 5-23.5 1T757-98l-69-138q-5-11-1.5-23.5T701-277q11-5 23.5-1t17.5 15l69 138q5 11 1.5 23.5T798-84Zm-480 0q-11 5-23.5 1.5T277-97l-69-138q-5-11-1-23.5t15-17.5q11-5 23.5-1.5T263-263l69 139q5 11 1 23t-15 17Zm-28-256q-87 0-148.5-61.5T80-550q0-79 56.5-141T277-759q32-56 84.5-88.5T480-880q91 0 152.5 57.5T708-680q79 4 125.5 53.5T880-510q0 70-49.5 120T710-340H290Z',
  weather_snowy: 'M231.5-221.64q-11.5-11.64-11.5-28.5t11.64-28.36q11.64-11.5 28.5-11.5t28.36 11.64q11.5 11.64 11.5 28.5t-11.64 28.36q-11.64 11.5-28.5 11.5t-28.36-11.64Zm120 130q-11.5-11.64-11.5-28.5t11.64-28.36q11.64-11.5 28.5-11.5t28.36 11.64q11.5 11.64 11.5 28.5T408.36-91.5Q396.72-80 379.86-80T351.5-91.64Zm120-130q-11.5-11.64-11.5-28.5t11.64-28.36q11.64-11.5 28.5-11.5t28.36 11.64q11.5 11.64 11.5 28.5t-11.64 28.36q-11.64 11.5-28.5 11.5t-28.36-11.64Zm240 0q-11.5-11.64-11.5-28.5t11.64-28.36q11.64-11.5 28.5-11.5t28.36 11.64q11.5 11.64 11.5 28.5t-11.64 28.36q-11.64 11.5-28.5 11.5t-28.36-11.64Zm-120 130q-11.5-11.64-11.5-28.5t11.64-28.36q11.64-11.5 28.5-11.5t28.36 11.64q11.5 11.64 11.5 28.5T648.36-91.5Q636.72-80 619.86-80T591.5-91.64ZM290-380q-86.86 0-148.43-61.52Q80-503.04 80-589.83 80-669 136.5-731 193-793 277-799q32-56 84.5-88.5T480.42-920q90.58 0 152.08 57.5Q694-805 708-720q79 4 125.5 53.5T880-550.38Q880-480 830.42-430 780.83-380 710-380H290Z',
  thunderstorm: 'M327-40q-10 0-15.5-8T309-65l27-75h-65q-4 0-6.5-3t-.5-7l41-115q2-7 7.5-11t13.5-4h61q8 0 12.5 6.5T401-259l-34 79h68q5 0 6.5 4t-1.5 8L346-47q-3 4-7 5.5T327-40Zm270-40q-10 0-15.5-8t-2.5-17l19-55h-67q-4 0-6.5-3t-.5-7l33-95q2-7 8-11t14-4h61q8 0 12.5 6.5T654-259l-26 59h66q5 0 7 4t-1 8L616-87q-1 1-19 7ZM290-340q-87 0-148.5-61.5T80-550q0-79 56.5-141T277-759q32-56 84.5-88.5T480-880q91 0 152.5 57.5T708-680q79 4 125.5 53.5T880-510q0 70-49.5 120T710-340H290Z',
  foggy: 'M720-205q-14 0-24.5-10.5T685-240q0-14 10.5-24.5T720-275q14 0 24.5 10.5T755-240q0 14-10.5 24.5T720-205ZM280-80q-14 0-24.5-10.5T245-115q0-14 10.5-24.5T280-150q14 0 24.5 10.5T315-115q0 14-10.5 24.5T280-80Zm-40-125q-14 0-24.5-10.5T205-240q0-14 10.5-24.5T240-275h360q14 0 24.5 10.5T635-240q0 14-10.5 24.5T600-205H240ZM400-80q-14 0-24.5-10.5T365-115q0-14 10.5-24.5T400-150h280q14 0 24.5 10.5T715-115q0 14-10.5 24.5T680-80H400ZM290-340q-87 0-148.5-61.5T80-550q0-79 56.5-141T277-759q32-56 84.5-88.5T480-880q91 0 152.5 57.5T708-680q79 4 125.5 53.5T880-510q0 70-49.5 120T710-340H290Z',
  weather_mix: 'M465-54.5Q450-69 450-89q0-10 3.5-18.5T464-123l26-24q5-4 10-4t10 4l26 24q7 7 10.5 15.5T550-89q0 20-15 34.5T500-40q-20 0-35-14.5ZM342-123q-8-8-8-17.5t8-17.5l76-76q8-8 17.5-8t17.5 8q8 8 8 17.5t-8 17.5l-77 77q-8 8-17 7.5t-17-8.5Zm267-50-31-31q-5-5-5-11t5-11l31-31q5-5 11-5t11 5l31 31q5 5 5 11t-5 11l-31 31q-5 5-11 5t-11-5Zm-307-31-31 31q-5 5-11 5t-11-5l-31-31q-5-5-5-11t5-11l31-31q5-5 11-5t11 5l31 31q5 5 5 11t-5 11Zm-12-136q-87 0-148.5-61.5T80-550q0-79 56.5-141T277-759q32-56 84.5-88.5T480-880q91 0 152.5 57.5T708-680q79 4 125.5 53.5T880-510q0 70-49.5 120T710-340H290Z',
  alarm: 'M512-450v-160q0-13-8.5-21.5T482-640q-13 0-21.5 8.5T452-610v172q0 6 2 11t7 10l118 118q9 9 21 9t21-9q9-9 9-21t-9-21L512-450ZM479-82q-74 0-139.5-28t-114-77q-48.5-49-77-114T120-441q0-74 28.5-139.5t77-114.5q48.5-49 114-77T479-800q74 0 139.5 28T733-695q49 49 77 114.5T838-441q0 75-28 140t-77 114q-49 49-114.5 77T479-82ZM71-688q-9-9-8.5-21t9.5-21l121-117q9-8 21.5-7.5T235-846q9 9 8.5 21t-9.5 21L113-687q-9 8-21.5 7.5T71-688Zm816 0q-8 8-20.5 8.5T845-687L724-804q-9-8-9.5-20.5T723-846q8-8 20.5-8.5T765-847l121 117q9 8 9.5 20.5T887-688Z',
  calendar_add_on: 'M700-200h-90q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32 8.62-8.5 21.37-8.5h90v-90q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v90h90q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5h-90v90q0 12.75-8.68 21.37-8.67 8.63-21.5 8.63-12.82 0-21.32-8.63Q700-97.25 700-110v-90Zm-520 40q-24 0-42-18t-18-42v-540q0-24 18-42t42-18h65v-28q0-13.6 9.2-22.8 9.2-9.2 22.8-9.2 14.02 0 23.51 9.2Q310-861.6 310-848v28h260v-28q0-13.6 9.2-22.8 9.2-9.2 22.8-9.2 14.03 0 23.51 9.2Q635-861.6 635-848v28h65q24 0 42 18t18 42v269q0 12.75-8.68 21.37-8.67 8.63-21.5 8.63-12.82 0-21.32-8.63-8.5-8.62-8.5-21.37v-79H180v350h290q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5H180Z',
  cloud: 'M251-160q-88 0-149.5-61.5T40-371q0-78 50-137t127-71q20-97 94-158.5T482-799q112 0 189 81.5T748-522v24q72-2 122 46.5T920-329q0 69-50 119t-119 50H251Z',
  cloud_off: 'M248-171q-88 0-148-59T40-377q0-80 50.5-134T217-577q2-14 6.5-31.5T236-640L91-785q-9-9-9-21t9-21q9-9 21-9t21 9l707 707q9 9 9 21t-9 21q-9 9-21.5 9T797-78l-94-93H248Zm606-31L316-733q36-29 77.5-42.5T478-789q111 0 190.5 79T748-520v21q72-1 122 45t50 117q0 35-16.5 73.5T854-202Z',
  event: 'M596.82-220Q556-220 528-248.18q-28-28.19-28-69Q500-358 528.18-386q28.19-28 69-28Q638-414 666-385.82q28 28.19 28 69Q694-276 665.82-248q-28.19 28-69 28ZM180-80q-24 0-42-18t-18-42v-620q0-24 18-42t42-18h65v-28q0-13.6 9.2-22.8 9.2-9.2 22.8-9.2 14.02 0 23.51 9.2Q310-861.6 310-848v28h340v-28q0-13.6 9.2-22.8 9.2-9.2 22.8-9.2 14.03 0 23.51 9.2Q715-861.6 715-848v28h65q24 0 42 18t18 42v620q0 24-18 42t-42 18H180Zm0-60h600v-430H180v430Z',
  lightbulb: 'M480-80q-34 0-57.5-23.5T399-161h162q0 34-23.5 57.5T480-80ZM348-223q-13 0-21.5-8.5T318-253q0-13 8.5-21.5T348-283h264q13 0 21.5 8.5T642-253q0 13-8.5 21.5T612-223H348Zm-25-121q-66-43-104.5-107.5T180-597q0-122 89-211t211-89q122 0 211 89t89 211q0 81-38 145.5T637-344H323Z',
  location_on: 'M479.75-100q-10.75 0-21.25-3.5T440-115q-42-38-91-87.5T258-309q-42-57-70-119t-28-124q0-150 96.5-239T480-880q127 0 223.5 89T800-552q0 62-28 124t-70 119q-42 57-91 106.5T520-115q-8 8-18.75 11.5t-21.5 3.5Zm.34-390q28.91 0 49.41-20.59 20.5-20.59 20.5-49.5t-20.59-49.41q-20.59-20.5-49.5-20.5t-49.41 20.59q-20.5 20.59-20.5 49.5t20.59 49.41q20.59 20.5 49.5 20.5Z',
};
const NOW = new Date(widget.now);
const pad = (n) => String(n).padStart(2, '0');
const DAYS = ['So', 'Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa'];
const hm = (d) => `${d.getHours()}:${pad(d.getMinutes())}`;
const dayStart = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate());
const dayDiff = (a, b) => Math.round((dayStart(a) - dayStart(b)) / 864e5);
const dayWord = (d) => {
  const n = dayDiff(d, NOW);
  return n === 0 ? 'Heute' : n === 1 ? 'Morgen' : DAYS[d.getDay()];
};
const parseTime = (text, allDay) => {
  if (allDay || /^\d{4}-\d{2}-\d{2}$/.test(text)) {
    const [y, m, d] = text.slice(0, 10).split('-').map(Number);
    return new Date(y, m - 1, d);
  }
  return new Date(text);
};
const esc = (text) => String(text ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);

// Each tile sits on the launcher's cells.
const W = widget.width, H = widget.height;
const G = widget.grid || {};
const KX = G.gapX && G.cellWidth ? G.gapX / G.cellWidth : 0.45;
const KY = G.gapY && G.cellHeight ? G.gapY / G.cellHeight : 0.45;
// Cells under 60 dp hold no tile.
const fewer = (n, length, k) => (n > 1 && length / (n + (n - 1) * k) < 60 ? fewer(n - 1, length, k) : n);
const COLS = fewer(Math.max(1, G.columns || Math.round((W + 30) / 96)), W, KX);
const ROWS = fewer(Math.max(1, G.rows || Math.round((H + 29) / 95)), H, KY);
const CW = W / (COLS + (COLS - 1) * KX), CH = H / (ROWS + (ROWS - 1) * KY);
const GX = CW * KX, GY = CH * KY;
const cell = (c, r, w = 1, h = 1) => ({ x: c * (CW + GX), y: r * (CH + GY), w: w * CW + (w - 1) * GX, h: h * CH + (h - 1) * GY, cols: w, rows: h });

const icon = (name, size, cls = '') =>
  `<svg class="ico ${cls}" viewBox="0 -960 960 960" width="${size}" height="${size}" aria-hidden="true"><path d="${ICONS[name]}"/></svg>`;

function act(el, action, label) {
  if (!action) return el;
  if (typeof action === 'string') {
    el.dataset.action = action;
  } else {
    el.dataset.action = action.action || 'intent';
    for (const [key, value] of Object.entries(action)) {
      if (key === 'action') continue;
      el.dataset[key] = typeof value === 'string' ? value : JSON.stringify(value);
    }
  }
  if (label) el.setAttribute('aria-label', label);
  return el;
}

function tile(rect, cls, action, label) {
  const el = document.createElement('div');
  el.className = 'tile ' + cls;
  Object.assign(el.style, { left: rect.x + 'px', top: rect.y + 'px', width: rect.w + 'px', height: rect.h + 'px' });
  act(el, action, label);
  document.body.append(el);
  return el;
}

// A tap area inside a tile.
function hit(rect, action, label, parent = document.body) {
  const el = document.createElement('div');
  el.className = 'hit';
  Object.assign(el.style, { position: 'absolute', left: rect.x + 'px', top: rect.y + 'px', width: rect.w + 'px', height: rect.h + 'px' });
  parent.append(el);
  return act(el, action, label);
}

function layout(table) {
  const key = `${Math.min(COLS, 4)}x${Math.min(ROWS, 4)}`;
  return table[key] || table['1x1'];
}

// Text is measured while building, so the font loads first.
function start(build) {
  addEventListener('DOMContentLoaded', () => {
    Promise.all([document.fonts.load('640 14px "Google Sans Flex"'), document.fonts.load('400 36px "Google Sans Flex"')])
      .catch(() => null)
      .then(() => { try { build(); } finally { widget.done(); } });
  });
}

const PAD = 16;
// Height of the digits of Google Sans Flex, in em.
const FIG = 0.728;
const ALARMS = { action: 'intent', intentAction: 'android.intent.action.SHOW_ALARMS' };
const CALENDAR = `url:content://com.android.calendar/time/${NOW.getTime()}`;
const MONTHS = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];
const WEEKDAYS = ['Sonntag', 'Montag', 'Dienstag', 'Mittwoch', 'Donnerstag', 'Freitag', 'Samstag'];
const join = (...parts) => parts.filter(Boolean).join(', ');
const deg = (v) => {
  const n = Math.round(v) || 0;
  return `${n < 0 ? '−' : ''}${Math.abs(n)}°`;
};

// Text with its first baseline at y; past `max` it ends in an ellipsis.
function text(parent, html, cls, x, y, opt = {}) {
  const { align = 'left', max, lines = 1 } = typeof opt === 'string' ? { align: opt } : opt;
  const s = document.createElement('span');
  s.className = 't ' + cls + (max ? (lines > 1 ? ' wrap' : ' cut') : '');
  s.innerHTML = '<i></i>' + html;
  if (max) s.style[lines > 1 ? 'width' : 'maxWidth'] = max + 'px';
  if (lines > 1) s.style.webkitLineClamp = lines;
  parent.append(s);
  const box = s.getBoundingClientRect();
  s.style.top = y - (s.firstChild.getBoundingClientRect().top - box.top) + 'px';
  s.style.left = (align === 'left' ? x : align === 'right' ? x - box.width : x - box.width / 2) + 'px';
  return s;
}

let HA = null;
function readHa() {
  if (!widget.homeAssistant) return;
  try {
    const data = JSON.parse(document.getElementById('ha').content.textContent);
    HA = data && typeof data === 'object' && !Array.isArray(data) ? data : null;
  } catch (error) {
    HA = null;
  }
}

const NEW_EVENT = { action: 'intent', intentAction: 'android.intent.action.INSERT', intentData: 'content://com.android.calendar/events' };

// Soon timed events first, then today's all-day ones, then the rest in order.
function agendaItems() {
  const list = (widget.events || []).map((e) => ({ ...e, s: parseTime(e.start, e.allDay), e: parseTime(e.end, e.allDay) }))
    .filter((e) => e.e > NOW).sort((a, b) => a.s - b.s);
  const soon = list.filter((e) => !e.allDay && e.s - NOW < 24 * 3600e3);
  const today = list.filter((e) => e.allDay && e.s <= NOW);
  const rest = list.filter((e) => !soon.includes(e) && !today.includes(e));
  return [...soon.slice(0, 1), ...today, ...soon.slice(1), ...rest];
}

const dayName = (d, long) => (long && dayDiff(d, NOW) > 1 ? WEEKDAYS[d.getDay()] : dayWord(d));
// Clock times only: the widget is not redrawn every minute.
function when(e, long) {
  if (e.allDay) return { text: dayDiff(e.s, NOW) <= 0 ? (long ? 'heute' : 'Heute') : dayName(e.s, long), soon: false };
  if (e.s <= NOW) {
    const ends = dayDiff(e.e, NOW);
    return { text: `${long ? 'läuft ' : ''}bis ${ends === 1 ? 'morgen ' : ends ? dayName(e.e, long) + ' ' : ''}${hm(e.e)}`, soon: true };
  }
  const today = dayDiff(e.s, NOW) === 0;
  return { text: today ? hm(e.s) : `${dayName(e.s, long)} ${hm(e.s)}`, soon: today && e.s - NOW <= 3600e3 };
}
const aria = (e) => join(e.title || 'Termin', when(e, true).text);
// Android keeps all-day events at midnight UTC.
const instant = (value, allDay) => {
  if (!allDay) return new Date(value).getTime();
  const [y, m, d] = value.slice(0, 10).split('-').map(Number);
  return Date.UTC(y, m - 1, d);
};
// Opens this one occurrence, not the whole series.
const openEvent = (e) => (e.id == null ? `url:content://com.android.calendar/time/${e.s.getTime()}` : { action: 'intent', intentAction: 'android.intent.action.VIEW',
  intentData: `content://com.android.calendar/events/${e.id}`, intentExtras: { beginTime: instant(e.start, e.allDay), endTime: instant(e.end, e.allDay) } });
const swatch = (e) => (/^#[0-9a-f]{6}$/i.test(e.color) ? `<span class="dot" style="background:${e.color}"></span>` : '');

function agenda(rect) {
  if (rect.cols < 2) {
    button(rect, {}, 'cal', CALENDAR, 'Kalender öffnen', icon('event', 24));
    return;
  }
  const items = widget.events == null ? null : agendaItems();
  const el = tile(rect, 'fog agenda');
  const width = rect.w - 2 * PAD, bottom = rect.h - PAD;
  // One row: just the next event.
  if (rect.rows < 2) {
    const e = items?.[0], w = e && when(e);
    const [small, big, action, label] = !items ? ['Kalender', 'Erlauben', 'url:ginko://permission/calendar', 'Termine anzeigen, Kalender erlauben']
      : !e ? ['Kalender', 'Keine Termine', NEW_EVENT, 'Keine Termine, neuer Termin'] : [swatch(e) + esc(w.text), esc(e.title || 'Termin'), openEvent(e), aria(e)];
    act(el, action, label);
    text(el, small, `when ${w?.soon ? 'soon' : 'dim'}`, PAD, rect.h / 2 - 3, { max: width });
    text(el, big, 'title', PAD, rect.h / 2 + 15, { max: width });
    return;
  }
  text(el, `${DAYS[NOW.getDay()]}, ${NOW.getDate()}. ${MONTHS[NOW.getMonth()]}`, 'head', PAD, PAD + FIG * 12, { max: width });
  let y = PAD + FIG * 12 + 30;
  if (!items) {
    act(el, 'url:ginko://permission/calendar', 'Termine anzeigen, Kalender erlauben');
    text(el, 'Kalender', 'when dim', PAD, y);
    text(el, 'Zugriff erlauben', 'title', PAD, y + 19, { max: width, lines: 2 });
    return;
  }
  if (!items.length) {
    act(el, NEW_EVENT, 'Keine Termine, neuer Termin');
    text(el, 'Keine Termine', 'title', PAD, y + 19, { max: width, lines: 2 });
    return;
  }
  // As many events as fit; a title may take two lines.
  const rows = [];
  for (const e of items) {
    const room = Math.floor((bottom - (y + 19)) / 18.4) + 1;
    if (room < 1) break;
    const w = when(e);
    text(el, swatch(e) + esc(w.text), `when ${w.soon ? 'soon' : 'dim'}`, PAD, y, { max: width });
    const t = text(el, esc(e.title || 'Termin'), 'title', PAD, y + 19, { max: width, lines: Math.min(2, room) });
    const last = y + 19 + (Math.round(t.offsetHeight / 18.4) - 1) * 18.4;
    rows.push({ e, top: y - 9, bottom: last + 4 });
    y = last + 29;
  }
  // Each event taps up to halfway to the next.
  rows.forEach((r, i) => {
    const top = i ? (rows[i - 1].bottom + r.top) / 2 : 0;
    const end = i < rows.length - 1 ? (r.bottom + rows[i + 1].top) / 2 : rect.h;
    hit({ x: 0, y: top, w: rect.w, h: end - top }, openEvent(r.e), aria(r.e), el);
  });
}

// Material Symbols in two or three colors.
let skyCount = 0;
const SPLIT = { rainy: -310, weather_snowy: -335, thunderstorm: -310, foggy: -308, weather_mix: -300 };
const LOWER = { rainy: 'rain', weather_snowy: 'snow', thunderstorm: 'bolt', foggy: 'mist', weather_mix: 'rain' };
function skyArt(condition, isDay, size) {
  const id = 'sky' + skyCount++;
  const P = ICONS;
  const light = isDay ? P.clear_day : P.bedtime, lightCls = isDay ? 'sun' : 'moon';
  const cloud = (t) => `<g transform="${t}"><path class="cloud" fill="url(#${id}c)" d="${P.cloud}"/></g>`;
  // A gap between a cloud and the shape behind it.
  const behind = (shape, t, cut) => `<mask id="${id}m" maskUnits="userSpaceOnUse" x="-100" y="-1060" width="1160" height="1160">` +
    `<rect x="-100" y="-1060" width="1160" height="1160" fill="#fff"/><g transform="${cut}"><path d="${P.cloud}" fill="#000" stroke="#000" stroke-width="${110}" stroke-linejoin="round"/></g></mask>` +
    `<g mask="url(#${id}m)"><g transform="${t}">${shape}</g></g>`;
  const glow = (cx, cy, r) => `<circle class="halo" cx="${cx}" cy="${cy}" r="${r}" fill="url(#${id}g)"/>`;
  const defs = `<defs><radialGradient id="${id}g"><stop offset="0" stop-color="currentColor" stop-opacity="0.34"/><stop offset="1" stop-color="currentColor" stop-opacity="0"/></radialGradient>` +
    `<linearGradient id="${id}c" x1="0" y1="-800" x2="0" y2="-160" gradientUnits="userSpaceOnUse"><stop offset="0" class="cloud-top"/><stop offset="1" class="cloud-low"/></linearGradient></defs>`;
  const kind = { clear: 'clear', 'mostly-clear': 'partly', 'partly-cloudy': 'partly', overcast: 'overcast', fog: 'foggy',
    drizzle: 'rainy', rain: 'rainy', showers: 'rainy', 'heavy-rain': 'rainy', 'freezing-rain': 'weather_mix',
    snow: 'weather_snowy', 'heavy-snow': 'weather_snowy', 'snow-showers': 'weather_snowy', thunderstorm: 'thunderstorm' }[condition] || 'overcast';
  let art = '', ink = '';
  if (kind === 'clear') {
    art = isDay ? glow(480, -480, 470) : glow(470, -470, 440);
    ink = `<path class="${lightCls}" d="${light}"/>`;
  } else if (kind === 'partly') {
    // Mirrored, so the moon's full side shows.
    const lt = isDay ? 'translate(330,-330) scale(0.66)' : 'translate(964,-350) scale(-0.66,0.66)', ct = 'translate(0,80) scale(0.84)';
    art = `<g transform="${lt}">${glow(480, -480, 470)}</g>`;
    ink = behind(`<path class="${lightCls}" d="${light}"/>`, lt, ct) + cloud(ct);
  } else if (kind === 'overcast') {
    const bt = 'translate(330,-250) scale(0.64)', ft = 'translate(0,80) scale(0.84)';
    ink = behind(`<path class="back" d="${P.cloud}"/>`, bt, ft) + cloud(ft);
  } else {
    const y = SPLIT[kind];
    ink = `<clipPath id="${id}t"><rect x="0" y="-960" width="960" height="${960 + y}"/></clipPath>` +
      `<clipPath id="${id}b"><rect x="0" y="${y}" width="960" height="${-y}"/></clipPath>` +
      `<path class="cloud" fill="url(#${id}c)" clip-path="url(#${id}t)" d="${P[kind]}"/><path class="${LOWER[kind]}" clip-path="url(#${id}b)" d="${P[kind]}"/>`;
  }
  return `<svg class="art" viewBox="0 -960 960 960" width="${size}" height="${size}" aria-hidden="true">${defs}${art}<g class="ink">${ink}</g></svg>`;
}

// Aligns the visible part of a drawing to `right` and `top`.
function corner(el, svg, right, top) {
  el.insertAdjacentHTML('beforeend', svg);
  const art = el.lastElementChild, k = art.width.baseVal.value / 960, b = art.querySelector('.ink').getBBox();
  art.classList.add('at');
  Object.assign(art.style, { left: right - (b.x + b.width) * k + 'px', top: top - (b.y + 960) * k + 'px' });
}

const forecast = () => 'url:https://www.google.com/search?q=' + encodeURIComponent(`wetter ${widget.weather.place}`);
// The coming 24 hours; a cached forecast can start hours ago.
const HOURS = (widget.weather?.hourly || []).map((h) => ({ t: new Date(h.time), temp: h.temperature }))
  .filter((h) => Number.isFinite(h.temp) && h.t > NOW - 3600e3).slice(0, 24);
const DAILY = (widget.weather?.daily || []).map((d) => ({ ...d, day: parseTime(d.date, true) }));
const today = () => DAILY.find((d) => dayDiff(d.day, NOW) === 0);

// Monotone cubic: the line never swings past a point.
function smooth(p) {
  const d = p.slice(1).map((q, i) => (q.y - p[i].y) / (q.x - p[i].x));
  const m = p.map((_, i) => (i === 0 ? d[0] : i === p.length - 1 ? d[i - 1] : d[i - 1] * d[i] <= 0 ? 0 : (d[i - 1] + d[i]) / 2));
  d.forEach((s, i) => {
    if (s === 0) { m[i] = 0; m[i + 1] = 0; return; }
    const a = m[i] / s, b = m[i + 1] / s, h = a * a + b * b;
    if (h > 9) { m[i] = (3 / Math.sqrt(h)) * a * s; m[i + 1] = (3 / Math.sqrt(h)) * b * s; }
  });
  return p.slice(1).reduce((path, q, i) => {
    const o = p[i], k = (q.x - o.x) / 3;
    return path + ` C${o.x + k},${o.y + m[i] * k} ${q.x - k},${q.y - m[i + 1] * k} ${q.x},${q.y}`;
  }, `M${p[0].x},${p[0].y}`);
}

// Radius of the dot that marks now.
const DOT = 3.5;
function chart(el, box, hours, detail) {
  const temps = hours.map((h) => h.temp);
  let lo = Math.min(...temps), hi = Math.max(...temps);
  // At least 6 degrees, so a calm day stays a calm line.
  if (hi - lo < 6) { const mid = (hi + lo) / 2; lo = mid - 3; hi = mid + 3; }
  const p = hours.map((h, i) => ({ x: box.x + (i / (hours.length - 1)) * box.w, y: box.y + box.h - ((h.temp - lo) / (hi - lo)) * box.h }));
  const path = smooth(p), floor = box.y + box.h + 12, id = 'fade' + Math.round(box.x + box.y);
  el.insertAdjacentHTML('beforeend', `<svg class="chart line" width="${el.offsetWidth}" height="${el.offsetHeight}" aria-hidden="true">` +
    `<defs><linearGradient id="${id}" x1="0" y1="${box.y}" x2="0" y2="${floor}" gradientUnits="userSpaceOnUse">` +
    `<stop offset="0" stop-color="currentColor" stop-opacity="0.26"/><stop offset="1" stop-color="currentColor" stop-opacity="0"/></linearGradient></defs>` +
    `<path d="${path} L${p[p.length - 1].x},${floor} L${p[0].x},${floor} Z" fill="url(#${id})"/>` +
    `<path d="${path}" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>` +
    `<circle cx="${p[0].x}" cy="${p[0].y}" r="${DOT}" fill="currentColor"/></svg>`);
  if (!detail) return;
  const top = temps.indexOf(Math.max(...temps)), low = temps.indexOf(Math.min(...temps));
  const mark = (i, below) => {
    const s = text(el, deg(temps[i]), 'mark', p[i].x, below ? p[i].y + 15 : p[i].y - 7, 'center');
    const w = s.offsetWidth;
    s.style.left = Math.max(PAD, Math.min(p[i].x - w / 2, el.offsetWidth - PAD - w)) + 'px';
  };
  if (Math.round(temps[top]) !== Math.round(temps[low])) { mark(top, false); mark(low, true); }
  for (let i = 0; i < hours.length; i += 6) {
    const [x, align] = i === 0 ? [PAD, 'left'] : i === hours.length - 1 ? [el.offsetWidth - PAD, 'right'] : [p[i].x, 'center'];
    text(el, String(hours[i].t.getHours()), 'tick dim', x, detail.ticks, align);
  }
}

function weather(rect, opt) {
  const w = widget.weather;
  const el = tile(rect, `${opt.skin || 'fog'} weather`);
  if (!w?.current) {
    const [glyph, more, action, label] = widget.location ? ['cloud_off', 'Keine Daten', 'refresh', 'Wetter neu laden']
      : ['location_on', 'Ort wählen', 'url:ginko://settings/location', 'Ort für das Wetter wählen'];
    act(el, action, label);
    if (rect.cols < 2) {
      el.classList.add('button');
      el.innerHTML = icon(glyph, 24, 'dim');
      return;
    }
    if (rect.rows >= 2) {
      el.insertAdjacentHTML('beforeend', icon(glyph, 36, 'sky dim'));
      Object.assign(el.lastElementChild.style, { left: PAD - 2 + 'px', top: PAD - 2 + 'px' });
    }
    const y = rect.rows < 2 ? rect.h / 2 - 3 : rect.h - PAD - 20;
    text(el, 'Wetter', 'title', PAD, y);
    text(el, more, 'sub dim', PAD, y + (rect.rows < 2 ? 18 : 20));
    return;
  }
  const cur = w.current, day = today();
  const range = day && `${deg(day.max)} / ${deg(day.min)}`;
  act(el, forecast(), join('Wetter', cur.label, deg(cur.temperature), day && `heute bis ${deg(day.max)}, nachts ${deg(day.min)}`));
  if (rect.cols < 2) {
    text(el, deg(cur.temperature), 'value', rect.w / 2, (rect.h + FIG * 22) / 2, 'center');
    return;
  }
  if (rect.rows < 2) {
    // One row: the temperature and the next twelve hours.
    const t = text(el, deg(cur.temperature), 'display mid', PAD, (rect.h + FIG * 36) / 2);
    const left = PAD + t.offsetWidth + 20;
    if (HOURS.length >= 6 && rect.w - PAD - left >= 48) chart(el, { x: left, y: 22, w: rect.w - PAD - 1 - left, h: rect.h - 44 }, HOURS.slice(0, 13));
    return;
  }
  const base = PAD + FIG * 52;
  text(el, deg(cur.temperature), 'display', PAD, base);
  corner(el, skyArt(cur.condition, cur.isDay, 42), rect.w - PAD, PAD);
  const ticks = rect.h - PAD;
  if (HOURS.length >= 6) {
    const y = base + 14 + 15, bottom = ticks - 8 - 6 - 15;
    // Whole steps of six hours, so the hours reach from edge to edge.
    const span = Math.min(18, Math.floor((HOURS.length - 1) / 6) * 6) || HOURS.length - 1;
    chart(el, { x: PAD + DOT, y, w: rect.w - 2 * PAD - DOT - 1, h: bottom - y }, HOURS.slice(0, span + 1), { ticks });
    return;
  }
  text(el, cur.label || 'Wetter', 'title', PAD, ticks - 20);
  if (range) text(el, range, 'sub dim', PAD, ticks);
}

// The days from tomorrow on, one per column.
const AHEAD = DAILY.filter((d) => dayDiff(d.day, NOW) > 0);
function column(el, rect, i, html) {
  const c = document.createElement('div');
  c.className = 'day';
  c.innerHTML = html;
  el.append(c);
  const w = c.getBoundingClientRect().width;
  const at = cell(Math.round(rect.x / (CW + GX)) + i, 0);
  const x = at.x + at.w / 2 - rect.x - w / 2;
  c.style.left = Math.max(12, Math.min(x, rect.w - 12 - w)) + 'px';
}

function days(rect) {
  const list = AHEAD.slice(0, rect.cols);
  if (!list.length) return;
  const el = tile(rect, 'fog strip', forecast(),
    join('Wetter', ...list.map((d) => [WEEKDAYS[d.day.getDay()], d.label, deg(d.max)].filter(Boolean).join(' '))));
  list.forEach((d, i) => column(el, rect, i, `<span class="name dim">${DAYS[d.day.getDay()]}</span>` +
    `${skyArt(d.condition, true, 22)}<span class="hi">${deg(d.max)}</span>`));
}

function button(rect, opt, cls, action, label, html) {
  const el = tile(rect, `${opt.skin || 'fog'} button ${cls}`, action, label);
  el.innerHTML = html;
  return el;
}

function alarm(rect, opt) {
  const next = widget.nextAlarm ? new Date(widget.nextAlarm) : null;
  const label = next ? join('Wecker', dayDiff(next, NOW) > 1 ? WEEKDAYS[next.getDay()] : dayWord(next), hm(next)) : 'Wecker stellen';
  button(rect, opt, 'alarm', ALARMS, label, icon('alarm', 24, next ? '' : 'dim'));
}

function addEvent(rect, opt) {
  button(rect, opt, 'add', { action: 'intent', intentAction: 'android.intent.action.INSERT', intentData: 'content://com.android.calendar/events' },
    'Neuer Termin', icon('calendar_add_on', 24));
}

// All lights off, then back on; without Home Assistant a new event.
function light(rect, opt) {
  if (!HA) return addEvent(rect, opt);
  const state = ['on', 'restore'].includes(HA.lights) ? HA.lights : 'off';
  const [action, label] = {
    on: [{ action: 'ha:light.turn_off', entity: 'all' }, 'Alle Lichter aus'],
    restore: [{ action: 'ha:scene.turn_on', entity: 'scene.ginko_lights_before' }, 'Licht wieder an'],
    off: ['app:io.homeassistant.companion.android', 'Home Assistant öffnen'],
  }[state];
  button(rect, opt, `light ${state}`, action, label,
    (state === 'on' ? '<span class="glow"></span>' : '') + icon('lightbulb', 24, state === 'off' ? 'dim' : ''));
}

const TILES = { agenda, weather, days, alarm, light };
const LAYOUTS = {
  '1x1': [['weather', 0, 0]],
  '2x1': [['weather', 0, 0, 2, 1]],
  '3x1': [['agenda', 0, 0, 2, 1], ['weather', 2, 0]],
  '4x1': [['agenda', 0, 0, 2, 1], ['weather', 2, 0, 2, 1]],
  '1x2': [['weather', 0, 0], ['agenda', 0, 1]],
  '2x2': [['weather', 0, 0, 2, 2]],
  '3x2': [['agenda', 0, 0, 2, 2], ['weather', 2, 0], ['alarm', 2, 1]],
  '4x2': [['agenda', 0, 0, 2, 2], ['weather', 2, 0, 2, 2]],
  '1x3': [['weather', 0, 0], ['alarm', 0, 1], ['light', 0, 2]],
  '2x3': [['weather', 0, 0, 2, 2], ['alarm', 0, 2], ['light', 1, 2]],
  '3x3': [['agenda', 0, 0, 2, 2], ['weather', 2, 0], ['alarm', 2, 1], ['light', 2, 2, 1, 1, { skin: 'forest' }]],
  '4x3': [['agenda', 0, 0, 2, 2], ['weather', 2, 0, 2, 2], ['alarm', 2, 2], ['light', 3, 2]],
  '1x4': [['weather', 0, 0], ['agenda', 0, 1], ['alarm', 0, 2], ['light', 0, 3, 1, 1, { skin: 'forest' }]],
  '2x4': [['agenda', 0, 0, 2, 2], ['weather', 0, 2, 2, 2]],
  '3x4': [['agenda', 0, 0, 2, 2], ['alarm', 2, 0], ['light', 2, 1, 1, 1, { skin: 'forest' }], ['weather', 0, 2, 3, 2]],
  '4x4': [['agenda', 0, 0, 2, 2], ['weather', 2, 0, 2, 2], ['days', 0, 2, 4, 1], ['alarm', 2, 3], ['light', 3, 3]],
};

start(() => {
  readHa();
  for (const [name, c, r, w = 1, h = 1, opt = {}] of layout(LAYOUTS)) TILES[name](cell(c, r, w, h), opt);
});
</script>
<template id="ha">
{%- set ns = namespace(on=false) -%}
{%- for s in states.light if s.state == 'on' and 'entity_id' not in s.attributes and not s.attributes.get('is_hue_group') -%}
  {%- set ns.on = true -%}
{%- endfor -%}
{{ {'lights': 'on' if ns.on else 'restore' if state_attr('scene.ginko_lights_before', 'entity_id') else 'off'} | tojson }}
</template>
</body>
</html>
```

</details>

<br>

`widget` has the time, the widget's size, the language, battery, and next alarm, plus the weather and your events once you allow them. `data-action` makes an element tappable. Everything else is in the [template format](docs/WIDGET-FORMAT.md).

</details>
<details>
<summary><b>Requirements</b></summary>

<br>

Android 12 or newer. Home Assistant is optional and needs an admin account.

</details>
<details>
<summary><b>Installation</b></summary>

<br>

Download the APK from the [latest release](https://github.com/hazymorning/Ginko/releases/latest) and install it. After that, you can update right from the app's settings.

</details>
<details>
<summary><b>Privacy</b></summary>

<br>

Ginko connects to Open-Meteo for the weather and place search, to your Home Assistant, to GitHub to check for updates, and to the hosts you allow a template to use. Templates only get your location, calendar, or Home Assistant data after you allow it. There are no ads and nothing is tracked. More in [PRIVACY.md](docs/PRIVACY.md).

</details>
<details>
<summary><b>Security</b></summary>

<br>

Templates run JavaScript and can open other apps, so only import ones you trust. Home Assistant actions ask before they run until you allow them, and locks, alarms, and garage doors always ask. Your Home Assistant login is stored encrypted on your phone, and only official Ginko updates can be installed.

</details>
<details>
<summary><b>License</b></summary>

<br>

Ginko is free and open source under GPL-3.0.

</details>

<br><sub>If you like this app, a star is appreciated :)</sub>
