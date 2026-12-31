package com.nxg.openclawproot.assistant

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Reads and uses the app on the screen, for a spoken command or for the current Gemini
 * conversation. The user turns it on in our own UI, and all limits are in [ScreenRules].
 */
class ScreenService : AccessibilityService() {
    companion object {
        private const val CONFIRM_SECONDS = 20L
        private const val PREFS = "assistant_screen"
        private const val LOOK = "look"
        private const val MAX_SIDE = 1280
        private const val NUMBERS_MS = 60_000L
        private const val SAY_MS = 4000L
        private const val PANEL = "com.android.systemui"

        /** A picture of one window alone needs Android 14. A picture of everything could show other apps. */
        val canLook get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

        /** Pictures leave the phone only if the user turned this on, separately from reading texts. */
        fun mayLook(context: Context) = canLook && context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(LOOK, false)

        fun setLook(context: Context, value: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(LOOK, value).commit()
            AssistantEngine.refreshLook(context)
        }
        private const val MIN_READ_MS = 500L
        @Volatile var instance: ScreenService? = null
            private set
        val enabled get() = instance != null

        private val worker = Executors.newSingleThreadExecutor()
        private val pictures = Executors.newSingleThreadExecutor()

        /** Returns false when it could not be enabled and the system settings page was opened instead. */
        fun enable(context: Context, done: (Boolean) -> Unit) = worker.execute {
            val me = ComponentName(context, ScreenService::class.java).flattenToString()
            val current = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val others = current.split(':').filter { it.isNotEmpty() && it != me }
            // Keep the services the user already has. The value goes into a root shell, so check it.
            val safe = others.all { it.matches(Regex("[A-Za-z0-9_./$]+")) }
            val ok = safe && RootShell.run(
                "settings put secure enabled_accessibility_services '${(others + me).joinToString(":")}' && " +
                    "settings put secure accessibility_enabled 1"
            ).first == 0
            if (!ok) context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            done(ok)
        }
    }

    private inner class Node(val info: AccessibilityNodeInfo) : UiNode {
        override val text get() = if (info.isShowingHintText) "" else info.text?.toString().orEmpty()
        override val description get() = info.contentDescription?.toString().orEmpty()
        override val hint get() = info.hintText?.toString().orEmpty()
        override val viewId get() = info.viewIdResourceName?.substringAfterLast('/').orEmpty()
        override val className get() = info.className?.toString().orEmpty()
        override val clickable get() = info.isClickable
        override val editable get() = info.isEditable
        override val scrollable get() = info.isScrollable
        override val checkable get() = info.isCheckable
        override val checked get() = info.isChecked
        override val password get() = info.isPassword
        override val visible get() = info.isVisibleToUser
        override val enabled get() = info.isEnabled
        override val focused get() = info.isFocused
        override val place get() = Rect().also(info::getBoundsInScreen).let(::placeOf)
        override val children get() = (0 until info.childCount).mapNotNull { i -> info.getChild(i)?.let { Node(it) } }
    }

