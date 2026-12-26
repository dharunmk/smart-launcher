package com.orbit.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import com.orbit.launcher.model.IconPackInfo
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/**
 * Full Nova/ADW/Apex-compatible Icon Pack engine:
 * - Parses `appfilter.xml` items, `iconback`, `iconmask`, `iconupon`, and `scale`
 * - Composites unthemed apps through the pack's mask/back/upon pipeline (Porter-Duff DST_IN)
 * - Supports per-app custom icon overrides (`"<packPkg>:<drawableName>"`)
 * - Lists all drawables in any installed icon pack for the visual Icon Picker dialog
 */
class IconPackManager(private val context: Context) {

    private val pm: PackageManager = context.packageManager
    private var activePackPackage: String = ""
    private var packResources: Resources? = null
    private val componentToDrawable = mutableMapOf<String, String>()
    private val iconBacks = mutableListOf<String>()
    private var iconMaskName: String? = null
    private var iconUponName: String? = null
    private var iconScale: Float = 0.78f

    fun discoverIconPacks(): List<IconPackInfo> {
        val actions = listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.teslacoilsw.launcher.THEME"
        )
        val found = linkedMapOf<String, IconPackInfo>()
        for (action in actions) {
            val resolved = try {
                pm.queryIntentActivities(Intent(action), PackageManager.GET_META_DATA)
            } catch (_: Throwable) {
                emptyList()
            }
            for (info in resolved) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || found.containsKey(pkg)) continue
                val label = info.loadLabel(pm)?.toString() ?: pkg
                found[pkg] = IconPackInfo(pkg, label)
            }
        }
        return found.values.sortedBy { it.label.lowercase() }
    }

    fun loadIconPack(packageName: String) {
        if (packageName == activePackPackage) return
        activePackPackage = packageName
        packResources = null
        componentToDrawable.clear()
        iconBacks.clear()
        iconMaskName = null
        iconUponName = null
        iconScale = 0.78f
        if (packageName.isBlank()) return

        try {
            val res = pm.getResourcesForApplication(packageName)
            packResources = res
            val xmlId = res.getIdentifier("appfilter", "xml", packageName)
            if (xmlId != 0) {
                parseAppFilterXml(res.getXml(xmlId))
            } else {
                try {
                    val parser = XmlPullParserFactory.newInstance().newPullParser()
                    res.assets.open("appfilter.xml").use { stream ->
                        parser.setInput(stream, "UTF-8")
                        parsePullParser(parser)
                    }
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
            packResources = null
        }
    }

    fun getActivePackage(): String = activePackPackage

    fun hasActiveMaskPipeline(): Boolean =
        packResources != null && (iconBacks.isNotEmpty() || iconMaskName != null || iconUponName != null)

    fun loadIconForComponent(packageName: String, activityName: String): Drawable? {
        val res = packResources ?: return null
        val packPkg = activePackPackage.takeIf { it.isNotBlank() } ?: return null
        val key = "ComponentInfo{$packageName/$activityName}"
        val drawableName = componentToDrawable[key] ?: return null
        return loadDrawableFromRes(res, packPkg, drawableName)
    }

    /** Loads a per-app override formatted as `"<packPkg>:<drawableName>"`. */
    fun loadOverrideDrawable(spec: String?): Drawable? {
        if (spec.isNullOrBlank() || !spec.contains(':')) return null
        val pkg = spec.substringBefore(':')
        val name = spec.substringAfter(':')
        if (pkg.isBlank() || name.isBlank()) return null
        return try {
            val res = pm.getResourcesForApplication(pkg)
            loadDrawableFromRes(res, pkg, name)
        } catch (_: Throwable) {
            null
        }
    }

    /** Composites an unthemed app icon using the active pack's iconback / iconmask / iconupon / scale. */
    fun compositeWithActivePack(rawDrawable: Drawable, componentSeed: Int, sizePx: Int): Bitmap? {
        val res = packResources ?: return null
        val packPkg = activePackPackage.takeIf { it.isNotBlank() } ?: return null
        if (!hasActiveMaskPipeline()) return null

        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // 1. Draw iconback
        if (iconBacks.isNotEmpty()) {
            val backName = iconBacks[kotlin.math.abs(componentSeed) % iconBacks.size]
            loadDrawableFromRes(res, packPkg, backName)?.let { back ->
                back.setBounds(0, 0, sizePx, sizePx)
                back.draw(canvas)
            }
        }

        // 2. Draw scaled raw app icon into offscreen buffer & mask via DST_IN
        val fgBuf = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val fgCanvas = Canvas(fgBuf)
        val scaled = (sizePx * iconScale.coerceIn(0.45f, 1.05f)).toInt()
        val inset = (sizePx - scaled) / 2
        rawDrawable.setBounds(inset, inset, inset + scaled, inset + scaled)
        rawDrawable.draw(fgCanvas)

        iconMaskName?.let { maskName ->
            loadDrawableFromRes(res, packPkg, maskName)?.let { maskDrawable ->
                val maskBmp = drawableToBitmap(maskDrawable, sizePx)
                val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                maskPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                fgCanvas.drawBitmap(maskBmp, 0f, 0f, maskPaint)
            }
        }
        canvas.drawBitmap(fgBuf, 0f, 0f, null)

        // 3. Draw iconupon overlay on top
        iconUponName?.let { uponName ->
            loadDrawableFromRes(res, packPkg, uponName)?.let { upon ->
                upon.setBounds(0, 0, sizePx, sizePx)
                upon.draw(canvas)
            }
        }
        return out
    }

    /** Returns drawable names from a given icon pack package (for the visual per-app Icon Picker). */
    fun listPackDrawables(packPkg: String, maxCount: Int = 180): List<String> {
        val names = linkedSetOf<String>()
        try {
            val res = pm.getResourcesForApplication(packPkg)
            val xmlId = res.getIdentifier("appfilter", "xml", packPkg)
            if (xmlId != 0) {
                val parser = res.getXml(xmlId)
                try {
                    var event = parser.eventType
                    while (event != XmlPullParser.END_DOCUMENT && names.size < maxCount) {
                        if (event == XmlPullParser.START_TAG && parser.name == "item") {
                            val d = parser.getAttributeValue(null, "drawable")
                            if (!d.isNullOrBlank()) names.add(d)
                        }
                        event = parser.next()
                    }
                } finally {
                    parser.close()
                }
            }
        } catch (_: Throwable) {
        }
        return names.toList().sorted()
    }

    fun loadPackDrawable(packPkg: String, drawableName: String): Drawable? {
        return try {
            val res = pm.getResourcesForApplication(packPkg)
            loadDrawableFromRes(res, packPkg, drawableName)
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadDrawableFromRes(res: Resources, packPkg: String, drawableName: String): Drawable? {
        return try {
            val id = res.getIdentifier(drawableName, "drawable", packPkg)
            if (id != 0) res.getDrawable(id, null) else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null &&
            drawable.bitmap.width == sizePx && drawable.bitmap.height == sizePx
        ) {
            return drawable.bitmap
        }
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(c)
        return bmp
    }

    private fun parseAppFilterXml(parser: XmlResourceParser) {
        try {
            parsePullParser(parser)
        } finally {
            parser.close()
        }
    }

    private fun parsePullParser(parser: XmlPullParser) {
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "item" -> {
                        val component = parser.getAttributeValue(null, "component")
                        val drawable = parser.getAttributeValue(null, "drawable")
                        if (!component.isNullOrBlank() && !drawable.isNullOrBlank()) {
                            componentToDrawable[component] = drawable
                        }
                    }
                    "iconback" -> {
                        for (i in 0 until parser.attributeCount) {
                            val name = parser.getAttributeName(i)
                            if (name.startsWith("img")) {
                                val v = parser.getAttributeValue(i)
                                if (!v.isNullOrBlank()) iconBacks.add(v)
                            }
                        }
                    }
                    "iconmask" -> {
                        parser.getAttributeValue(null, "img1")?.takeIf { it.isNotBlank() }?.let { iconMaskName = it }
                    }
                    "iconupon" -> {
                        parser.getAttributeValue(null, "img1")?.takeIf { it.isNotBlank() }?.let { iconUponName = it }
                    }
                    "scale" -> {
                        parser.getAttributeValue(null, "factor")?.toFloatOrNull()?.let { f ->
                            iconScale = f.coerceIn(0.45f, 1.05f)
                        }
                    }
                }
            }
            event = parser.next()
        }
    }
}
