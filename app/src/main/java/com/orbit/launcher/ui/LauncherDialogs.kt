package com.orbit.launcher.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import com.orbit.launcher.R
import com.orbit.launcher.data.AppRepository
import com.orbit.launcher.data.NotificationBadgeManager
import com.orbit.launcher.model.*

/**
 * Upgraded v2.0 cohesive glassmorphic dialogs, action sheets, folder popups, and universal search.
 */
object LauncherDialogs {

    data class QuickAction(
        val iconRes: Int,
        val label: String,
        val tint: Int? = null,
        val onClick: () -> Unit
    )

    data class ListAction(
        val label: String,
        val subtitle: String? = null,
        val onClick: () -> Unit
    )

    /** Nova 8-style frosted floating context menu card with icon row + app shortcuts. */
    fun showAppActionSheet(
        context: Context,
        title: String,
        subtitle: String?,
        iconBitmap: android.graphics.Bitmap?,
        iconRenderer: IconRenderer,
        shortcuts: List<ShortcutInfo>,
        quickActions: List<QuickAction>,
        listActions: List<ListAction>,
        palette: ThemePalette,
        onLaunchShortcut: (ShortcutInfo) -> Unit
    ) {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.folderBg, context.dpF(26f), palette.cardStroke, context.dp(1f))
            setPadding(context.dp(16f), context.dp(16f), context.dp(16f), context.dp(14f))
        }

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(4f), 0, context.dp(4f), context.dp(12f))
        }
        if (iconBitmap != null) {
            val iv = BadgeImageView(context)
            iv.bind(iconBitmap, iconRenderer, 0, BadgeStyle.NONE, 0, context.dpF(42f))
            header.addView(iv, LinearLayout.LayoutParams(context.dp(44f), context.dp(44f)).apply { rightMargin = context.dp(12f) })
        }
        val titleCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(context).apply {
            text = title
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (!subtitle.isNullOrBlank()) {
            titleCol.addView(TextView(context).apply {
                text = subtitle
                textSize = 11.5f
                setTextColor(palette.accent)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
        }
        header.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header)

        // Quick action icon bar
        if (quickActions.isNotEmpty()) {
            val bar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = roundedBg(if (palette.isDark) 0x22FFFFFF else 0x12000000, context.dpF(18f))
                setPadding(context.dp(6f), context.dp(8f), context.dp(6f), context.dp(8f))
            }
            quickActions.forEach { qa ->
                val tint = qa.tint ?: palette.textPrimary
                val item = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(context.dp(4f), context.dp(6f), context.dp(4f), context.dp(6f))
                    background = rippleRounded(Color.TRANSPARENT, context.dpF(12f), 0x22FFFFFF)
                    addView(ImageView(context).apply {
                        setImageDrawable(context.vectorIcon(qa.iconRes, tint))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }, LinearLayout.LayoutParams(context.dp(20f), context.dp(20f)))
                    addView(TextView(context).apply {
                        text = qa.label
                        textSize = 10.5f
                        setTextColor(tint)
                        maxLines = 1
                        setPadding(0, context.dp(4f), 0, 0)
                    })
                    setOnClickListener {
                        dialog.dismiss()
                        qa.onClick()
                    }
                }
                bar.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            root.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = context.dp(10f)
            })
        }

        // Stacked Android App Shortcuts
        if (shortcuts.isNotEmpty()) {
            root.addView(TextView(context).apply {
                text = "SHORTCUTS"
                textSize = 10f
                letterSpacing = 0.1f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(palette.textSecondary)
                setPadding(context.dp(6f), context.dp(2f), 0, context.dp(4f))
            })
            shortcuts.forEach { sc ->
                val scRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(context.dp(10f), context.dp(10f), context.dp(10f), context.dp(10f))
                    background = rippleRounded(Color.TRANSPARENT, context.dpF(12f), 0x22FFFFFF)
                    setOnClickListener {
                        dialog.dismiss()
                        onLaunchShortcut(sc)
                    }
                }
                scRow.addView(View(context).apply {
                    background = roundedBg(palette.accent, context.dpF(4f))
                }, LinearLayout.LayoutParams(context.dp(7f), context.dp(7f)).apply { rightMargin = context.dp(12f) })
                scRow.addView(TextView(context).apply {
                    text = sc.shortLabel ?: sc.longLabel ?: "Shortcut"
                    textSize = 14f
                    setTextColor(palette.textPrimary)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                root.addView(scRow)
            }
            if (listActions.isNotEmpty()) {
                root.addView(View(context).apply { setBackgroundColor(palette.divider) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dp(0.8f)).apply {
                        setMargins(context.dp(6f), context.dp(6f), context.dp(6f), context.dp(6f))
                    })
            }
        }

        // Extra list rows
        listActions.forEach { la ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(10f), context.dp(10f), context.dp(10f), context.dp(10f))
                background = rippleRounded(Color.TRANSPARENT, context.dpF(12f), 0x22FFFFFF)
                setOnClickListener {
                    dialog.dismiss()
                    la.onClick()
                }
            }
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(context).apply {
                text = la.label
                textSize = 14f
                setTextColor(palette.textPrimary)
            })
            if (!la.subtitle.isNullOrBlank()) {
                col.addView(TextView(context).apply {
                    text = la.subtitle
                    textSize = 11.5f
                    setTextColor(palette.textSecondary)
                })
            }
            row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(ImageView(context).apply {
                setImageDrawable(context.vectorIcon(R.drawable.ic_chevron_right, palette.textSecondary))
            }, LinearLayout.LayoutParams(context.dp(16f), context.dp(16f)))
            root.addView(row)
        }

        dialog.setContentView(root)
        GoogleSansFont.applyTree(root)
        val dm = context.resources.displayMetrics
        dialog.window?.setLayout((dm.widthPixels * 0.86f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    /** Nova-style Swipe-Up Action Picker for any app on Home or Dock. */
    fun showSwipeActionPicker(
        context: Context,
        appLabel: String,
        currentSpec: String?,
        appRepo: AppRepository,
        palette: ThemePalette,
        onSelected: (String?) -> Unit
    ) {
        val dlgTheme = if (palette.isDark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        val items = arrayOf(
            "None (Use desktop swipe)",
            "Launch another App…",
            "Open App Drawer",
            "Smart Search",
            "Expand Notifications",
            "Expand Quick Settings",
            "Lock Screen",
            "Smart Settings"
        )
        val currentHint = when {
            currentSpec.isNullOrBlank() -> "Currently: None"
            currentSpec.startsWith("app:") -> {
                val ck = currentSpec.removePrefix("app:")
                "Currently: ${appRepo.getApp(ck)?.displayLabel ?: ck}"
            }
            currentSpec.startsWith("gesture:") -> {
                val gName = currentSpec.removePrefix("gesture:")
                val label = try { GestureAction.valueOf(gName).displayName } catch (_: Throwable) { gName }
                "Currently: $label"
            }
            else -> ""
        }
        AlertDialog.Builder(context, dlgTheme)
            .setTitle("Swipe Up on $appLabel\n$currentHint")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> onSelected(null)
                    1 -> {
                        val allApps = appRepo.getSortedApps(false, DrawerSort.ALPHA_ASC)
                        val names = allApps.map { it.displayLabel }.toTypedArray()
                        AlertDialog.Builder(context, dlgTheme)
                            .setTitle("Launch App on Swipe Up")
                            .setItems(names) { _, idx ->
                                onSelected("app:${allApps[idx].componentKey}")
                            }
                            .show()
                    }
                    2 -> onSelected("gesture:${GestureAction.OPEN_DRAWER.name}")
                    3 -> onSelected("gesture:${GestureAction.SEARCH.name}")
                    4 -> onSelected("gesture:${GestureAction.EXPAND_NOTIFICATIONS.name}")
                    5 -> onSelected("gesture:${GestureAction.EXPAND_QUICK_SETTINGS.name}")
                    6 -> onSelected("gesture:${GestureAction.LOCK_SCREEN.name}")
                    7 -> onSelected("gesture:${GestureAction.OPEN_SETTINGS.name}")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showFolderPopup(
        context: Context,
        title: String,
        componentKeys: MutableList<String>,
        appRepo: AppRepository,
        iconRenderer: IconRenderer,
        settings: LauncherSettings,
        palette: ThemePalette,
        onRename: (String) -> Unit,
        onRemoveApp: (String) -> Unit,
        onAddApps: (List<String>) -> Unit,
        onLaunchApp: (String) -> Unit,
        onDeleteFolder: () -> Unit
    ) {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val folderBg = ThemeResolver.withAlpha(palette.surface, settings.folderBgOpacity / 100f)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(folderBg, context.dpF(30f), palette.cardStroke, context.dp(1f))
            setPadding(context.dp(18f), context.dp(18f), context.dp(18f), context.dp(16f))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleEt = EditText(context).apply {
            setText(title)
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
            setHintTextColor(palette.textSecondary)
            hint = "Folder Name"
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, _, _ ->
                onRename(text.toString().trim().ifEmpty { "Folder" })
                clearFocus()
                true
            }
        }
        val addBtn = ImageView(context).apply {
            setImageDrawable(context.vectorIcon(R.drawable.ic_add, palette.accent))
            setPadding(context.dp(8f), context.dp(8f), context.dp(8f), context.dp(8f))
            background = rippleRounded(Color.TRANSPARENT, context.dpF(14f), 0x22FFFFFF)
        }
        val delBtn = ImageView(context).apply {
            setImageDrawable(context.vectorIcon(R.drawable.ic_trash, 0xFFFF5A67.toInt()))
            setPadding(context.dp(8f), context.dp(8f), context.dp(8f), context.dp(8f))
            background = rippleRounded(Color.TRANSPARENT, context.dpF(14f), 0x22FF5A67)
            setOnClickListener {
                onDeleteFolder()
                dialog.dismiss()
            }
        }
        header.addView(titleEt, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(addBtn, LinearLayout.LayoutParams(context.dp(38f), context.dp(38f)))
        header.addView(delBtn, LinearLayout.LayoutParams(context.dp(38f), context.dp(38f)))
        root.addView(header)

        val gridScroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val gridContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, context.dp(12f), 0, context.dp(4f))
        }
        gridScroll.addView(gridContainer)

        val cols = settings.folderCols.coerceIn(3, 5)
        val iconPx = context.dp(if (cols >= 5) 44f else 50f)

        fun rebuildGrid() {
            gridContainer.removeAllViews()
            val apps = componentKeys.mapNotNull { appRepo.getApp(it) }
            if (apps.isEmpty()) {
                gridContainer.addView(TextView(context).apply {
                    text = "Folder is empty. Tap + to add apps."
                    textSize = 13f
                    setTextColor(palette.textSecondary)
                    gravity = Gravity.CENTER
                    setPadding(0, context.dp(24f), 0, context.dp(24f))
                })
                return
            }
            val rows = (apps.size + cols - 1) / cols
            for (r in 0 until rows) {
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0 until cols) {
                    val idx = r * cols + c
                    if (idx < apps.size) {
                        val app = apps[idx]
                        val cell = LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER
                            setPadding(context.dp(4f), context.dp(8f), context.dp(4f), context.dp(8f))
                            background = rippleRounded(Color.TRANSPARENT, context.dpF(14f), 0x22FFFFFF)
                        }
                        val iv = BadgeImageView(context)
                        val bmp = iconRenderer.renderAppIcon(
                            app, iconPx, settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent
                        )
                        val count = NotificationBadgeManager.getCount(app.packageName)
                        iv.bind(
                            bmp, iconRenderer, count, settings.badgeStyle, settings.badgeColor, iconPx.toFloat(),
                            settings.badgePosition, settings.badgeSize
                        )
                        cell.addView(iv, LinearLayout.LayoutParams(iconPx + context.dp(8f), iconPx + context.dp(6f)))
                        if (settings.folderShowLabels) {
                            cell.addView(TextView(context).apply {
                                text = app.displayLabel
                                textSize = 11f
                                setTextColor(palette.textPrimary)
                                maxLines = 1
                                ellipsize = TextUtils.TruncateAt.END
                                gravity = Gravity.CENTER
                                setPadding(0, context.dp(4f), 0, 0)
                            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                        }
                        cell.setOnClickListener {
                            dialog.dismiss()
                            onLaunchApp(app.componentKey)
                        }
                        cell.setOnLongClickListener {
                            cell.performLightHaptic(settings.hapticEnabled)
                            val popup = PopupMenu(context, cell)
                            popup.menu.add(0, 1, 0, "Remove from Folder")
                            popup.menu.add(0, 2, 1, "App Info")
                            popup.setOnMenuItemClickListener { mi ->
                                when (mi.itemId) {
                                    1 -> { onRemoveApp(app.componentKey); rebuildGrid() }
                                    2 -> appRepo.openAppInfo(app.packageName)
                                }
                                true
                            }
                            popup.show()
                            true
                        }
                        row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    } else {
                        row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                    }
                }
                gridContainer.addView(row)
            }
        }

        addBtn.setOnClickListener {
            showMultiAppPicker(
                context = context,
                title = "Apps in Folder",
                allApps = appRepo.getSortedApps(includeHidden = false, sort = DrawerSort.ALPHA_ASC),
                preselected = componentKeys.toSet(),
                palette = palette
            ) { selected ->
                componentKeys.clear()
                componentKeys.addAll(selected)
                onAddApps(selected.toList())
                rebuildGrid()
            }
        }

        rebuildGrid()
        root.addView(gridScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        GoogleSansFont.applyTree(root)

        dialog.setOnDismissListener {
            val newTitle = titleEt.text.toString().trim()
            if (newTitle.isNotEmpty() && newTitle != title) onRename(newTitle)
        }
        dialog.setContentView(root)
        val dm = context.resources.displayMetrics
        dialog.window?.setLayout((dm.widthPixels * 0.88f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    fun showUniversalSearch(
        context: Context,
        appRepo: AppRepository,
        iconRenderer: IconRenderer,
        settings: LauncherSettings,
        palette: ThemePalette,
        onLaunchApp: (String) -> Unit,
        onWebSearch: (String) -> Unit,
        onOpenSettings: () -> Unit
    ) {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.surface, context.dpF(26f), palette.cardStroke, context.dp(1f))
            setPadding(context.dp(16f), context.dp(14f), context.dp(16f), context.dp(14f))
        }

        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(palette.surfaceElevated, context.dpF(20f), palette.cardStroke, context.dp(1f))
            setPadding(context.dp(12f), dp(2f), context.dp(6f), dp(2f))
        }
        inputRow.addView(ImageView(context).apply {
            setImageDrawable(context.vectorIcon(R.drawable.ic_search, palette.accent))
        }, LinearLayout.LayoutParams(context.dp(20f), context.dp(20f)).apply { rightMargin = context.dp(10f) })
        val et = EditText(context).apply {
            hint = "Apps, math (12*8), ${settings.searchEngine.displayName}…"
            textSize = 14.5f
            setTextColor(palette.textPrimary)
            setHintTextColor(palette.textSecondary)
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        val micBtn = ImageView(context).apply {
            setImageDrawable(context.vectorIcon(R.drawable.ic_mic, palette.textSecondary))
            setPadding(context.dp(8f), context.dp(8f), context.dp(8f), context.dp(8f))
            background = rippleRounded(Color.TRANSPARENT, context.dpF(16f), 0x22FFFFFF)
            setOnClickListener {
                try {
                    val voice = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    }
                    context.startActivity(voice)
                    dialog.dismiss()
                } catch (_: Throwable) {
                    Toast.makeText(context, "Voice search unavailable", Toast.LENGTH_SHORT).show()
                }
            }
        }
        inputRow.addView(et, LinearLayout.LayoutParams(0, context.dp(44f), 1f))
        inputRow.addView(micBtn, LinearLayout.LayoutParams(context.dp(36f), context.dp(36f)))
        root.addView(inputRow)

        val resultsScroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val resultsList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, context.dp(10f), 0, 0)
        }
        resultsScroll.addView(resultsList)
        root.addView(resultsScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dp(310f)))

        val iconPx = context.dp(40f)

        fun populate(raw: String) {
            resultsList.removeAllViews()
            val q = raw.trim()

            QuickMath.evaluate(q)?.let { mathResult ->
                val mathCard = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = roundedBg(ThemeResolver.withAlpha(palette.accent, 0.16f), context.dpF(16f), palette.accent, context.dp(1f))
                    setPadding(context.dp(14f), context.dp(12f), context.dp(14f), context.dp(12f))
                }
                mathCard.addView(TextView(context).apply {
                    text = "= $mathResult"
                    textSize = 20f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.textPrimary)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                mathCard.addView(TextView(context).apply {
                    text = "Copy"
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.accent)
                })
                mathCard.setOnClickListener {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Result", mathResult))
                    Toast.makeText(context, "Copied $mathResult", Toast.LENGTH_SHORT).show()
                }
                resultsList.addView(mathCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = context.dp(8f)
                })
            }

            val apps = if (q.isEmpty()) {
                appRepo.getSortedApps(includeHidden = false, sort = DrawerSort.MOST_USED).take(8)
            } else {
                appRepo.getSortedApps(includeHidden = false, sort = DrawerSort.ALPHA_ASC)
                    .filter { it.displayLabel.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
                    .take(10)
            }

            if (q.isEmpty()) {
                resultsList.addView(TextView(context).apply {
                    text = "FREQUENT APPS"
                    textSize = 10f
                    letterSpacing = 0.1f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.textSecondary)
                    setPadding(context.dp(4f), context.dp(2f), 0, context.dp(6f))
                })
            }

            apps.forEach { app ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(context.dp(8f), context.dp(7f), context.dp(8f), context.dp(7f))
                    background = rippleRounded(Color.TRANSPARENT, context.dpF(14f), 0x22FFFFFF)
                }
                val iv = BadgeImageView(context)
                val bmp = iconRenderer.renderAppIcon(
                    app, iconPx, settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent
                )
                iv.bind(
                    bmp, iconRenderer, NotificationBadgeManager.getCount(app.packageName),
                    settings.badgeStyle, settings.badgeColor, iconPx.toFloat(),
                    settings.badgePosition, settings.badgeSize
                )
                row.addView(iv, LinearLayout.LayoutParams(iconPx + context.dp(6f), iconPx + context.dp(2f)))
                row.addView(TextView(context).apply {
                    text = app.displayLabel
                    textSize = 14.5f
                    setTextColor(palette.textPrimary)
                    setPadding(context.dp(12f), 0, 0, 0)
                })
                row.setOnClickListener {
                    dialog.dismiss()
                    onLaunchApp(app.componentKey)
                }
                resultsList.addView(row)
            }

            if (q.isNotEmpty()) {
                // Live Android App Shortcuts matching query
                val matchingShortcuts = appRepo.searchShortcuts(q, limit = 4)
                if (matchingShortcuts.isNotEmpty()) {
                    resultsList.addView(TextView(context).apply {
                        text = "APP SHORTCUTS"
                        textSize = 10f
                        letterSpacing = 0.1f
                        typeface = GoogleSansFont.medium()
                        setTextColor(palette.textSecondary)
                        setPadding(context.dp(4f), context.dp(10f), 0, context.dp(4f))
                    })
                    matchingShortcuts.forEach { (hostApp, sc) ->
                        val scRow = LinearLayout(context).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(context.dp(10f), context.dp(8f), context.dp(10f), context.dp(8f))
                            background = rippleRounded(Color.TRANSPARENT, context.dpF(12f), 0x22FFFFFF)
                            setOnClickListener {
                                dialog.dismiss()
                                appRepo.launchShortcut(sc)
                            }
                        }
                        scRow.addView(View(context).apply {
                            background = roundedBg(palette.accent, context.dpF(4f))
                        }, LinearLayout.LayoutParams(context.dp(7f), context.dp(7f)).apply { rightMargin = context.dp(12f) })
                        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                        col.addView(TextView(context).apply {
                            text = sc.shortLabel ?: sc.longLabel ?: "Shortcut"
                            textSize = 13.5f
                            setTextColor(palette.textPrimary)
                        })
                        col.addView(TextView(context).apply {
                            text = hostApp.displayLabel
                            textSize = 11f
                            setTextColor(palette.textSecondary)
                        })
                        scRow.addView(col)
                        resultsList.addView(scRow)
                    }
                }

                // Live Contacts search (if READ_CONTACTS granted)
                val hasContactsPerm = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                if (hasContactsPerm) {
                    val contacts = searchContacts(context, q, limit = 4)
                    if (contacts.isNotEmpty()) {
                        resultsList.addView(TextView(context).apply {
                            text = "CONTACTS"
                            textSize = 10f
                            letterSpacing = 0.1f
                            typeface = GoogleSansFont.medium()
                            setTextColor(palette.textSecondary)
                            setPadding(context.dp(4f), context.dp(10f), 0, context.dp(4f))
                        })
                        contacts.forEach { (name, phone) ->
                            val cRow = LinearLayout(context).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                setPadding(context.dp(10f), context.dp(8f), context.dp(8f), context.dp(8f))
                                background = rippleRounded(Color.TRANSPARENT, context.dpF(12f), 0x22FFFFFF)
                            }
                            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                            col.addView(TextView(context).apply {
                                text = name; textSize = 14f; setTextColor(palette.textPrimary)
                            })
                            col.addView(TextView(context).apply {
                                text = phone; textSize = 11.5f; setTextColor(palette.textSecondary)
                            })
                            cRow.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                            cRow.addView(TextView(context).apply {
                                text = "Call"
                                textSize = 12f
                                typeface = GoogleSansFont.medium()
                                setTextColor(palette.accent)
                                setPadding(context.dp(10f), context.dp(6f), context.dp(10f), context.dp(6f))
                                background = rippleRounded(ThemeResolver.withAlpha(palette.accent, 0.14f), context.dpF(12f))
                                setOnClickListener {
                                    dialog.dismiss()
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    } catch (_: Throwable) {}
                                }
                            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                                rightMargin = context.dp(6f)
                            })
                            cRow.addView(TextView(context).apply {
                                text = "SMS"
                                textSize = 12f
                                typeface = GoogleSansFont.medium()
                                setTextColor(palette.textPrimary)
                                setPadding(context.dp(10f), context.dp(6f), context.dp(10f), context.dp(6f))
                                background = rippleRounded(if (palette.isDark) 0x22FFFFFF else 0x12000000, context.dpF(12f))
                                setOnClickListener {
                                    dialog.dismiss()
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    } catch (_: Throwable) {}
                                }
                            })
                            resultsList.addView(cRow)
                        }
                    }
                } else if (q.length >= 3 && context is Activity) {
                    val enableContacts = TextView(context).apply {
                        text = "Enable Contacts Search"
                        textSize = 12.5f
                        setTextColor(palette.accent)
                        setPadding(context.dp(10f), context.dp(8f), context.dp(10f), context.dp(6f))
                        setOnClickListener {
                            dialog.dismiss()
                            context.requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 4001)
                        }
                    }
                    resultsList.addView(enableContacts)
                }

                // Quick Smart Settings jump when searching launcher keywords
                val settingsKeywords = listOf("setting", "dock", "folder", "badge", "icon", "theme", "gesture", "grid", "font", "backup", "drawer", "search")
                if (settingsKeywords.any { q.contains(it, ignoreCase = true) }) {
                    val jumpRow = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(context.dp(12f), context.dp(10f), context.dp(12f), context.dp(10f))
                        background = rippleRounded(ThemeResolver.withAlpha(palette.accent, 0.14f), context.dpF(14f))
                        setOnClickListener {
                            dialog.dismiss()
                            onOpenSettings()
                        }
                    }
                    jumpRow.addView(ImageView(context).apply {
                        setImageDrawable(context.vectorIcon(R.drawable.ic_settings, palette.accent))
                    }, LinearLayout.LayoutParams(context.dp(18f), context.dp(18f)).apply { rightMargin = context.dp(10f) })
                    jumpRow.addView(TextView(context).apply {
                        text = "Jump to Smart Settings"
                        textSize = 13.5f
                        typeface = GoogleSansFont.medium()
                        setTextColor(palette.accent)
                    })
                    resultsList.addView(jumpRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = context.dp(6f)
                    })
                }

                val webRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(context.dp(12f), context.dp(12f), context.dp(12f), context.dp(12f))
                    background = rippleRounded(palette.surfaceElevated, context.dpF(16f), 0x22FFFFFF)
                }
                webRow.addView(ImageView(context).apply {
                    setImageDrawable(context.vectorIcon(R.drawable.ic_search, palette.accent))
                }, LinearLayout.LayoutParams(context.dp(18f), context.dp(18f)).apply { rightMargin = context.dp(10f) })
                webRow.addView(TextView(context).apply {
                    text = "Search ${settings.searchEngine.displayName} for \"$q\""
                    textSize = 13.5f
                    setTextColor(palette.accent)
                })
                webRow.setOnClickListener {
                    dialog.dismiss()
                    onWebSearch(q)
                }
                resultsList.addView(webRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = context.dp(8f)
                })

                val storeRow = TextView(context).apply {
                    text = "Search Play Store for \"$q\""
                    textSize = 13f
                    setTextColor(palette.textSecondary)
                    setPadding(context.dp(12f), context.dp(10f), context.dp(12f), context.dp(6f))
                    background = rippleRounded(Color.TRANSPARENT, context.dpF(14f), 0x22FFFFFF)
                    setOnClickListener {
                        dialog.dismiss()
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${Uri.encode(q)}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Throwable) {
                            onWebSearch("play store $q")
                        }
                    }
                }
                resultsList.addView(storeRow)
            } else {
                val settingsRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(context.dp(12f), context.dp(12f), context.dp(12f), context.dp(8f))
                    background = rippleRounded(Color.TRANSPARENT, context.dpF(14f), 0x22FFFFFF)
                    setOnClickListener {
                        dialog.dismiss()
                        onOpenSettings()
                    }
                }
                settingsRow.addView(ImageView(context).apply {
                    setImageDrawable(context.vectorIcon(R.drawable.ic_settings, palette.accent))
                }, LinearLayout.LayoutParams(context.dp(16f), context.dp(16f)).apply { rightMargin = context.dp(8f) })
                settingsRow.addView(TextView(context).apply {
                    text = "Smart Settings"
                    textSize = 13f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.accent)
                })
                resultsList.addView(settingsRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = context.dp(8f)
                })
            }
        }

        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = populate(s?.toString().orEmpty())
        })
        et.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val q = et.text.toString().trim()
                if (q.isNotEmpty()) { dialog.dismiss(); onWebSearch(q) }
                true
            } else false
        }

        populate("")
        dialog.setContentView(root)
        GoogleSansFont.applyTree(root)
        val dm = context.resources.displayMetrics
        dialog.window?.apply {
            setLayout((dm.widthPixels * 0.92f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            attributes = attributes.apply { y = context.dp(60f) }
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        }
        dialog.show()
    }

    fun showEditLabelDialog(
        context: Context,
        title: String,
        currentLabel: String,
        defaultHint: String,
        onSave: (String) -> Unit
    ) {
        val et = EditText(context).apply {
            setText(currentLabel)
            hint = defaultHint
            isSingleLine = true
            setSelection(text.length)
        }
        val wrap = FrameLayout(context).apply {
            setPadding(context.dp(22f), context.dp(12f), context.dp(22f), context.dp(4f))
            addView(et)
        }
        AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("Save") { _, _ -> onSave(et.text.toString().trim()) }
            .setNeutralButton("Reset") { _, _ -> onSave("") }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showMultiAppPicker(
        context: Context,
        title: String,
        allApps: List<AppInfo>,
        preselected: Set<String>,
        palette: ThemePalette,
        onConfirm: (Set<String>) -> Unit
    ) {
        val selected = preselected.toMutableSet()
        val labels = allApps.map { it.displayLabel }.toTypedArray()
        val checked = BooleanArray(allApps.size) { selected.contains(allApps[it].componentKey) }
        AlertDialog.Builder(
            context,
            if (palette.isDark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        )
            .setTitle(title)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val key = allApps[which].componentKey
                if (isChecked) selected.add(key) else selected.remove(key)
            }
            .setPositiveButton("Save") { _, _ -> onConfirm(selected) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showManageTabsDialog(
        context: Context,
        tabs: MutableList<DrawerTab>,
        appRepo: AppRepository,
        palette: ThemePalette,
        onChanged: () -> Unit
    ) {
        val dialogTheme = if (palette.isDark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        val names = tabs.map { "${it.name} (${it.componentKeys.size} apps)" }.toMutableList()
        names.add("+ Create New Tab")

        AlertDialog.Builder(context, dialogTheme)
            .setTitle("Drawer Tabs & Folders")
            .setItems(names.toTypedArray()) { _, which ->
                if (which == tabs.size) {
                    val et = EditText(context).apply { hint = "Tab name (e.g. Work, Games)" }
                    val wrap = FrameLayout(context).apply {
                        setPadding(context.dp(22f), context.dp(12f), context.dp(22f), context.dp(4f))
                        addView(et)
                    }
                    AlertDialog.Builder(context, dialogTheme)
                        .setTitle("New Drawer Tab")
                        .setView(wrap)
                        .setPositiveButton("Create") { _, _ ->
                            val name = et.text.toString().trim()
                            if (name.isNotEmpty()) {
                                val tab = DrawerTab(name = name)
                                tabs.add(tab)
                                onChanged()
                                showMultiAppPicker(
                                    context, "Apps in \"$name\"",
                                    appRepo.getSortedApps(false, DrawerSort.ALPHA_ASC),
                                    tab.componentKeys, palette
                                ) { chosen ->
                                    tab.componentKeys.clear()
                                    tab.componentKeys.addAll(chosen)
                                    onChanged()
                                }
                            }
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    val tab = tabs[which]
                    AlertDialog.Builder(context, dialogTheme)
                        .setTitle(tab.name)
                        .setItems(arrayOf("Choose Apps", "Rename Tab", "Delete Tab")) { _, act ->
                            when (act) {
                                0 -> showMultiAppPicker(
                                    context, "Apps in \"${tab.name}\"",
                                    appRepo.getSortedApps(false, DrawerSort.ALPHA_ASC),
                                    tab.componentKeys, palette
                                ) { chosen ->
                                    tab.componentKeys.clear()
                                    tab.componentKeys.addAll(chosen)
                                    onChanged()
                                }
                                1 -> showEditLabelDialog(context, "Rename Tab", tab.name, "Tab name") { newName ->
                                    if (newName.isNotEmpty()) {
                                        val idx = tabs.indexOfFirst { it.id == tab.id }
                                        if (idx >= 0) {
                                            tabs[idx] = tab.copy(name = newName)
                                            onChanged()
                                        }
                                    }
                                }
                                2 -> { tabs.removeAll { it.id == tab.id }; onChanged() }
                            }
                        }
                        .show()
                }
            }
            .setPositiveButton("Done", null)
            .show()
    }

    fun showManageDrawerFoldersDialog(
        context: Context,
        folders: MutableList<DrawerFolder>,
        appRepo: AppRepository,
        palette: ThemePalette,
        onChanged: () -> Unit
    ) {
        val dialogTheme = if (palette.isDark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        val names = folders.map { "${it.title} (${it.componentKeys.size} apps)" }.toMutableList()
        names.add("+ Create New Drawer Folder")

        AlertDialog.Builder(context, dialogTheme)
            .setTitle("Drawer Folders")
            .setItems(names.toTypedArray()) { _, which ->
                if (which == folders.size) {
                    val et = EditText(context).apply { hint = "Folder name (e.g. Media, Finance)" }
                    val wrap = FrameLayout(context).apply {
                        setPadding(context.dp(22f), context.dp(12f), context.dp(22f), context.dp(4f))
                        addView(et)
                    }
                    AlertDialog.Builder(context, dialogTheme)
                        .setTitle("New Drawer Folder")
                        .setView(wrap)
                        .setPositiveButton("Create") { _, _ ->
                            val title = et.text.toString().trim()
                            if (title.isNotEmpty()) {
                                val folder = DrawerFolder(title = title)
                                folders.add(folder)
                                onChanged()
                                showMultiAppPicker(
                                    context, "Apps in \"$title\"",
                                    appRepo.getSortedApps(false, DrawerSort.ALPHA_ASC),
                                    folder.componentKeys.toSet(), palette
                                ) { chosen ->
                                    folder.componentKeys.clear()
                                    folder.componentKeys.addAll(chosen)
                                    onChanged()
                                }
                            }
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    val folder = folders[which]
                    AlertDialog.Builder(context, dialogTheme)
                        .setTitle(folder.title)
                        .setItems(arrayOf("Choose Apps", "Rename Folder", "Delete Folder")) { _, act ->
                            when (act) {
                                0 -> showMultiAppPicker(
                                    context, "Apps in \"${folder.title}\"",
                                    appRepo.getSortedApps(false, DrawerSort.ALPHA_ASC),
                                    folder.componentKeys.toSet(), palette
                                ) { chosen ->
                                    folder.componentKeys.clear()
                                    folder.componentKeys.addAll(chosen)
                                    onChanged()
                                }
                                1 -> showEditLabelDialog(context, "Rename Folder", folder.title, "Folder") { newName ->
                                    if (newName.isNotEmpty()) {
                                        folder.title = newName
                                        onChanged()
                                    }
                                }
                                2 -> { folders.removeAll { it.id == folder.id }; onChanged() }
                            }
                        }
                        .show()
                }
            }
            .setPositiveButton("Done", null)
            .show()
    }

    fun showWidgetPicker(
        context: Context,
        appWidgetManager: AppWidgetManager,
        palette: ThemePalette,
        onPicked: (AppWidgetProviderInfo) -> Unit
    ) {
        val pm = context.packageManager
        val providers = try {
            appWidgetManager.installedProviders.sortedBy {
                try { it.loadLabel(pm) ?: "" } catch (_: Throwable) { "" }.lowercase()
            }
        } catch (_: Throwable) { emptyList() }

        if (providers.isEmpty()) {
            Toast.makeText(context, "No installable widgets found", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = providers.map { info ->
            val label = try { info.loadLabel(pm) ?: info.provider.shortClassName } catch (_: Throwable) { info.provider.shortClassName }
            val appName = try {
                pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
            } catch (_: Throwable) { "" }
            val cols = ((info.minWidth + 30) / 70).coerceAtLeast(1)
            val rows = ((info.minHeight + 30) / 70).coerceAtLeast(1)
            if (appName.isNotBlank() && appName != label) "$appName — $label ($cols×$rows)" else "$label ($cols×$rows)"
        }.toTypedArray()

        AlertDialog.Builder(
            context,
            if (palette.isDark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        )
            .setTitle("Add Widget")
            .setItems(labels) { _, which -> onPicked(providers[which]) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Visual per-app custom icon picker browsing any installed ADW/Nova/Apex icon pack. */
    fun showIconPickerDialog(
        context: Context,
        appLabel: String,
        appRepo: AppRepository,
        palette: ThemePalette,
        onPicked: (String?) -> Unit
    ) {
        val dlgTheme = if (palette.isDark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        val packs = appRepo.iconPackManager.discoverIconPacks()
        if (packs.isEmpty()) {
            AlertDialog.Builder(context, dlgTheme)
                .setTitle("Change Icon — $appLabel")
                .setMessage("Install any Nova/ADW-compatible icon pack from the Play Store to choose custom icons per app, or reset to default.")
                .setPositiveButton("Reset to Default") { _, _ -> onPicked(null) }
                .setNegativeButton("Close", null)
                .show()
            return
        }

        val packLabels = (listOf("Reset to Default Icon") + packs.map { it.label }).toTypedArray()
        AlertDialog.Builder(context, dlgTheme)
            .setTitle("Pick Icon Pack for $appLabel")
            .setItems(packLabels) { _, which ->
                if (which == 0) {
                    onPicked(null)
                    return@setItems
                }
                val chosenPack = packs[which - 1]
                val drawables = appRepo.iconPackManager.listPackDrawables(chosenPack.packageName, maxCount = 160)
                if (drawables.isEmpty()) {
                    Toast.makeText(context, "No browsable icons found in ${chosenPack.label}", Toast.LENGTH_SHORT).show()
                    return@setItems
                }
                val gridDialog = Dialog(context)
                gridDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
                gridDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

                val root = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundedBg(palette.surface, context.dpF(26f), palette.cardStroke, context.dp(1f))
                    setPadding(context.dp(16f), context.dp(16f), context.dp(16f), context.dp(16f))
                }
                root.addView(TextView(context).apply {
                    text = "${chosenPack.label} • $appLabel"
                    textSize = 16f
                    typeface = GoogleSansFont.medium()
                    setTextColor(palette.textPrimary)
                    setPadding(0, 0, 0, context.dp(12f))
                })

                val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
                val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                val cols = 4
                val rows = (drawables.size + cols - 1) / cols
                for (r in 0 until rows) {
                    val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                    for (c in 0 until cols) {
                        val idx = r * cols + c
                        if (idx < drawables.size) {
                            val dName = drawables[idx]
                            val cell = FrameLayout(context).apply {
                                setPadding(context.dp(8f), context.dp(8f), context.dp(8f), context.dp(8f))
                                background = rippleRounded(Color.TRANSPARENT, context.dpF(14f), 0x22FFFFFF)
                                setOnClickListener {
                                    gridDialog.dismiss()
                                    onPicked("${chosenPack.packageName}:$dName")
                                }
                            }
                            val iv = ImageView(context).apply {
                                scaleType = ImageView.ScaleType.FIT_CENTER
                                setImageDrawable(appRepo.iconPackManager.loadPackDrawable(chosenPack.packageName, dName))
                            }
                            cell.addView(iv, FrameLayout.LayoutParams(context.dp(46f), context.dp(46f), Gravity.CENTER))
                            row.addView(cell, LinearLayout.LayoutParams(0, context.dp(62f), 1f))
                        } else {
                            row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                        }
                    }
                    grid.addView(row)
                }
                scroll.addView(grid)
                root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dp(360f)))
                gridDialog.setContentView(root)
                GoogleSansFont.applyTree(root)
                gridDialog.window?.setLayout((context.resources.displayMetrics.widthPixels * 0.9f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
                gridDialog.show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun searchContacts(context: Context, query: String, limit: Int): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val seen = mutableSetOf<String>()
        try {
            val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(query))
            val proj = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(uri, proj, null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && out.size < limit) {
                    val name = cursor.getString(0) ?: continue
                    val num = cursor.getString(1) ?: continue
                    if (seen.add("$name|$num")) out.add(name to num)
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    private fun Context.dp(v: Float): Int = (this as? android.app.Activity)?.let {
        android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()
    } ?: android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()
}