    private fun placeOf(r: Rect): String {
        val screen = resources.displayMetrics
        val across = listOf("sol", "orta", "sağ")[(r.centerX() * 3 / maxOf(1, screen.widthPixels)).coerceIn(0, 2)]
        val down = listOf("üst", "orta", "alt")[(r.centerY() * 3 / maxOf(1, screen.heightPixels)).coerceIn(0, 2)]
        return "$down $across"
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var lastEvent = 0L
    private var items: List<ScreenItem> = emptyList()
    private var itemsApp = ""
    private var secretOnScreen = false
    /** Browsers last seen on a blocked site. Hiding the address bar by scrolling must not end that. */
    private val blockedPages = mutableSetOf<String>()
    private var stopButton: View? = null
    private var confirmCard: View? = null
    private val confirmLock = Any()
    @Volatile private var typed = "" // What the assistant wrote last: changing its own text needs no question.
    private var confirmLatch: CountDownLatch? = null
    /** The running task came from the phone's own recognition. Only touched on the worker. */
    private var local = false
    private var numberView: View? = null
    private var numbers: List<ScreenItem> = emptyList()
    private var bubble: View? = null
    /** Whether numbers are on the screen, so a bare number means a touch. */
    @Volatile var numbered = false
        private set

    override fun onServiceConnected() {
        instance = this
        AssistantEngine.publish()
        // Android restarts this service after a crash, which makes it a free watchdog.
        KeepAlive.ensure(this, "yeniden")
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        lastEvent = SystemClock.elapsedRealtime()
        val type = event?.eventType ?: return
        if (numbered && (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_VIEW_SCROLLED)) {
            // The user moved on by hand, so the numbers would point at the wrong things.
            main.removeCallbacks(refreshNumbers)
            main.postDelayed(refreshNumbers, 600)
        }
    }
    private val refreshNumbers = Runnable { worker.execute { if (numbered) try { showNumbers() } catch (_: RuntimeException) { hideNumbers() } } }
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        endSession()
        hideNumbers()
        main.post { bubble?.let(::hide); bubble = null }
        AssistantEngine.publish()
        return super.onUnbind(intent)
    }

    /** Runs one tool. [alive] turns false when the user ends the conversation. [picture] receives a JPEG. */
    fun run(tool: String, args: JSONObject, alive: () -> Boolean, picture: (ByteArray) -> Unit, done: (Boolean, String) -> Unit) = worker.execute {
        val result = try {
            if (!alive()) ActionResult(false, "Sohbet bitti")
            else { showStop(alive); if (tool == GeminiLive.TOOL_LOOK) look(alive, picture) else act(tool, args, alive) }
        } catch (e: Exception) {
            ActionResult(false, "Ekran işlemi başarısız: ${e.javaClass.simpleName}")
        }
        done(result.ok, result.message)
    }

    private fun act(tool: String, args: JSONObject, alive: () -> Boolean): ActionResult {
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return ActionResult(false, "Telefon kilitli, kullanıcı açmalı")
        return when (tool) {
            GeminiLive.TOOL_READ -> read()
            GeminiLive.TOOL_TAP -> tap(args.optInt("no", -1), alive)
            GeminiLive.TOOL_TYPE -> type(args.optInt("no", -1), args.optString("metin"), args.optBoolean("enter"), alive)
            GeminiLive.TOOL_SCROLL -> scroll(args.optString("yon"))
            GeminiLive.TOOL_KEY -> key(args.optString("tus"))
            GeminiLive.TOOL_OPEN -> open(args.optString("ad"))
            else -> ActionResult(false, "Böyle bir araç yok")
        }
    }

    private fun look(alive: () -> Boolean, picture: (ByteArray) -> Unit): ActionResult {
        if (!canLook || !mayLook(this)) return ActionResult(false, "Ekran görüntüsü izni kapalı")
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return ActionResult(false, "Telefon kilitli, kullanıcı açmalı")
        // The same checks as for reading, on the same screen: blocked apps and sites, and fields with secrets.
        val seen = read()
        if (!seen.ok) return seen
        if (secretOnScreen) return ActionResult(false, "Ekranda gizli bir alan var, görüntüsüne bakmam")
        val window = rootInActiveWindow?.takeIf { it.packageName?.toString() == itemsApp }?.windowId
            ?: return ActionResult(false, "Ekran değişti, yeniden dene")
        val latch = CountDownLatch(1)
        var jpeg: ByteArray? = null
        var problem = "Görüntü alınamadı"
        takeScreenshotOfWindow(window, pictures, object : TakeScreenshotCallback {
            override fun onSuccess(shot: ScreenshotResult) {
                try { jpeg = compress(shot) } catch (_: Exception) {} finally { shot.hardwareBuffer.close(); latch.countDown() }
            }
            override fun onFailure(code: Int) {
                if (code == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) problem = "Uygulama görüntüsünü gizliyor"
                latch.countDown()
            }
        })
        latch.await(5, TimeUnit.SECONDS)
        val bytes = jpeg ?: return ActionResult(false, problem)
        if (!alive()) return ActionResult(false, "Sohbet bitti")
        // The app may have moved on while the picture was taken.
        val now = read()
        if (!now.ok || secretOnScreen) return ActionResult(false, "Ekran değişti, yeniden dene")
        picture(bytes)
        AssistantEngine.add("Ekran", "${appName(itemsApp)} ekranının görüntüsüne bakıldı", true)
        return ActionResult(true, "Görüntü gönderildi. Aynı ekranın listesi:\n${now.message}")
    }

