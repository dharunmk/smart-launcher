# Smart Launcher

A fast, zero-bloat Android Home Screen launcher inspired by Nova Launcher — built with pure Kotlin and native Android SDK views (`minSdk 26`, `targetSdk 34`), featuring bundled **Open Sans** typography, a sleek glassmorphic UI, and **v4.0.0** feature parity with Nova Prime.

## Features (v4.0.0)

### Home Screen & Workspace
- **Customizable grid** (`4×5` up to `12×12`), **sub-grid half-cell positioning**, 1–9 pages, configurable icon size, margins, & **widget overlap**
- **6 Scroll Transitions**: Slide, Card Stack, Cube, Depth, Zoom, Fade
- **3 Clock / At-a-Glance Styles**: Stacked Bold, Minimal Digital, Split Day & Time (or Hidden)
- **Label Styling**: font weight (Light/Regular/Medium/Bold), two-line wrap, uppercase, shadow toggle
- **Infinite scrolling**, **wallpaper parallax**, **wallpaper dim scrim**, **hide status bar**, **status bar icon tint**, **lock desktop**
- **Home Overview Mode** (pinch-in or long-press empty space) with live miniature **dot-matrix grid preview** thumbnails, Add/Remove pages, Set Default Home, and aligned **Wallpaper / Widgets / Lock / Settings** bar

### Instant Drag, Drop & Folders
- **Instant hold-and-slide dragging** right on long-press (lift without sliding to open the frosted Action Sheet)
- Move icons/folders across pages (edge-dwell flipping) & between **Home ↔ Dock**
- Drop an icon onto another icon to **create/merge a Folder**
- **4 Folder Preview Styles**: Grid `2×2`, Radial Cluster, Card Fan / Stack, Large Grid `3×3`
- Custom folder shape, popup opacity, columns (`3–5`), show/hide labels inside, and **Tap Launches First App / Swipe Up Opens Folder**
- **Folders inside the App Drawer**

### Multi-Page Dock & Dock Widgets
- 1–5 swipeable dock pages, 3–7 icons per page, full **folder support**
- **Dock Widgets** — long-press any empty dock slot to embed a live Android widget across that dock page
- Floating glass pill, full width, or transparent background with adjustable opacity & corner radius

### App Drawer
- **3 Layouts**: Vertical Grid, Horizontal Paged Pages, List View (with alpha headers)
- **Custom Tabs** (`All`, `Frequent`, user-created tabs), **Drawer Folders**, **Suggested/Frequent top shelf**, card grid container
- **Bottom (one-handed) or Top search bar**, tint presets (`Deep Navy`, `Midnight Plum`, `AMOLED Black`, `Slate Teal`, `Frosted Light`), **Newly Installed** dot (48h), **Hidden Apps** (`/hidden`), fast alphabetical jump strip

### Widgets, Icon Packs & Dynamic Icons
- Full Android `AppWidgetHost` integration with **4-edge draggable resize handles** + `W−/W+/H−/H+` controls
- **ADW/Nova/Apex Icon Pack Engine** (`appfilter.xml` + `iconback` / `iconmask` / `iconupon` / `scale` Porter-Duff masking)
- **Per-App Custom Icon Picker** (browse any installed icon pack per app)
- **Dynamic Calendar Icons** (live day-of-week + date) & **Live Analog Clock Icons**
- **6 Icon Shapes**, Normalize Icon Size, Accent-Tinted Icons, real **Android App Shortcuts**
- **Spring press bounce** & **clip-reveal app launch animations**

### Universal Smart Search
- Searches **apps**, **Android App Shortcuts**, **Contacts** (optional runtime permission with Call/SMS chips), **inline math** (e.g. `12*8` with Copy), **Smart Settings jump**, **Play Store**, Voice Search, and **5 web search engines** (`Google`, `DuckDuckGo`, `Brave`, `Bing`, `Ecosia`)

### Gestures, Badges & Backup
- 8 customizable desktop gestures + **per-app swipe-up actions** on Home & Dock
- Optional **Smart Gestures Helper** Accessibility Service (Lock Screen, Notifications, Quick Settings, Recents)
- Real **Smart Notification Badges** NotificationListenerService (`Count` / `Dot`, Position, Size, Color)
- **Full JSON Backup & Restore** (file via SAF & clipboard, includes swipe actions, custom icons, drawer tabs/folders)

### Typography & Branding
- Bundled official **Open Sans** (`Light`, `Regular`, `SemiBold`, `Bold`) in `app/src/main/res/font/`
- Crisp layered **"S"** vector launcher icon
- Zero third-party dependencies, zero ads, zero tracking

## Build & Install

```bash
# Build debug APK
gradle --offline assembleDebug

# Install via ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
