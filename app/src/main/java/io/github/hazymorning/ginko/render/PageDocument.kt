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
    ): String {
        val source = PageGuard.markup(template.removePrefix(BYTE_ORDER_MARK))
        val head = headBlock(device, size, dark, async, cssVariables, token, permissions, inspect, data, homeAssistant)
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
                        put("grid", gridJson(device.grid.cells(size)))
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
            }
            bridge.postMessage(JSON.stringify({ token: config.token, elements, blocked: Array.from(blocked), nodes, viewport }));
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