    private fun compress(shot: ScreenshotResult): ByteArray {
        val hardware = Bitmap.wrapHardwareBuffer(shot.hardwareBuffer, shot.colorSpace) ?: error("no picture")
        val plain = hardware.copy(Bitmap.Config.ARGB_8888, false)
        hardware.recycle()
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(plain.width, plain.height))
        val small = Bitmap.createScaledBitmap(plain, maxOf(1, (plain.width * scale).toInt()), maxOf(1, (plain.height * scale).toInt()), true)
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 75, out)
        if (small !== plain) small.recycle()
        plain.recycle()
        return out.toByteArray()
    }

    private fun appName(pkg: String) = try {
        packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() }
    } catch (_: Exception) { pkg }

    /** The root of the app in front, or an explanation why it may not be used. */
    private fun front(): Pair<AccessibilityNodeInfo?, String> {
        val root = rootInActiveWindow ?: return null to "Ekran okunamadı, biraz sonra yeniden dene"
        val pkg = root.packageName?.toString().orEmpty()
        return when {
            pkg == packageName -> null to "Önde soriX-AAG var. Önce başka bir uygulama aç."
            pkg == "com.android.systemui" -> null to "Önde sistem paneli var. Önce geri tuşunu kullan."
            ScreenRules.blockedApp(pkg, appName(pkg)) -> null to "${appName(pkg)} güvenlik için kapalı. Bunu kullanıcı kendisi yapmalı."
            else -> {
                val facts = ScreenMap.facts(Node(root))
                secretOnScreen = facts.secret
                if (facts.addresses.any(ScreenRules::blockedSite)) blockedPages += pkg
                else if (facts.addresses.isNotEmpty() || facts.emptyBar) blockedPages -= pkg
                if (pkg in blockedPages) null to "Bu site güvenlik için kapalı. Bunu kullanıcı kendisi yapmalı." else root to ""
            }
        }
    }

    private fun read(prefix: String = ""): ActionResult {
        val (root, problem) = front()
        if (root == null) {
            items = emptyList()
            return ActionResult(prefix.isNotEmpty(), (prefix + problem).trim())
        }
        itemsApp = root.packageName.toString()
        items = ScreenMap.collect(Node(root))
        return ActionResult(true, prefix + ScreenMap.describe(appName(itemsApp), items))
    }

    /** Waits until the app stops changing, then returns what is on the screen now. */
    private fun after(action: String): ActionResult {
        if (!local) AssistantEngine.add("Ekran", action, true)
        val start = SystemClock.elapsedRealtime()
        lastEvent = start
        do Thread.sleep(100) while (SystemClock.elapsedRealtime().let { it - lastEvent < 500 && it - start < 3000 })
        return read("$action. Yeni ekran:\n")
    }

    /** The item, only if the screen still shows the same thing under that number. */
    private fun current(no: Int): Pair<ScreenItem?, String> {
        val item = items.firstOrNull { it.no == no } ?: return null to "$no numara yok, ekranı yeniden oku"
        val (root, problem) = front()
        if (root == null) return null to problem
        val info = (item.node as Node).info
        val same = root.packageName.toString() == itemsApp && info.refresh() && info.isVisibleToUser &&
            (item.editable || ScreenMap.label(item.node) == item.label)
        return if (same) item to "" else null to "Ekran değişmiş, yeniden oku"
    }

    private fun tap(no: Int, alive: () -> Boolean): ActionResult {
        var (item, problem) = current(no)
        if (item == null) return ActionResult(false, problem)
        if (item.secret) return ActionResult(false, "Gizli alana dokunmam, kullanıcı kendisi yapmalı")
        val name = item.label.ifEmpty { item.node.viewId.ifEmpty { "adsız düğme" } }
        val risky = ScreenRules.riskyTap(itemsApp, item.label, item.node.viewId, item.switches) ||
            ScreenRules.agreesToRisk(item.label, items.map { it.label })
        if (!item.editable && risky) {
            val draft = draft()
            val question = "${appName(itemsApp)}: \"$name\" düğmesine basılsın mı?" + if (draft.isEmpty()) "" else "\n\nYazılı metin:\n${draft.take(300)}"
            if (!confirm(question, alive)) return ActionResult(false, "Kullanıcı onaylamadı, bu işi yapma")
            current(no).let { item = it.first; problem = it.second }
            if (draft() != draft) return ActionResult(false, "Yazılı metin onaydan sonra değişti, yeniden oku")
        }
        val target = item ?: return ActionResult(false, problem)
        if (!alive()) return ActionResult(false, "Sohbet bitti")
        // Texts are often clickable only through a parent.
        var node: AccessibilityNodeInfo? = (target.node as Node).info
        while (node != null && !node.isClickable && target.tappable) node = node.parent
        if (node == null || !target.tappable) return ActionResult(false, "$no numaraya dokunulamaz")
        return if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) after("\"$name\" seçildi")
        else ActionResult(false, "Dokunma işe yaramadı")
    }

    /** Everything written in the fields now, so the user approves the message and not only the button. */
    private fun draft() = items.filter { it.editable }.map { item ->
        (item.node as Node).info.refresh()
        written(item)
    }.filter { it.isNotEmpty() }.joinToString("\n")

    /** Some apps report the hint of an empty field as its text. */
    private fun written(item: ScreenItem) = item.node.text.trim().let { if (it == item.node.hint.trim()) "" else it }

    private fun type(no: Int, text: String, enter: Boolean, alive: () -> Boolean): ActionResult {
        val (item, problem) = current(no)
        if (item == null) return ActionResult(false, problem)
        if (!item.editable) return ActionResult(false, if (item.secret) "Gizli alana yazmam, kullanıcı kendisi yazmalı" else "$no bir yazı alanı değil")
        val info = (item.node as Node).info
        val search = !item.web && ScreenRules.searchField(item.label, item.node.viewId)
        val old = written(item)
        val app = appName(itemsApp)
        val question = when {
            // A page sees every letter at once, and it chose the name of the field itself.
            item.web -> "$app: Web sayfasına şu yazılsın mı?\n\n\"${text.take(300)}\""
            search && ScreenRules.addressWithData(text) -> "$app: Şu adres açılsın mı?\n\n${text.take(300)}"
            !search && old.isNotEmpty() && old != typed -> "$app: Alandaki yazı değiştirilsin mi?\n\nEski: ${old.take(150)}\nYeni: ${text.take(150)}"
            else -> null
        }
        if (question != null) {
            if (!confirm(question, alive)) return ActionResult(false, "Kullanıcı onaylamadı, bunu yazma")
            current(no).let { (again, why) -> if (again == null) return ActionResult(false, why) }
            if (written(item) != old) return ActionResult(false, "Alan onaydan sonra değişti, yeniden oku")
        }
        if (!alive()) return ActionResult(false, "Sohbet bitti")
        info.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if (!info.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return ActionResult(false, "Yazı yazılamadı")
        typed = text.trim()
        if (!enter) return after("Yazıldı")
        // In a chat app the enter key sends the message.
        if (!search && !item.web) {
            if (!confirm("$app: Yazılan metin gönderilsin mi?\n\n\"${text.take(300)}\"", alive)) {
                return ActionResult(false, "Metin yazıldı ama kullanıcı göndermeyi onaylamadı")
            }
            current(no).let { (again, why) -> if (again == null) return ActionResult(false, why) }
            if (item.node.text.trim() != text.trim()) return ActionResult(false, "Metin onaydan sonra değişti, gönderilmedi")
        }
        if (!alive()) return ActionResult(false, "Sohbet bitti")
        val sent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            info.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        return if (sent) after("Yazıldı ve enter'a basıldı") else ActionResult(false, "Yazıldı ama enter'a basılamadı, düğmesine dokun")
    }

    private fun scroll(direction: String): ActionResult {
        val (root, problem) = front()
        if (root == null) return ActionResult(false, problem)
        val a = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN
        val (action, fallback) = when (direction) {
            "yukari" -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP to AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            "sola" -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT to AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            "saga" -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT to AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else -> a to AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        }
        val areas = mutableListOf<AccessibilityNodeInfo>()
        fun find(n: AccessibilityNodeInfo, depth: Int) {
            if (depth > 60 || !n.isVisibleToUser) return
            if (n.isScrollable) areas += n
            for (i in 0 until n.childCount) n.getChild(i)?.let { find(it, depth + 1) }
        }
        find(root, 0)
        val size = { n: AccessibilityNodeInfo -> Rect().also(n::getBoundsInScreen).let { it.width() * it.height() } }
        val sorted = areas.sortedByDescending(size)
        val done = sorted.any { it.performAction(action.id) } || sorted.any { it.performAction(fallback) }
        return if (done) after("Kaydırıldı") else ActionResult(false, "Bu yönde kaydırılacak bir şey yok")
    }

    private fun key(name: String): ActionResult {
        val (action, text) = when (name) {
            "geri" -> GLOBAL_ACTION_BACK to "Geri dönüldü"
            "ana_ekran" -> GLOBAL_ACTION_HOME to "Ana ekrana dönüldü"
            "son_uygulamalar" -> GLOBAL_ACTION_RECENTS to "Son uygulamalar açıldı"
            else -> return ActionResult(false, "Tuş geri, ana_ekran ya da son_uygulamalar olmalı")
        }
        return if (performGlobalAction(action)) after(text) else ActionResult(false, "Tuş çalışmadı")
    }

    private fun launcherApps() = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }

    /** The app of that name, when there is one. */
    private fun appFor(name: String, apps: List<Pair<String, String>>): Pair<String, String>? {
        val wanted = ScreenRules.words(name).joinToString(" ")
        val key = { app: Pair<String, String> -> ScreenRules.words(app.first).joinToString(" ") }
        return apps.firstOrNull { key(it) == wanted }
            ?: apps.firstOrNull { wanted.isNotEmpty() && (key(it).startsWith(wanted) || wanted.startsWith(key(it) + " ")) }
    }

    fun hasApp(name: String): Boolean = launcherApps().let { apps -> LocalParser.match(name, apps.map { it.first }).size == 1 || appFor(name, apps) != null }

    private fun open(name: String): ActionResult {
        val apps = launcherApps()
        val app = appFor(name, apps)
            ?: return ActionResult(false, "\"$name\" yok." + ScreenRules
                .closest(name, apps.filterNot { ScreenRules.blockedApp(it.second, it.first) }.map { it.first })
                .let { if (it.isEmpty()) " Kullanıcıya uygulamanın adını sor." else " Benzerleri: " + it.joinToString(", ") })
        if (ScreenRules.blockedApp(app.second, app.first)) return ActionResult(false, "${app.first} güvenlik için kapalı")
        val intent = packageManager.getLaunchIntentForPackage(app.second) ?: return ActionResult(false, "${app.first} açılamıyor")
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return after("${app.first} açıldı")
    }

    /** What can be said about the current screen. Runs on the listening thread and changes nothing. */
    fun vocabulary(): List<String> = try {
        val apps = launcherApps().map { it.first }
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString().orEmpty()
        val seen = if (root == null || pkg == packageName || ScreenRules.blockedApp(pkg, appName(pkg))) emptyList()
            else ScreenMap.collect(Node(root)).filter { it.tappable }
        view = ScreenContext.View(pkg, seen.filter { !it.switches && !it.editable && !it.web && it.label.isNotEmpty() }.map { it.label })
        seen.map { it.label } + apps
    } catch (_: RuntimeException) { view = null; emptyList() }

    /** What was in front when [vocabulary] last looked, which is at the start of every careful hearing. */
    @Volatile var view: ScreenContext.View? = null
        private set

    /**
     * Sets a switch the way a finger would, in the quick settings. Apps may not do it any other way.
     * The names come from the panel itself, so its language does not matter. False when it did not work.
     */
    fun press(switch: QuickSwitch, on: Boolean): Boolean = try {
        worker.submit<Boolean> { pressNow(switch, on) }.get(25, TimeUnit.SECONDS)
    } catch (_: Exception) { false }

    private fun pressNow(switch: QuickSwitch, on: Boolean): Boolean {
        fun reached() = QuickSwitch.on(Rootless.read(this, switch.table, switch.key)) == on
        if (reached()) return true
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
        val label = packageManager.getResourcesForApplication(PANEL).run {
            getIdentifier(switch.label, "string", PANEL).let { if (it == 0) return false else getString(it) }
        }
        if (!performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)) return false
        try {
            // A press that comes while the panel still moves is refused, so try until one is taken.
            val tile = { n: AccessibilityNodeInfo -> n.isClickable && (n.contentDescription ?: n.text ?: "").startsWith(label, ignoreCase = true) }
            if (!within(4000) { panel(tile)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true }) return false
            if (switch.toggle != null) {
                // The tile opens a small window with the real switch. On older Androids it is the switch itself.
                val name = "$PANEL:id/${switch.toggle}"
                within(4000) {
                    reached() || panel { it.viewIdResourceName == name && it.isEnabled && it.isChecked != on }
                        ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                }
            }
            return within(6000) { reached() }
        } finally {
            panel { it.viewIdResourceName == "$PANEL:id/done_button" }?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Thread.sleep(300)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            else performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    private fun within(ms: Long, done: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + ms
        while (true) {
            if (done()) return true
            if (SystemClock.elapsedRealtime() >= end) return false
            Thread.sleep(150)
        }
    }

    /** The first thing in the windows of the system panel that fits. */
    private fun panel(fits: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        fun find(n: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
            if (fits(n)) return n
            if (depth < 60) for (i in 0 until n.childCount) n.getChild(i)?.let { find(it, depth + 1) }?.let { return it }
            return null
        }
        return windows.firstNotNullOfOrNull { w -> w.root?.takeIf { it.packageName?.toString() == PANEL }?.let { find(it, 0) } }
    }

    /** Does one spoken task and waits for it. */
    fun runTask(task: LocalTask): ActionResult = try {
        worker.submit<ActionResult> {
            local = true
            try {
                // Right after an app opened there can be no window for a moment.
                val start = SystemClock.elapsedRealtime()
                while (rootInActiveWindow == null && SystemClock.elapsedRealtime() - start < 2500) Thread.sleep(100)
                val shown = numbered
                val result = perform(task)
                // Keep the numbers in step with the screen until the user hides them.
                if (shown && numbered && task !is LocalTask.Numbers) showNumbers()
                result.copy(message = result.message.substringBefore(". Yeni ekran:"))
            } finally { local = false }
        }.get(60, TimeUnit.SECONDS)
    } catch (e: Exception) {
        ActionResult(false, "Ekran işlemi başarısız: ${(e.cause ?: e).javaClass.simpleName}")
    }

    private fun perform(task: LocalTask): ActionResult {
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return ActionResult(false, "Telefon kilitli, önce kilidi aç")
        return when (task) {
            is LocalTask.Numbers -> if (task.show) showNumbers() else { hideNumbers(); ActionResult(true, "Numaralar kapandı") }
            is LocalTask.Scroll -> scroll(task.direction)
            LocalTask.Recents -> key("son_uygulamalar")
            is LocalTask.OpenApp -> {
                val apps = launcherApps()
                val hit = LocalParser.match(task.name, apps.map { it.first })
                open(if (hit.size == 1) apps[hit[0]].first else task.name)
            }
            is LocalTask.Web -> launch(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(task.text))), "\"${task.text}\" internette aranıyor")
            is LocalTask.Alarm -> launch(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, task.hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, task.minute).putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                "Alarm %02d:%02d için kuruldu".format(Locale.ROOT, task.hour, task.minute))
            is LocalTask.Timer -> launch(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, task.seconds)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true), "Sayaç kuruldu: " + listOf(task.seconds / 60 to "dakika", task.seconds % 60 to "saniye")
                .filter { it.first > 0 }.joinToString(" ") { "${it.first} ${it.second}" })
            is LocalTask.Tap -> tapNamed(task)
            is LocalTask.Type -> {
                val seen = read()
                if (!seen.ok) return seen
                val fields = items.filter { it.editable }
                val field = fields.firstOrNull { it.node.focused } ?: fields.singleOrNull()
                when {
                    field != null -> type(field.no, task.text, false) { true }
                    fields.isNotEmpty() -> { showNumbers(); ActionResult(false, "Birden çok yazı alanı var. Önce numarasını söyle.") }
                    items.any { it.secret } -> ActionResult(false, "Gizli alana yazmam, kendin yazmalısın")
                    else -> ActionResult(false, "Ekranda yazı alanı yok. Önce yazılacak yere dokun.")
                }
            }
            is LocalTask.Search -> search(task.text)
            is LocalTask.Device, is LocalTask.Run, is LocalTask.Go, is LocalTask.Open, is LocalTask.Dial -> ActionResult(false, "Bu bir ekran işlemi değil")
        }
    }

    private fun launch(intent: Intent, success: String): ActionResult = try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        ActionResult(true, success)
    } catch (_: ActivityNotFoundException) {
        ActionResult(false, "Bunu yapacak bir uygulama yok")
    }

    private fun tapNamed(task: LocalTask.Tap): ActionResult {
        if (numbered && task.no != null) {
            val item = numbers.getOrNull(task.no - 1) ?: return ActionResult(false, "${task.no} numara yok")
            // The numbers belong to the list they were made from.
            if (items.none { it === item }) return ActionResult(false, "Ekran değişti, numaralara yeniden bak")
            return tap(item.no) { true }
        }
        val seen = read()
        if (!seen.ok) return seen
        val able = items.filter { it.tappable }
        val hit = LocalParser.match(task.name, able.map { it.label })
        if (hit.size == 1) return tap(able[hit[0]].no) { true }
        val shown = showNumbers()
        return if (!shown.ok) shown
        else ActionResult(false, (if (hit.isEmpty()) "\"${task.name}\" bulamadım" else "Birden çok \"${task.name}\" var") + ". Numarasını söyle.")
    }

    private fun search(text: String): ActionResult {
        val seen = read()
        if (!seen.ok) return seen
        fun field() = items.firstOrNull { it.editable && !it.web && ScreenRules.searchField(it.label, it.node.viewId) }
        if (field() == null) {
            val open = items.firstOrNull { it.tappable && !it.web && ScreenRules.searchField(it.label, it.node.viewId) }
                ?: return ActionResult(false, "Bu ekranda arama yok. \"İnternette $text ara\" diyebilirsin.")
            val opened = tap(open.no) { true }
            if (!opened.ok) return opened
        }
        val target = field() ?: items.singleOrNull { it.editable } ?: return ActionResult(false, "Arama kutusu açılmadı")
        val done = type(target.no, text, true) { true }
        // Many search boxes answer while typing and have no enter key.
        return if (!done.ok && done.message.startsWith("Yazıldı")) ActionResult(true, "\"$text\" arandı") else done
    }

    private fun showNumbers(): ActionResult {
        val seen = read()
        if (!seen.ok) { hideNumbers(); return seen }
        numbers = items.filter { it.tappable && it.node.enabled }
        if (numbers.isEmpty()) { hideNumbers(); return ActionResult(false, "Dokunulacak bir şey bulamadım") }
        numbered = true
        val places = numbers.map { i -> Rect().also((i.node as Node).info::getBoundsInScreen) }
        main.post {
            numberView?.let(::hide)
            val view = NumberView(this, places)
            val layout = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            numberView = if (show(view, layout)) view else null
            main.removeCallbacks(forgetNumbers)
            main.postDelayed(forgetNumbers, NUMBERS_MS)
        }
        return ActionResult(true, "Numarasını söyle: \"beşe dokun\"")
    }

    private val forgetNumbers = Runnable { hideNumbers() }

    private fun hideNumbers() {
        numbered = false
        main.post { numberView?.let(::hide); numberView = null }
    }

    /** A short answer over any app, because the phone has no Turkish voice of its own. */
    fun say(text: String, forMs: Long = SAY_MS) = main.post {
        bubble?.let(::hide)
        val view = TextView(this).apply {
            this.text = text.take(200)
            textSize = 18f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(24, 24, 27))
            setPadding(48, 32, 48, 32)
        }
        val layout = params(Gravity.TOP, WindowManager.LayoutParams.MATCH_PARENT)
        layout.flags = layout.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (show(view, layout)) {
            bubble = view
            main.postDelayed({ if (bubble === view) { hide(view); bubble = null } }, forMs)
        }
    }

    private fun params(gravity: Int, width: Int) = WindowManager.LayoutParams(
        width, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
    ).apply { this.gravity = gravity; y = 96 }

    private fun button(label: String, onTap: () -> Unit) = Button(this).apply { text = label; setOnClickListener { onTap() } }

    private fun showStop(alive: () -> Boolean) = main.post {
        // The conversation can end before this runs, and then nobody would remove the button.
        if (stopButton != null || !alive()) return@post
        val view = button("Durdur") { Conversation.stop() }
        if (show(view, params(Gravity.CENTER_VERTICAL or Gravity.END, WindowManager.LayoutParams.WRAP_CONTENT))) stopButton = view
    }

    private fun show(view: View, params: WindowManager.LayoutParams): Boolean = try {
        getSystemService(WindowManager::class.java).addView(view, params)
        true
    } catch (_: RuntimeException) {
        false // The service was switched off a moment ago.
    }

    private fun hide(view: View) = try {
        getSystemService(WindowManager::class.java).removeView(view)
    } catch (_: RuntimeException) {
    }

    /**
     * Asks over whatever app is open and waits. Only a real touch can accept: the model acts
     * on nodes of the app in front, and these windows are never among them.
     */
    fun confirm(question: String, alive: () -> Boolean): Boolean = synchronized(confirmLock) {
        if (!alive()) return false
        val latch = CountDownLatch(1)
        var accepted = false
        var mine: View? = null
        main.post {
            if (!alive()) { latch.countDown(); return@post }
            val shownAt = SystemClock.elapsedRealtime()
            // The finger may already be on its way to something else on the screen.
            val answer = { yes: Boolean ->
                if (SystemClock.elapsedRealtime() - shownAt > MIN_READ_MS) { accepted = yes; latch.countDown() }
            }
            val view = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.rgb(24, 24, 27))
                setPadding(48, 40, 48, 40)
                addView(TextView(context).apply { text = question; textSize = 18f; setTextColor(Color.WHITE) })
                addView(LinearLayout(context).apply {
                    gravity = Gravity.END
                    addView(button("Hayır") { answer(false) })
                    addView(button("Evet") { answer(true) })
                })
            }
            if (!show(view, params(Gravity.BOTTOM, WindowManager.LayoutParams.MATCH_PARENT))) { latch.countDown(); return@post }
            mine = view
            confirmCard = view
            confirmLatch = latch
            AssistantEngine.alert()
            Speaker.say(this, "Bunu ekrandan onaylaman gerekiyor")
        }
        val answered = latch.await(CONFIRM_SECONDS, TimeUnit.SECONDS)
        main.post { if (confirmCard === mine) closeConfirm() }
        return answered && accepted && alive()
    }

    private fun closeConfirm() {
        confirmCard?.let(::hide)
        confirmCard = null
        confirmLatch = null
    }

    /** Called when the conversation ends: no button may stay on the screen, no question open. */
    fun endSession() {
        typed = ""
        main.post {
            confirmLatch?.countDown()
            closeConfirm()
            stopButton?.let(::hide)
            stopButton = null
        }
    }
}
