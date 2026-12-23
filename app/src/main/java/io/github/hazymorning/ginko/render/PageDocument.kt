package io.github.hazymorning.ginko.render

import io.github.hazymorning.ginko.sources.WidgetData
import io.github.hazymorning.ginko.template.SourceElements
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Head block goes before all template content so it runs first. */
object PageDocument {
    const val BRIDGE_NAME = "ginkoBridge"

    // Atomic: a comment ends at its first "-->"; backtracking into the comments takes exponential time in ICU.
    private val leadingDoctype =
        Regex("""\A(?>\s*(?:<!--[\s\S]*?-->\s*)*)<!doctype\s[^>]*>""", RegexOption.IGNORE_CASE)

    fun compose(
        template: String,
        device: DeviceData,
        size: WidgetSize,
        dark: Boolean,
        async: Boolean,
        cssVariables: Map<String, String>,
        token: Long,
        permissions: RenderPermissions = RenderPermissions(),
        inspect: Boolean = false,
        data: WidgetData = WidgetData.NONE,
        homeAssistant: Boolean = false,
        gridCells: GridCells? = null,
    ): String {
        val source = PageGuard.markup(template.removePrefix(BYTE_ORDER_MARK))
        val head =
            headBlock(device, size, dark, async, cssVariables, token, permissions, inspect, data, homeAssistant, gridCells)
        val doctype = leadingDoctype.find(source)
        return if (doctype == null) {
            "<!DOCTYPE html>$head$source"
        } else {
            source.substring(0, doctype.range.last + 1) + head + source.substring(doctype.range.last + 1)
        }
    }

    private fun headBlock(
        device: DeviceData,
        size: WidgetSize,
        dark: Boolean,
        async: Boolean,
        cssVariables: Map<String, String>,
        token: Long,
        permissions: RenderPermissions,
        inspect: Boolean,
        data: WidgetData,
        homeAssistant: Boolean,
        gridCells: GridCells?,
    ): String {
        val variables = cssVariables.entries.joinToString(";") { (name, value) -> "$name:$value" }
        val config =
            buildJsonObject {
                put("token", token)
                put("async", async)
                put("inspect", inspect)
                put(
                    "widget",
                    buildJsonObject {
                        put("now", device.now)
                        put("locale", device.locale)
                        put(
                            "battery",
                            buildJsonObject {
                                put("level", device.batteryLevel)
                                put("charging", device.charging)
                            },
                        )
                        put("nextAlarm", device.nextAlarm?.let(::JsonPrimitive) ?: JsonNull)
                        put("dark", dark)
                        put("width", size.widthDp)
                        put("height", size.heightDp)
                        put("grid", gridJson(gridCells ?: device.grid.cells(size)))
                        put("location", data.location)
                        put("weather", data.weather)
                        put("events", data.events)
                        put("homeAssistant", homeAssistant)
                    },
                )
            }
        // Escaped so no value can close the script element.
        val json = config.toString().replace("<", "\\u003c")
        // Duplicates the CSP header for WebViews that ignore it.
        val policy = PageRequests.contentSecurityPolicy(permissions)
        return "<meta charset=\"utf-8\"><meta http-equiv=\"Content-Security-Policy\" content=\"$policy\">" +
            "<style>$FONT_FACE:root{$variables}</style><script>${BOOTSTRAP.replace("__CONFIG__", json)}</script>"
    }

    private fun gridJson(cells: GridCells) = buildJsonObject {
        put("columns", cells.columns)
        put("rows", cells.rows)
        put("cellWidth", tenths(cells.cellWidth))
        put("cellHeight", tenths(cells.cellHeight))
        put("gapX", tenths(cells.gapX))
        put("gapY", tenths(cells.gapY))
    }

    private fun tenths(dp: Float): Double = (dp * 10).roundToInt() / 10.0

    private const val BYTE_ORDER_MARK = "\uFEFF"

    const val FONT_FACE =
        "@font-face{font-family:\"Google Sans Flex\";" +
            "src:url(\"/assets/fonts/google-sans-flex.woff2\") format(\"woff2\");" +
            "font-weight:1 1000;font-stretch:25% 151%;font-style:normal;font-display:block}"

    private const val MARKER = SourceElements.MARKER

