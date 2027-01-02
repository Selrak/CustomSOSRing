package com.lorenzomarci.sosring

import android.Manifest
import android.animation.ObjectAnimator
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.lorenzomarci.sosring.databinding.FragmentHomeBinding
import com.lorenzomarci.sosring.databinding.ItemHomeRowBinding
import com.lorenzomarci.sosring.databinding.ItemNoticeBinding
import com.lorenzomarci.sosring.databinding.ItemShortcutBinding
import java.util.UUID

/** The only screen of everyday use: state, shortcuts, accesses in progress, VIPs. */
class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private lateinit var prefs: PrefsManager
    private lateinit var store: TemporaryAuthorizationStore
    private var vipsOpen = false
    private var shown: List<Any?>? = null

    private val clock = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            (activity as? MainActivity)?.run { accessToShow?.let { accessToShow = null; blink(it, System.currentTimeMillis() + BLINK_MS) } }
            clock.postDelayed(this, REFRESH_MS)
        }
    }

    private val runtimePermissions = buildList {
        add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        // Refused twice, Android no longer asks: only the app settings can grant them.
        if (results.any { !it.value && !shouldShowRequestPermissionRationale(it.key) }) openAppSettings()
    }
    private val askContacts = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) pickVip.launch(null) }
    private val pickVip = registerForActivityResult(ActivityResultContracts.PickContact()) { it?.let(::addPickedVip) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        prefs = PrefsManager(requireContext())
        store = TemporaryAuthorizationStore(requireContext())
        shown = null
        binding.homeStatus.setOnClickListener { showPauseChoice() }
        binding.homeAddShortcut.setOnClickListener { open(AccessFragment.forShortcut()) }
        binding.homeAddAccess.setOnClickListener { open(AccessFragment.forAccess()) }
        binding.homeAddShortcut.contentDescription = getString(R.string.shortcut_new)
        binding.homeAddAccess.contentDescription = getString(R.string.access_new)
        binding.homeVip.setOnClickListener { vipsOpen = !vipsOpen; refresh() }
    }

    override fun onResume() {
        super.onResume()
        startMonitoring()
        ContactPhotos.forgetOthers(requireContext())
        loadPhotos(again = true)
        ContactSuggestions.refresh(requireContext(), store.usedPeople())
        clock.post(tick)
    }

    override fun onPause() {
        super.onPause()
        clock.removeCallbacks(tick)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        undoBar?.dismiss()   // later, "Undo" would erase what was changed in between
        _binding = null
    }

    private fun open(fragment: Fragment) = (activity as? MainActivity)?.open(fragment)

    // --- display

    private var photosRead = 0

    private fun loadPhotos(again: Boolean) = ContactPhotos.load(requireContext(), ContactPhotos.people(requireContext()), again) {
        photosRead++
        refresh()
    }

    private fun disc(people: List<AccessPerson>, everyone: Boolean, groups: DiscussionScope = DiscussionScope()) = PhotoDisc.draw(requireContext(), everyone,
        // A group has no photo: the drawing for several people, unless someone has one.
        people.map { ContactPhotos.cached(it) }.let { if (groups.hasGroups && it.all { photo -> photo == null }) it + listOf(null, null) else it }, resources.getDimensionPixelSize(R.dimen.photo_disc))

    /** In a list, the names stay aligned: without a photo the place stays empty, unless nobody has one. */
    private fun align(views: List<ImageView>) {
        val any = views.any { it.drawable != null }
        views.forEach { it.visibility = if (!any) View.GONE else if (it.drawable == null) View.INVISIBLE else View.VISIBLE }
    }

    /** Redraws only when something changed, so that a finger on the screen is not disturbed. */
    private fun refresh() {
        if (_binding == null) return
        loadPhotos(again = false)
        val now = System.currentTimeMillis()
        val stored = store.all()
        val accesses = TemporaryAccessRules.prune(stored, now).also { if (it != stored) store.save(it) }
        val lines = TemporaryAccessRules.display(accesses, now)
        val shortcuts = store.shortcuts()
        val vips = prefs.getContacts()
        val notices = notices()
        val status = status(now)
        val state = listOf(notices.map { it.text }, status, lines, shortcuts, vips, vipsOpen, photosRead, prefs.callAlertMode, prefs.repeatCallWindowMinutes)
        if (state == shown) return
        shown = state

        binding.homeNotices.removeAllViews()
        notices.forEach { n ->
            ItemNoticeBinding.inflate(layoutInflater, binding.homeNotices, true).apply {
                noticeText.setText(n.text)
                noticeAction.setText(n.button)
                noticeAction.setOnClickListener { n.action() }
            }
        }
        // Without the permissions, the notices above already say it.
        binding.homeStatus.isVisible = status != null
        binding.homeStatus.text = status
        showShortcuts(shortcuts, accesses, now)
        val (current, over) = lines.partition { it.state == AccessState.RUNNING || it.state == AccessState.PLANNED }
        showLines(binding.homeAccesses, current, now)
        if (current.isEmpty()) binding.homeAccesses.addView(emptyText(R.string.home_no_access))
        showLines(binding.homeOver, over, now)
        binding.homeOverTitle.isVisible = over.isNotEmpty()
        showVips(vips)
        blinking?.let { (id, until) -> blink(id, until) }
    }

    private fun showLines(list: LinearLayout, lines: List<AccessLine>, now: Long) {
        list.removeAllViews()
        val numbered = lines.any { it.number != null }
        lines.forEachIndexed { i, line ->
            val view = row(line, now, numbered)
            // A gap between the groups in conflict, and before those without any.
            if (i > 0 && line.group != lines[i - 1].group) {
                (view.layoutParams as LinearLayout.LayoutParams).topMargin = resources.getDimensionPixelSize(R.dimen.conflict_gap)
            }
            list.addView(view)
        }
        align(list.children.mapNotNull { it.findViewById<ImageView>(R.id.rowPhoto) }.toList())
    }

    private var blinking: Pair<String, Long>? = null

    /** Shows which access was touched in the notification. Goes on if the list is redrawn meanwhile. */
    private fun blink(id: String, until: Long) {
        val left = until - System.currentTimeMillis()
        val row = (binding.homeAccesses.children + binding.homeOver.children).firstOrNull { it.tag == id }
        blinking = if (left <= 0 || row == null) null else id to until
        if (blinking == null) return
        row!!.post { row.requestRectangleOnScreen(Rect(0, 0, row.width, row.height)) }
        ObjectAnimator.ofFloat(row, View.ALPHA, 1f, 0.15f, 1f).apply {
            duration = BLINK_MS / BLINKS
            repeatCount = (left / duration).toInt().coerceAtLeast(1) - 1
            start()
        }
    }

    private fun emptyText(text: Int) = TextView(requireContext()).apply {
        setText(text)
        setTextColor(ContextCompat.getColor(context, R.color.ink_secondary))
        textSize = 14f
    }

    private fun status(now: Long): String? {
        val until = prefs.pauseUntil
        return when {
            !monitoringAllowed() -> null
            until == PausePolicy.UNTIL_LIFTED -> getString(R.string.status_paused_vip, getString(R.string.status_paused))
            PausePolicy.isPaused(until, now) -> getString(R.string.status_paused_vip,
                getString(R.string.status_paused_until, AccessLabels.moment(requireContext(), until, now)))
            else -> getString(R.string.status_active)
        }
    }

    private fun showShortcuts(shortcuts: List<AccessShortcut>, accesses: List<TemporaryAuthorization>, now: Long) {
        binding.homeShortcuts.removeAllViews()
        if (shortcuts.isEmpty()) binding.homeShortcuts.addView(emptyText(R.string.home_no_shortcut))
        shortcuts.chunked(2).forEach { pair ->
            val line = LinearLayout(requireContext()).apply { isBaselineAligned = false }
            pair.forEach { s ->
                val running = accesses.firstOrNull { it.shortcutId == s.id && TemporaryAuthorizationPolicy.isActive(it, now) }
                ItemShortcutBinding.inflate(layoutInflater, line, true).apply {
                    disc(s.people, s.everyone, s.discussions).let { shortcutPhoto.setImageBitmap(it); shortcutPhoto.isVisible = it != null }
                    shortcutTitle.text = AccessLabels.names(requireContext(), s)
                    shortcutDetail.text = AccessLabels.shortcut(requireContext(), s, running, now)
                    if (running != null) {
                        root.setCardBackgroundColor(ThemeManager.color(requireContext(), com.google.android.material.R.attr.colorPrimaryContainer))
                        val ink = ThemeManager.color(requireContext(), com.google.android.material.R.attr.colorOnPrimaryContainer)
                        shortcutTitle.setTextColor(ink)
                        shortcutDetail.setTextColor(ink)
                    }
                    root.setOnClickListener { tap(s) }
                    root.setOnLongClickListener { shortcutMenu(it, s); true }
                }
            }
            if (pair.size == 1) line.addView(Space(requireContext()), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                val margin = resources.getDimensionPixelSize(R.dimen.shortcut_margin)
                setMargins(margin, margin, margin, margin)
            })
            binding.homeShortcuts.addView(line)
        }
    }

    private fun row(line: AccessLine, now: Long, numbered: Boolean): View {
        val a = line.access
        val current = line.state == AccessState.RUNNING || line.state == AccessState.PLANNED
        return ItemHomeRowBinding.inflate(layoutInflater, binding.homeAccesses, false).apply {
            rowNumber.isVisible = numbered
            rowNumber.text = line.number?.toString().orEmpty()
            disc(a.people, a.everyone, a.discussions)?.let(rowPhoto::setImageBitmap)
            if (!current) rowPhoto.alpha = 0.5f
            rowTitle.text = AccessLabels.names(requireContext(), a)
            rowDetail.text = AccessLabels.access(requireContext(), line, now)
            if (!current) {
                rowTitle.setTypeface(rowTitle.typeface, Typeface.ITALIC)
                rowDetail.setTypeface(rowDetail.typeface, Typeface.ITALIC)
                rowTitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.ink_secondary))
            }
            val by = TemporaryAccessRules.defaultExtension(a)
            rowExtend.isVisible = !(current && a.endMillis == null)
            rowExtend.text = AccessLabels.extension(requireContext(), by)
            rowExtend.setOnClickListener {
                change { list, t -> list.map { if (it.id == a.id) TemporaryAccessRules.extend(it, by, t) else it } }
                announce(a.id)
            }
            rowStop.isVisible = current
            rowStop.setOnClickListener {
                change { list, t -> list.map { if (it.id == a.id) TemporaryAccessRules.stop(it, t) else it } }
                forgetReminder(a.id)
                announce(a.id)
            }
            root.tag = a.id
            root.setOnClickListener { open(AccessFragment.forAccess(a.id)) }
            root.setOnLongClickListener { accessMenu(it, a, current); true }
        }.root
    }

    // --- actions on accesses and shortcuts

    private var undoBar: Snackbar? = null
    private var beforeChange: List<TemporaryAuthorization> = emptyList()

    private fun change(edit: (List<TemporaryAuthorization>, Long) -> List<TemporaryAuthorization>) {
        beforeChange = store.all()
        store.save(edit(beforeChange, System.currentTimeMillis()))
        refresh()
    }

    /** Says what was just done, with "Undo". */
    private fun announce(id: String) {
        val a = store.all().firstOrNull { it.id == id } ?: return
        val before = beforeChange
        undoBar = Snackbar.make(binding.root, AccessLabels.names(requireContext(), a) + " " +
            if (a.stoppedMillis != null) getString(R.string.access_stopped)
            else AccessLabels.running(requireContext(), a, System.currentTimeMillis()), Snackbar.LENGTH_LONG)
            .setAction(R.string.undo) { store.save(before); refresh() }.apply { show() }
    }

    private fun tap(s: AccessShortcut) {
        val before = store.all()
        val now = System.currentTimeMillis()
        val after = TemporaryAccessRules.tap(before, s, now, UUID.randomUUID().toString(), store.nightHours)
        if (after == before) return   // a double tap: "Undo" still concerns the first one
        change { _, _ -> after }
        after.firstOrNull { it.shortcutId == s.id && (it.stoppedMillis == now || it.activatedMillis == now) }?.let {
            if (it.stoppedMillis != null) forgetReminder(it.id)
            announce(it.id)
        }
    }

    private fun forgetReminder(id: String) = TemporaryEscalation.accessStopped(requireContext(), id)

    private fun menu(anchor: View, vararg items: Pair<Int, () -> Unit>) = PopupMenu(requireContext(), anchor).apply {
        items.forEachIndexed { i, (label, _) -> menu.add(0, i, i, label) }
        setOnMenuItemClickListener { items[it.itemId].second(); true }
    }.show()

    private fun shortcutMenu(anchor: View, s: AccessShortcut) = menu(anchor,
        R.string.menu_edit to { open(AccessFragment.forShortcut(s.id)); Unit },
        R.string.menu_delete to { store.saveShortcuts(store.shortcuts().filterNot { it.id == s.id }); refresh() })

    private fun accessMenu(anchor: View, a: TemporaryAuthorization, current: Boolean) = menu(anchor, *listOfNotNull<Pair<Int, () -> Unit>>(
        R.string.menu_edit to { open(AccessFragment.forAccess(a.id)); Unit },
        if (store.shortcuts().any { it.id == a.shortcutId }) null else R.string.access_keep to {
            val shortcut = AccessForm.shortcutFrom(a, UUID.randomUUID().toString())
            store.saveShortcuts(store.shortcuts() + shortcut)
            store.upsert(a.copy(shortcutId = shortcut.id))
            refresh()
        },
        if (current) null else R.string.menu_delete to { store.delete(a.id); refresh() }
    ).toTypedArray())

    private fun showPauseChoice() {
        val now = System.currentTimeMillis()
        val tomorrow = PausePolicy.tomorrow(now, store.nightHours)
        val choices = buildList {
            if (prefs.isPaused) add(getString(R.string.pause_resume) to 0L)
            add(getString(R.string.duration_hours, 1) to now + 3_600_000L)
            add(getString(R.string.duration_hours, 4) to now + 4 * 3_600_000L)
            add(getString(R.string.pause_tomorrow, AccessLabels.moment(requireContext(), tomorrow, now)) to tomorrow)
            add(getString(R.string.pause_until_lifted) to PausePolicy.UNTIL_LIFTED)
        }
        MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.pause_title)
            .setItems(choices.map { it.first }.toTypedArray()) { _, i -> prefs.pauseUntil = choices[i].second; refresh() }
            .show()
    }

    // --- VIPs

    private fun showVips(vips: List<VipContact>) {
        binding.homeVip.text = getString(R.string.home_vip, vips.size)
        binding.homeVip.setIconResource(if (vipsOpen) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down)
        binding.homeVips.removeAllViews()
        binding.homeVips.isVisible = vipsOpen
        if (!vipsOpen) return
        vips.forEach { vip ->
            ItemHomeRowBinding.inflate(layoutInflater, binding.homeVips, true).apply {
                rowNumber.isVisible = false
                rowExtend.isVisible = false
                rowStop.isVisible = false
                disc(listOf(ContactPhotos.of(vip)), false)?.let(rowPhoto::setImageBitmap)
                rowTitle.text = vip.name
                val mode = vip.callAlertMode.takeUnless { it == CallAlertMode.INHERIT } ?: prefs.callAlertMode
                rowDetail.text = (if (vip.moreNumbers.isEmpty()) vip.number else getString(R.string.vip_numbers, vip.numbers.size)) +
                    " · " + getString(if (mode == CallAlertMode.SECOND) R.string.vip_second_call else R.string.vip_first_call)
                root.setOnClickListener { vipMenu(it, vip) }
            }
        }
        align(binding.homeVips.children.mapNotNull { it.findViewById<ImageView>(R.id.rowPhoto) }.toList())
        MaterialButton(requireContext(), null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            setText(R.string.btn_add)
            setIconResource(R.drawable.ic_plus)
            contentDescription = getString(R.string.add_choice_title)
            setOnClickListener { addVip() }
            binding.homeVips.addView(this, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun saveVips(list: List<VipContact>) {
        prefs.saveContacts(list)
        CallMonitorService.getInstance()?.refreshNotification()
        refresh()
    }

    private fun vipMenu(anchor: View, vip: VipContact) = menu(anchor,
        R.string.menu_edit to { editVip(vip) },
        R.string.vip_call_rule to { chooseVipRule(vip) },
        R.string.menu_delete to { removeVip(vip) })

    private fun addVip() {
        MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.add_choice_title)
            .setItems(arrayOf(getString(R.string.choice_from_contacts), getString(R.string.choice_manual))) { _, i ->
                when {
                    i == 1 -> askVip(R.string.add_choice_title, "", "", R.string.btn_add) { saveVips(prefs.getContacts() + it) }
                    granted(Manifest.permission.READ_CONTACTS) -> pickVip.launch(null)
                    else -> askContacts.launch(Manifest.permission.READ_CONTACTS)
                }
            }.show()
    }

    private fun addPickedVip(uri: Uri) {
        val (name, options) = PickedContactReader.read(requireContext(), uri)
        if (options.isEmpty()) return toast(getString(R.string.no_phone_found))
        saveVips(ContactImportPolicy.addVip(name, PersonNumbers.own(requireContext(), options.map { it.number }), prefs.getContacts())
            ?: return toast(getString(R.string.contact_numbers_already_added)))
    }

    private fun askVip(title: Int, name: String, number: String, button: Int, onDone: (VipContact) -> Unit) =
        askNameAndNumber(title, name, number, button) { n, p ->
            val valid = n.isNotEmpty() && p.count(Char::isDigit) >= 4
            if (valid) onDone(VipContact(n, p)) else toast(getString(R.string.contact_invalid_input))
            valid
        }

    private fun editVip(vip: VipContact) = askVip(R.string.edit_contact_title, vip.name, vip.number, R.string.btn_save) { new ->
        VipMessageAlerts.onContactChanged(requireContext(), vip.number, new.number)
        saveVips(prefs.getContacts().map { if (it == vip) vip.copy(name = new.name, number = new.number,
            moreNumbers = if (PhoneUtils.matches(vip.number, new.number)) vip.moreNumbers else emptyList()) else it })
    }

    private fun chooseVipRule(vip: VipContact) {
        val modes = listOf(CallAlertMode.INHERIT, CallAlertMode.FIRST, CallAlertMode.SECOND)
        val labels = arrayOf(getString(R.string.call_mode_inherit), getString(R.string.call_mode_first),
            getString(R.string.call_mode_second, prefs.repeatCallWindowMinutes))
        MaterialAlertDialogBuilder(requireContext()).setTitle(vip.name)
            .setSingleChoiceItems(labels, modes.indexOf(vip.callAlertMode)) { dialog, i ->
                saveVips(prefs.getContacts().map { if (it == vip) vip.copy(callAlertMode = modes[i]) else it })
                dialog.dismiss()
            }.show()
    }

    private fun removeVip(vip: VipContact) {
        MaterialAlertDialogBuilder(requireContext()).setMessage(getString(R.string.remove_contact_msg, vip.name, vip.number))
            .setPositiveButton(R.string.btn_remove) { _, _ ->
                VipMessageAlerts.onContactRemoved(requireContext(), vip.number)
                saveVips(prefs.getContacts() - vip)
            }.setNegativeButton(R.string.btn_cancel, null).show()
    }

    private fun toast(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show()

    // --- permissions and monitoring

    private class Notice(val text: Int, val button: Int, val action: () -> Unit)

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED

    private fun dndGranted() = (requireContext().getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted

    private fun monitoringAllowed() = ServiceEnableGate.canEnable(
        granted(Manifest.permission.READ_PHONE_STATE), granted(Manifest.permission.READ_CALL_LOG), dndGranted(),
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || granted(Manifest.permission.POST_NOTIFICATIONS))

    /** No switch: the monitoring runs as soon as it is allowed to. */
    private fun startMonitoring() {
        if (!monitoringAllowed()) return
        prefs.monitoringSetUp = true
        if (CallMonitorService.getInstance() == null) CallMonitorService.start(requireContext())
    }

    private fun notices(): List<Notice> {
        val context = requireContext()
        val missing = buildList {
            if (!runtimePermissions.all(::granted)) add(Notice(R.string.notice_phone, R.string.authorize) {
                askPermissions.launch(runtimePermissions.toTypedArray())
            })
            if (!dndGranted()) add(Notice(R.string.notice_dnd, R.string.authorize) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            })
            if (!VipMessageAlerts.hasNotificationAccess(context)) add(Notice(R.string.notice_messages, R.string.authorize) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            })
        }
        if (missing.isNotEmpty()) return missing
        if (prefs.unknownAppCall) return listOf(Notice(R.string.notice_unknown_call, R.string.home_warn_action_fix) {
            prefs.unknownAppCall = false // Comes back with the next unknown call.
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, "com.whatsapp"))
        })
        val autoRevoke = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !context.packageManager.isAutoRevokeWhitelisted
        val battery = !(context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
        return when (HomeWarningPolicy.decide(true, false, autoRevoke, battery, prefs.autoRevokeWarningDismissed)) {
            HomeWarning.AUTO_REVOKE -> listOf(Notice(R.string.home_warn_auto_revoke, R.string.home_warn_action_fix, ::showAutoRevokeGuide))
            HomeWarning.BATTERY_UNRESTRICTED_NEEDED -> listOf(Notice(R.string.home_warn_battery_unrestricted, R.string.home_warn_action_fix) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            })
            else -> emptyList()
        }
    }

    private fun showAutoRevokeGuide() {
        MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.home_auto_revoke_title).setMessage(R.string.home_auto_revoke_steps)
            .setPositiveButton(R.string.home_auto_revoke_open) { _, _ -> openAppSettings() }
            .setNeutralButton(R.string.home_auto_revoke_dismiss) { _, _ -> prefs.autoRevokeWarningDismissed = true; refresh() }
            .setNegativeButton(R.string.btn_cancel, null).show()
    }

    private fun openAppSettings() =
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${requireContext().packageName}")))

    private companion object {
        const val REFRESH_MS = 10_000L
        const val BLINK_MS = 2_400L
        const val BLINKS = 4
    }
}