    private const val MAX_NODES = 400

    private const val MAX_TEXTS = 2000

    /** Font size at which glyphs are measured: up to 256px, their bounds are exact to the pixel. */
    private const val SAMPLE_PX = 256

    /** Share of the font size a line may lose unnoticed, like the overshoot of round letters. */
    private const val CUT_SHARE = 0.02

    /** Characters per cut line whose own glyphs are measured. */
    private const val MAX_LINE_PROBES = 400

    /** Time the cut-off check may take; past it, the warning names the sides found so far. */
    private const val CUT_CHECK_MILLIS = 100

    private val BOOTSTRAP =
        """
        (() => {
          'use strict';
          const config = __CONFIG__;
          const bridge = window.$BRIDGE_NAME;
          // Size the template scripts saw; the app reloads on a mismatch.
          const viewport = { width: innerWidth, height: innerHeight };
          const blocked = new Set();
          document.addEventListener('securitypolicyviolation', (event) => { blocked.add(event.blockedURI); });
          let reported = false;
          const nextFrame = () => new Promise((resolve) => requestAnimationFrame(() => resolve()));
          const OPEN = { left: -Infinity, top: -Infinity, right: Infinity, bottom: Infinity };
          const meet = (a, b) => ({
            left: Math.max(a.left, b.left),
            top: Math.max(a.top, b.top),
            right: Math.min(a.right, b.right),
            bottom: Math.min(a.bottom, b.bottom),
          });
          const BLOCKS = ['block', 'inline-block', 'list-item', 'flow-root', 'table-cell', 'table-caption', '-webkit-box'];
          const ATOMIC = ['inline-block', 'inline-flex', 'inline-grid', 'inline-table'];
          const SIDES = ['left', 'top', 'right', 'bottom'];
          // Font widths the canvas takes, which it names only by keyword.
          const WIDTHS = {
            'ultra-condensed': 50, 'extra-condensed': 62.5, condensed: 75, 'semi-condensed': 87.5, normal: 100,
            'semi-expanded': 112.5, expanded: 125, 'extra-expanded': 150, 'ultra-expanded': 200,
          };
          // Characters that may be drawn as color emoji.
          const PICTURE = /[\p{Extended_Pictographic}\p{Regional_Indicator}\ufe0f\u20e3]/u;
          // What is drawn as one character: a flag, or a code point with its marks, joined to others by
          // zero-width joiners.
          const CLUSTER = /\p{Regional_Indicator}{2}|.[\p{M}\p{Emoji_Modifier}]*(?:\u200d.[\p{M}\p{Emoji_Modifier}]*)*/gsu;
          // Sides on which visible text runs past the widget's edge or is cut by a clipping box.
          function cutSides() {
            const EDGE = 1;
            const deadline = performance.now() + $CUT_CHECK_MILLIS;
            const visual = window.visualViewport;
            const view = { left: 0, top: 0, right: visual ? visual.width : innerWidth, bottom: visual ? visual.height : innerHeight };
            const root = document.documentElement;
            const styles = new Map();
            const style = (el) => {
              let computed = styles.get(el);
              if (!computed) {
                computed = getComputedStyle(el);
                styles.set(el, computed);
              }
              return computed;
            };
            const px = (value) => parseFloat(value) || 0;
            const set = (value) => Boolean(value) && value !== 'none' && value !== 'auto';
            // Shared more than a pixel in both directions.
            const overlaps = (a, b) => Math.min(a.right, b.right) - Math.max(a.left, b.left) > EDGE &&
              Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top) > EDGE;
            // A clipping box that covers the whole widget cuts like the widget's edge.
            const covers = (box) => box.left <= view.left + EDGE && box.top <= view.top + EDGE &&
              box.right >= view.right - EDGE && box.bottom >= view.bottom - EDGE;
            // Text farther out than the widget's own size is parked there on purpose.
            const near = (box) => box.right > view.left - view.right && box.left < 2 * view.right &&
              box.bottom > view.top - view.bottom && box.top < 2 * view.bottom;
            // How far transforms and zoom scale the lengths in an element's style.
            const scaleOf = (el, box) => ({
              x: el.offsetWidth ? box.width / el.offsetWidth : 1,
              y: el.offsetHeight ? box.height / el.offsetHeight : 1,
            });
            const holdsFixed = (s) => set(s.transform) || set(s.translate) || set(s.rotate) || set(s.scale) ||
              set(s.perspective) || set(s.filter) || set(s.backdropFilter) ||
              (Boolean(s.containerType) && s.containerType !== 'normal') ||
              /paint|layout|strict|content/.test(s.contain) || /transform|perspective|filter/.test(s.willChange);
            const containerOf = (el) => {
              const position = style(el).position;
              let parent = el.parentElement;
              if (position === 'fixed') {
                while (parent && !holdsFixed(style(parent))) parent = parent.parentElement;
              } else if (position === 'absolute') {
                while (parent && style(parent).position === 'static' && !holdsFixed(style(parent))) {
                  parent = parent.parentElement;
                }
              }
              return parent;
            };
            // The items of a computed list, such as the images of a mask.
            const items = (value) => {
              const found = [];
              let depth = 0;
              let from = 0;
              for (let i = 0; i < value.length; i++) {
                if (value[i] === '(') depth++;
                else if (value[i] === ')') depth--;
                else if (value[i] === ',' && depth === 0) {
                  found.push(value.slice(from, i).trim());
                  from = i + 1;
                }
              }
              return found.concat(value.slice(from).trim());
            };
            const opacity = (color) => {
              const alpha = /(?:\/|^rgba\((?:[^,]*,){3})\s*([\d.]+)(%?)\s*\)$/.exec(color);
              return alpha ? parseFloat(alpha[1]) / (alpha[2] ? 100 : 1) : 1;
            };
            // Sides toward which a linear gradient ends nearly transparent.
            const fadesOf = (image) => {
              const gradient = /^(-webkit-)?linear-gradient\((.*)\)$/.exec(image);
              if (!gradient) return [];
              const legacy = Boolean(gradient[1]);
              const stops = items(gradient[2]);
              let x = 0;
              let y = 1;
              if (/^(to |in |left|right|top|bottom|-?[\d.]+deg)/.test(stops[0])) {
                const direction = stops.shift().replace(/(^| )in .*/, '');
                if (direction.endsWith('deg')) {
                  // The prefixed syntax counts its angle counterclockwise from the right.
                  const angle = parseFloat(direction) * Math.PI / 180;
                  x = legacy ? Math.cos(angle) : Math.sin(angle);
                  y = legacy ? -Math.sin(angle) : -Math.cos(angle);
                } else if (direction) {
                  // The prefixed syntax names the side the gradient starts at.
                  const toward = (side) => (direction.includes(side) ? (legacy ? -1 : 1) : 0);
                  x = toward('right') - toward('left');
                  y = toward('bottom') - toward('top');
                }
              }
              const colors = stops.map((stop) => (/^[a-z-]+\([^()]*\)/.exec(stop) || [''])[0])
                .filter((color) => color && !/^(calc|min|max|clamp)\(/.test(color));
              if (colors.length < 2) return [];
              // The sides a direction points to, give or take 67.5 degrees.
              const ends = (dx, dy) => SIDES.filter((side, i) => [-dx, -dy, dx, dy][i] > 0.38);
              return (opacity(colors[colors.length - 1]) < 0.25 ? ends(x, y) : [])
                .concat(opacity(colors[0]) < 0.25 ? ends(-x, -y) : []);
            };
            // Sides on which a mask fades the content out: those all its images fade toward, or any one if they
            // intersect.
            const fadedOf = (s) => {
              const fades = items(s.maskImage || s.webkitMaskImage).map(fadesOf);
              const any = /intersect|source-in|destination-in/.test(s.maskComposite || s.webkitMaskComposite);
              return SIDES.filter((side) => (any ? fades.some((f) => f.includes(side)) :
                fades.every((f) => f.includes(side))));
            };
            // clip: what shows of the element's content; inner: the same without boxes that cover the widget;
            // keep: past it, a mask fades text out on purpose; boxes: the clipping boxes, innermost last;
            // collapsed: a clipping box too small to show anything hides the content on purpose.
            const states = new Map();
            const inside = (el) => {
              let state = states.get(el);
              if (state) return state;
              const container = containerOf(el);
              state = container ? inside(container) :
                { clip: OPEN, inner: OPEN, keep: OPEN, boxes: [], collapsed: false };
              const s = style(el);
              if (el !== root && s.display !== 'inline' && s.display !== 'contents') {
                // The body's overflow belongs to the viewport while the root's is visible.
                const viewports = el === document.body && style(root).overflowX === 'visible' &&
                  style(root).overflowY === 'visible';
                const contained = /paint|strict|content/.test(s.contain);
                const x = contained || (!viewports && s.overflowX !== 'visible');
                const y = contained || (!viewports && s.overflowY !== 'visible');
                const shaped = set(s.clipPath) || (set(s.clip) && (s.position === 'absolute' || s.position === 'fixed'));
                const masked = set(s.maskImage) || set(s.webkitMaskImage);
                if (x || y || shaped || masked) {
                  const box = el.getBoundingClientRect();
                  const scale = scaleOf(el, box);
                  // How far inside its border box an edge clips: overflow: clip paints out to overflow-clip-margin.
                  const inset = (overflow, border, padding, factor) => {
                    let margin = 0;
                    if (overflow === 'clip' && !contained) {
                      const parts = (s.overflowClipMargin || '').split(' ');
                      margin = px(parts[parts.length - 1]);
                      if (parts[0] === 'content-box') margin -= px(padding);
                      if (parts[0] === 'border-box') margin += px(border);
                    }
                    return (px(border) - margin) * factor;
                  };
                  let edges = {
                    left: x ? box.left + inset(s.overflowX, s.borderLeftWidth, s.paddingLeft, scale.x) : -Infinity,
                    top: y ? box.top + inset(s.overflowY, s.borderTopWidth, s.paddingTop, scale.y) : -Infinity,
                    right: x ? box.right - inset(s.overflowX, s.borderRightWidth, s.paddingRight, scale.x) : Infinity,
                    bottom: y ? box.bottom - inset(s.overflowY, s.borderBottomWidth, s.paddingBottom, scale.y) : Infinity,
                  };
                  // Shapes and masks clip at the border box.
                  if (shaped || masked) edges = meet(edges, box);
                  const fade = Object.assign({}, OPEN);
                  for (const side of masked ? fadedOf(s) : []) fade[side] = box[side];
                  state = {
                    clip: meet(state.clip, edges),
                    inner: covers(edges) ? state.inner : meet(state.inner, edges),
                    keep: meet(state.keep, fade),
                    boxes: state.boxes.concat({ el, edges }),
                    collapsed: state.collapsed || edges.right - edges.left <= 2 || edges.bottom - edges.top <= 2,
                  };
                }
              }
              states.set(el, state);
              return state;
            };
            // Text past an ellipsis ends on purpose. Only the block that holds the text draws one, and an
            // inline block that reaches past it is hidden whole.
            const ellipsisOf = (el) => {
              for (let block = el; block; block = block.parentElement) {
                const s = style(block);
                if (s.display === 'inline' || s.display === 'contents') continue;
                if (BLOCKS.includes(s.display) && s.textOverflow !== 'clip' && s.overflowX !== 'visible') {
                  const box = block.getBoundingClientRect();
                  const scale = scaleOf(block, box).x;
                  return {
                    left: box.left + (px(s.borderLeftWidth) + px(s.paddingLeft)) * scale,
                    top: -Infinity,
                    right: box.right - (px(s.borderRightWidth) + px(s.paddingRight)) * scale,
                    bottom: Infinity,
                  };
                }
                if (!ATOMIC.includes(s.display)) return OPEN;
              }
              return OPEN;
            };
            const shows = (el) => {
              if (typeof el.checkVisibility === 'function') {
                return el.checkVisibility({
                  opacityProperty: true, visibilityProperty: true, checkOpacity: true, checkVisibilityCSS: true,
                });
              }
              if (style(el).visibility !== 'visible') return false;
              for (let up = el; up; up = up.parentElement) if (style(up).opacity === '0') return false;
              return true;
            };
            // The text as drawn: text-transform changes its letters, as the element's language has it.
            const casedOf = (s, el) => {
              const transform = s.textTransform;
              if (!/uppercase|lowercase|capitalize/.test(transform)) return (text) => text;
              let locale;
              try {
                locale = Intl.getCanonicalLocales(el.closest('[lang]')?.lang || [])[0];
              } catch {
                // An invalid language tag keeps the default case mapping.
              }
              const upper = (text) => text.toLocaleUpperCase(locale);
              if (transform.includes('uppercase')) return upper;
              if (transform.includes('lowercase')) return (text) => text.toLocaleLowerCase(locale);
              const word = /(^|[^\p{L}\p{N}\p{M}'\u2019_])(\p{L})/gu;
              return (text) => text.replace(word, (all, before, letter) => before + upper(letter));
            };
            // A line's box spans the font's ascent and descent and every glyph's advance; the ink is often smaller.
            const context = document.createElement('canvas').getContext('2d');
            const pens = new Map();
            // Sets the canvas to the element's font at the sample size; false if the canvas cannot draw it.
            const penOf = (s) => {
              const key = [s.fontStyle, s.fontWeight, s.fontStretch, s.fontFamily].join(' ');
              let pen = pens.get(key);
              if (pen === undefined) {
                const font = (s.fontStyle === 'normal' ? '' : 'italic ') + s.fontWeight + ' ' + $SAMPLE_PX + 'px ' +
                  s.fontFamily;
                context.font = '1px serif';
                context.font = font;
                const width = px(s.fontStretch) || 100;
                const nearest = (a, b) => (Math.abs(WIDTHS[b] - width) < Math.abs(WIDTHS[a] - width) ? b : a);
                pen = context.font === '1px serif' ? null : { font, stretch: Object.keys(WIDTHS).reduce(nearest) };
                pens.set(key, pen);
              }
              if (!pen) return false;
              context.font = pen.font;
              context.fontStretch = pen.stretch;
              context.fontVariantCaps = s.fontVariantCaps;
              context.direction = 'ltr';
              context.textAlign = 'left';
              return true;
            };
            // Color emoji are pictures that paint less than their box: their ink is read from their pixels, drawn at
            // half the sample size with a pixel to spare around the box. Null if they paint nothing.
            const painted = new Map();
            let paint;
            const pictureOf = (cluster) => {
              const key = context.font + ' ' + cluster;
              if (painted.has(key)) return painted.get(key);
              const box = context.measureText(cluster);
              let ink = {
                ascent: box.actualBoundingBoxAscent,
                descent: box.actualBoundingBoxDescent,
                left: box.actualBoundingBoxLeft,
                right: box.actualBoundingBoxRight,
                width: box.width,
              };
              paint = paint || document.createElement('canvas').getContext('2d', { willReadFrequently: true });
              if (paint) {
                // The pen position and the size of the canvas, in its pixels.
                const x = ink.left / 2 + 1;
                const y = ink.ascent / 2 + 1;
                const width = Math.ceil(x + ink.right / 2 + 1);
                const height = Math.ceil(y + ink.descent / 2 + 1);
                paint.canvas.width = width;
                paint.canvas.height = height;
                paint.scale(0.5, 0.5);
                paint.font = context.font;
                paint.fillText(cluster, 2 * x, 2 * y);
                const pixels = new Uint32Array(paint.getImageData(0, 0, width, height).data.buffer);
                const row = (index) => pixels.subarray(index * width, (index + 1) * width);
                let top = 0;
                let bottom = height;
                while (top < bottom && !row(top).some(Boolean)) top++;
                while (bottom > top && !row(bottom - 1).some(Boolean)) bottom--;
                let left = width;
                let right = 0;
                for (let index = top; index < bottom; index++) {
                  const pixel = row(index);
                  const start = pixel.findIndex(Boolean);
                  if (start < 0) continue;
                  let end = width;
                  while (!pixel[end - 1]) end--;
                  left = Math.min(left, start);
                  right = Math.max(right, end);
                }
                ink = top === bottom ? null : {
                  ascent: 2 * (y - top),
                  descent: 2 * (bottom - y),
                  left: 2 * (x - left),
                  right: 2 * (right - x),
                  width: box.width,
                };
              }
              painted.set(key, ink);
              return ink;
            };
            // The first or last character of a text as drawn, which is shorter than 32 code units; null if it draws
            // nothing.
            const glyphOf = (text, last, exact) => {
              const clusters = (last ? text.slice(-32) : text.slice(0, 32)).match(CLUSTER);
              const cluster = clusters[last ? clusters.length - 1 : 0];
              if (exact && PICTURE.test(cluster)) return pictureOf(cluster);
              const m = context.measureText(cluster);
              return { left: m.actualBoundingBoxLeft, right: m.actualBoundingBoxRight, width: m.width };
            };
            // How far a text's ink reaches, in sample pixels: above and below the baseline, and with ends, how far
            // the ink of its first and last characters lies inside their advance. Its line box spans the font's
            // ascent and descent. Exact: color emoji by what they paint, not by their box. Null if the canvas cannot
            // measure it.
            const boundsOf = (s, text, ends, exact) => {
              if (!context || !text || !penOf(s)) return null;
              let plain = text;
              const pictures = new Set();
              if (exact && PICTURE.test(text)) {
                plain = '';
                for (const cluster of text.match(CLUSTER)) {
                  if (PICTURE.test(cluster)) pictures.add(cluster);
                  else plain += cluster;
                }
              }
              const m = context.measureText(plain);
              const ascent = m.fontBoundingBoxAscent;
              const descent = m.fontBoundingBoxDescent;
              if (!(ascent + descent > 0) || typeof m.actualBoundingBoxAscent !== 'number') return null;
              const blank = !plain.trim();
              const bounds = {
                fontAscent: ascent,
                fontDescent: descent,
                ascent: blank ? -Infinity : m.actualBoundingBoxAscent,
                descent: blank ? -Infinity : m.actualBoundingBoxDescent,
                left: 0,
                right: 0,
              };
              for (const picture of pictures) {
                const ink = pictureOf(picture);
                if (!ink) continue;
                bounds.ascent = Math.max(bounds.ascent, ink.ascent);
                bounds.descent = Math.max(bounds.descent, ink.descent);
              }
              if (ends) {
                const rtl = s.direction === 'rtl';
                const left = glyphOf(text, rtl, exact);
                const right = glyphOf(text, !rtl, exact);
                if (left) bounds.left = left.left;
                if (right) bounds.right = right.width - right.right;
              }
              return bounds;
            };
            // The ink of a line in a font of { size, spacing, rtl }. With size: the font size as drawn, for the share
            // of a glyph that may be cut unnoticed.
            const inkOf = (font, line, bounds) => {
              const ink = { left: line.left, top: line.top, right: line.right, bottom: line.bottom, size: font.size };
              // The box ends with the letter spacing after the last glyph.
              if (font.rtl) ink.left += font.spacing;
              else ink.right -= font.spacing;
              if (!bounds) return ink;
              const unit = line.height / (bounds.fontAscent + bounds.fontDescent);
              if (!(unit * $SAMPLE_PX > ink.size / 5 && unit * $SAMPLE_PX < ink.size * 5)) return ink;
              const baseline = line.top + bounds.fontAscent * unit;
              ink.top = baseline - bounds.ascent * unit;
              ink.bottom = baseline + bounds.descent * unit;
              ink.left -= bounds.left * unit;
              ink.right -= bounds.right * unit;
              ink.size = unit * $SAMPLE_PX;
              return ink;
            };
            // The characters of a text node on one of its lines: undefined if none are found, null for spaces alone,
            // which may hang past the edge without being cut.
            const probe = document.createRange();
            const lineOf = (node, start, end, line) => {
              const value = node.nodeValue;
              // Lines follow the order of the text, so halving finds the first character below the line's top.
              let index = start;
              let high = end;
              while (index < high) {
                const mid = (index + high) >> 1;
                probe.setStart(node, mid);
                probe.setEnd(node, mid + 1);
                const r = probe.getBoundingClientRect();
                if ((r.width > 0 || r.height > 0) && r.top + r.bottom <= 2 * line.top) index = mid + 1;
                else high = mid;
              }
              if (index > start && (value.charCodeAt(index) & 0xfc00) === 0xdc00) index--;
              let text = '';
              let left = Infinity;
              let right = -Infinity;
              let probes = 0;
              while (index < end && probes < $MAX_LINE_PROBES) {
                const code = value.charCodeAt(index);
                const next = index + (code >= 0xd800 && code < 0xdc00 ? 2 : 1);
                probe.setStart(node, index);
                probe.setEnd(node, Math.min(next, end));
                const r = probe.getBoundingClientRect();
                const middle = (r.top + r.bottom) / 2;
                probes++;
                if (r.width > 0 || r.height > 0) {
                  if (middle >= line.bottom) break;
                  if (middle > line.top && r.width > 0 && r.left >= line.left - EDGE && r.right <= line.right + EDGE) {
                    const character = value.slice(index, next);
                    text += character;
                    if (character.trim()) {
                      left = Math.min(left, r.left);
                      right = Math.max(right, r.right);
                    }
                  }
                }
                index = next;
              }
              if (!text) return undefined;
              if (!text.trim()) return null;
              if (probes >= $MAX_LINE_PROBES) {
                left = Math.min(left, line.left);
                right = Math.max(right, line.right);
              }
              return { text: text.trim(), left, right, top: line.top, bottom: line.bottom, height: line.height };
            };
            const sides = new Set();
            const sidesPast = (box, limit, tolerance) => {
              const found = [];
              if (box.left < limit.left - tolerance) found.push('left');
              if (box.top < limit.top - tolerance) found.push('top');
              if (box.right > limit.right + tolerance) found.push('right');
              if (box.bottom > limit.bottom + tolerance) found.push('bottom');
              return found;
            };
            const beyond = (box, limit, tolerance) => sidesPast(box, limit, tolerance).length > 0;
            // Clipping boxes that show some of their text, and lines that a clipping box hides whole.
            const showing = new Set();
            const hidden = [];
            // The innermost box that hides a line. One that shows other text hides it on purpose, like the rows of a
            // list that do not fit; so does one the text was parked far from.
            const hiddenSides = ({ ink, tolerance, size, boxes }) => {
              const box = boxes.slice().reverse().find((b) => !overlaps(ink, b.edges));
              if (!box || showing.has(box.el)) return [];
              const gap = Math.max(box.edges.left - ink.right, ink.left - box.edges.right, box.edges.top - ink.bottom,
                ink.top - box.edges.bottom);
              return gap > 2 * size ? [] : sidesPast(ink, box.edges, tolerance);
            };
            const walker = document.createTreeWalker(root, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT, {
              acceptNode: (node) => {
                if (node.nodeType === Node.TEXT_NODE) return NodeFilter.FILTER_ACCEPT;
                const name = node.localName;
                const skipped = !(node instanceof HTMLElement) || name === 'head' ||
                  name === 'script' || name === 'style' || name === 'template';
                return skipped ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_SKIP;
              },
            });
            const range = document.createRange();
            let texts = 0;
            for (let node = walker.nextNode(); node && texts < $MAX_TEXTS && sides.size < 4; node = walker.nextNode()) {
              if (performance.now() > deadline) break;
              const value = node.nodeValue;
              const end = value.trimEnd().length;
              const el = node.parentElement;
              if (end === 0 || !el) continue;
              texts++;
              const s = style(el);
              if (s.writingMode !== 'horizontal-tb') continue;
              const start = value.length - value.trimStart().length;
              range.setStart(node, start);
              range.setEnd(node, end);
              const lines = Array.from(range.getClientRects()).filter((r) => r.width > 0 && r.height > 0);
              if (!lines.length || !shows(el)) continue;
              const state = inside(el);
              if (state.collapsed) continue;
              const shown = meet(state.clip, view);
              if (lines.some((r) => overlaps(r, shown))) for (const box of state.boxes) showing.add(box.el);
              const outside = lines.filter((r) => beyond(r, shown, EDGE));
              if (!outside.length) continue;
              const keep = meet(state.keep, ellipsisOf(el));
              const font = { size: px(s.fontSize), spacing: px(s.letterSpacing), rtl: s.direction === 'rtl' };
              const cased = casedOf(s, el);
              const text = cased(value.slice(start, end));
              const single = lines.length === 1;
              // Measured over all its lines, a text's ink can reach further than one line's glyphs.
              const whole = boundsOf(s, text, single);
              // Partly shown and cut; hidden by the widget's edge alone; or hidden by a clipping box.
              const check = (measured) => {
                const ink = meet(measured, keep);
                if (ink.right <= ink.left || ink.bottom <= ink.top) return null;
                const tolerance = EDGE + measured.size * $CUT_SHARE;
                if (overlaps(ink, shown)) return beyond(ink, shown, tolerance) ? { ink, limit: shown, tolerance } : null;
                if (overlaps(ink, state.inner)) return near(ink) ? { ink: meet(ink, state.inner), limit: view, tolerance } : null;
                return { ink, tolerance, size: measured.size, boxes: state.boxes };
              };
              // The same check with the line's own characters, and with what color emoji paint. Past the time
              // allowed, no line counts unchecked.
              const refine = (line, found) => {
                if (single && !PICTURE.test(text)) return found;
                if (performance.now() > deadline) return null;
                if (single) return check(inkOf(font, line, boundsOf(s, text, true, true)));
                const own = lineOf(node, start, end, line);
                if (own === undefined) return found;
                return own && check(inkOf(font, own, boundsOf(s, cased(own.text), true, true)));
              };
              for (const line of outside) {
                if (performance.now() > deadline) break;
                let found = check(inkOf(font, line, whole));
                if (!found) continue;
                if (!found.limit) {
                  // Whether a hidden line counts is known once all text is seen; only then is it worth refining.
                  found.refine = () => refine(line, found);
                  hidden.push(found);
                  continue;
                }
                if (sidesPast(found.ink, found.limit, found.tolerance).every((side) => sides.has(side))) continue;
                found = refine(line, found);
                if (!found) continue;
                if (found.limit) sidesPast(found.ink, found.limit, found.tolerance).forEach((side) => sides.add(side));
                else hidden.push(found);
              }
            }
            for (let found of hidden) {
              let past = hiddenSides(found);
              if (past.every((side) => sides.has(side))) continue;
              if (found.refine) {
                found = found.refine();
                if (!found) continue;
                past = found.limit ? sidesPast(found.ink, found.limit, found.tolerance) : hiddenSides(found);
              }
              past.forEach((side) => sides.add(side));
            }
            return Array.from(sides);
          }
          async function report() {
            if (reported) return;
            reported = true;
            await document.fonts.ready;
            await Promise.all(Array.from(document.images, (img) => img.decode().catch(() => null)));
            await nextFrame();
            await nextFrame();
            const elements = Array.from(document.querySelectorAll('[data-action]'), (el) => {
              const r = el.getBoundingClientRect();
              return {
                x: r.left, y: r.top, width: r.width, height: r.height,
                label: el.getAttribute('aria-label'),
                data: Object.assign({}, el.dataset),
              };
            });
            const nodes = [];
            let cut = [];
            if (config.inspect) {
              for (const el of document.querySelectorAll('[$MARKER]')) {
                const r = el.getBoundingClientRect();
                if (r.width <= 0 || r.height <= 0) continue;
                const parent = el.parentElement && el.parentElement.closest('[$MARKER]');
                nodes.push({
                  source: Number(el.getAttribute('$MARKER')),
                  parent: parent ? Number(parent.getAttribute('$MARKER')) : -1,
                  x: r.left, y: r.top, width: r.width, height: r.height,
                  inline: getComputedStyle(el).display === 'inline',
                });
                if (nodes.length >= $MAX_NODES) break;
              }
              try {
                cut = cutSides();
              } catch {
                // No warning beats a wrong one.
              }
            }
            bridge.postMessage(JSON.stringify({ token: config.token, elements, blocked: Array.from(blocked), nodes, viewport, cut }));
          }
          const widget = Object.assign({}, config.widget, {
            done: () => { if (config.async) report(); },
          });
          Object.freeze(widget.battery);
          Object.freeze(widget.grid);
          window.widget = Object.freeze(widget);
          // Keeps a rounded body's background from propagating to the root.
          document.addEventListener('DOMContentLoaded', () => {
            const body = document.body;
            if (body && getComputedStyle(body).borderRadius !== '0px') {
              document.documentElement.style.backgroundImage = 'linear-gradient(transparent, transparent)';
            }
          });
          if (!config.async) window.addEventListener('load', () => { report(); });
        })();
        """.trimIndent()
}
