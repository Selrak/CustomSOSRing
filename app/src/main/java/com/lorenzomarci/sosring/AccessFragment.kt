package com.lorenzomarci.sosring

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.NumberPicker
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lorenzomarci.sosring.databinding.FragmentAccessBinding
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.UUID

/** What the panel holds while it is open, kept when the screen turns. */
class AccessPanelModel : ViewModel() {
    var draft: AccessDraft? = null
    var initial: AccessDraft? = null
    var offered: List<AccessPerson> = emptyList()
    var offeredGroups: List<Discussion> = emptyList()
    var suggestionsLoaded = false
    var tick = false
    var more = false
}

/** The panel of an access or a shortcut, to create or change it. */
class AccessFragment : Fragment() {
    private var _binding: FragmentAccessBinding? = null
    private val binding get() = _binding!!
    private lateinit var store: TemporaryAuthorizationStore
    private lateinit var model: AccessPanelModel

    private val isShortcut get() = requireArguments().getBoolean(ARG_SHORTCUT)
    private val editedId: String? get() = requireArguments().getString(ARG_ID)
    private var access: TemporaryAuthorization? = null

    val titleRes: Int get() = when {
        !isShortcut -> if (editedId == null) R.string.access_new else R.string.access_edit
        editedId == null -> R.string.shortcut_new
        else -> R.string.shortcut_edit
    }

    /** Something would be lost by leaving the panel now. */
    val hasChanges: Boolean get() = ::model.isInitialized && (model.draft != model.initial || model.tick)

    private var draft: AccessDraft
        get() = model.draft!!
        set(value) { model.draft = value; render() }

    private val pickContact = registerForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        uri ?: return@registerForActivityResult
        val (name, options) = PickedContactReader.read(requireContext(), uri)
        chooseNumbers(name, options) { chosen -> addPerson(AccessPerson(name, chosen.map { it.number })) }
    }
    private val askContacts = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) pickContact.launch(null) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAccessBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        store = TemporaryAuthorizationStore(requireContext())
        model = ViewModelProvider(this)[AccessPanelModel::class.java]
        val now = System.currentTimeMillis()
        access = if (isShortcut) null else store.all().firstOrNull { it.id == editedId }
        if (model.draft == null) {
            // A name typed by hand gives way to the real one, once its group was seen.
            val initial = initialDraft(now)?.let { d -> seenGroups().let { seen ->
                d.copy(discussions = d.discussions.copy(chosen = distinctGroups(d.discussions.chosen.map { TypedNames.seenAs(it, seen) ?: it }))) } }
            if (initial == null) {   // deleted meanwhile
                parentFragmentManager.popBackStack()
                return
            }
            model.draft = initial
            model.initial = initial
            model.offered = initial.people
            model.offeredGroups = (initial.discussions.chosen +
                TypedNames.offered((store.shortcuts().map { it.discussions } + store.all().map { it.discussions }).flatMap { it.chosen }, seenGroups()))
                .let(::distinctGroups)
        }
        loadSuggestions()
        setUp()
        render()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun initialDraft(now: Long): AccessDraft? {
        val id = editedId
        if (id != null) return if (isShortcut) store.shortcuts().firstOrNull { it.id == id }?.let { AccessForm.draftOf(it) }
            else access?.let { AccessForm.draftOf(it, now) }
        val name = requireArguments().getString(ARG_NAME).orEmpty()
        val number = requireArguments().getString(ARG_NUMBER).orEmpty()
        return AccessDraft(people = if (name.isBlank() && number.isBlank()) emptyList()
            else listOf(AccessPerson(name, listOf(number).filter { it.isNotBlank() })))
    }

    private fun loadSuggestions() {
        if (model.suggestionsLoaded) return
        model.suggestionsLoaded = true
        val context = requireContext().applicationContext
        val used = store.shortcuts().flatMap { it.people } + store.all().flatMap { it.people }
        val target = model
        Thread {
            val found = ContactSuggestions.load(context, used)
            Handler(Looper.getMainLooper()).post {
                target.offered = (target.offered + found).distinctBy(::key)
                if (_binding != null) renderPeople()
            }
        }.start()
    }

    private fun key(p: AccessPerson) = TemporaryAuthorizationPolicy.normalizeName(p.name).ifEmpty { p.numbers.firstOrNull().orEmpty() }

    private fun addPerson(p: AccessPerson) {
        // Same person again: the numbers just chosen replace the former ones.
        model.offered = model.offered.map { if (key(it) == key(p)) p else it }.let { list -> if (list.any { key(it) == key(p) }) list else list + p }
        draft = draft.copy(everyone = false, people = draft.people.filterNot { key(it) == key(p) } + p)
    }

    private fun seenGroups(): List<Discussion> = store.seenDiscussions.map { it.discussion }

    private fun distinctGroups(list: List<Discussion>) =
        list.fold(emptyList<Discussion>()) { kept, d -> if (kept.any { it.isSame(d) }) kept else kept + d }

    private fun changeGroups(change: (DiscussionScope) -> DiscussionScope) { draft = draft.copy(discussions = change(draft.discussions)) }

    private fun addGroup(d: Discussion) {
        model.offeredGroups = distinctGroups(model.offeredGroups + d)
        changeGroups { it.copy(all = false, chosen = distinctGroups(it.chosen + d)) }
    }

    /** The groups seen for a year, the latest first; any other by its name. */
    private fun chooseGroup() {
        val seen = seenGroups().filterNot { d -> draft.discussions.chosen.any { it.isSame(d) } }
        if (seen.isEmpty()) return typeGroup()
        MaterialAlertDialogBuilder(requireContext())
            .setItems(seen.map { d -> listOfNotNull(d.name, d.app?.let(::appName)).joinToString(" · ") }.toTypedArray()) { _, i -> addGroup(seen[i]) }
            .setNeutralButton(R.string.group_type) { _, _ -> typeGroup() }
            .setNegativeButton(R.string.btn_cancel, null).show()
    }

    private fun typeGroup() {
        val box = layoutInflater.inflate(R.layout.dialog_group_name, null)
        val field = box.findViewById<android.widget.EditText>(R.id.groupNameField)
        MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.group_type_title).setView(box)
            .setPositiveButton(R.string.btn_add) { _, _ ->
                val typed = Discussion(null, field.text.toString().trim())
                if (typed.name.isNotEmpty()) addGroup(TypedNames.seenAs(typed, seenGroups()) ?: typed)
            }
            .setNegativeButton(R.string.btn_cancel, null).show()
    }

    private fun appName(app: MessageApp) = getString(if (app == MessageApp.TELEGRAM) R.string.message_app_telegram else R.string.message_app_whatsapp)

    private fun setUp() = with(binding) {
        accessAllGroups.setOnClickListener { changeGroups { it.copy(all = accessAllGroups.isChecked, chosen = emptyList()) } }
        accessInGroups.setOnClickListener { changeGroups { it.copy(people = accessInGroups.isChecked) } }
        accessPaceMinutes.setText(draft.discussions.everyMinutes?.toString())
        accessPaceMessages.setText(draft.discussions.everyMessages?.toString())
        // Empty or zero: no such limit.
        fun number(text: CharSequence?) = text.toString().toIntOrNull()?.takeIf { it > 0 }
        accessPaceMinutes.doAfterTextChanged { model.draft = draft.copy(discussions = draft.discussions.copy(everyMinutes = number(it))) }
        accessPaceMessages.doAfterTextChanged { model.draft = draft.copy(discussions = draft.discussions.copy(everyMessages = number(it))) }
        listOf(accessM30 to 30, accessH1 to 60, accessH2 to 120, accessH4 to 240).forEach { (chip, minutes) ->
            chip.setOnClickListener { draft = draft.copy(end = DraftEnd.After(minutes)) }
        }
        accessNever.setOnClickListener { draft = draft.copy(end = DraftEnd.Never) }
        accessTonight.setOnClickListener { draft = draft.copy(end = DraftEnd.Tonight) }
        if (isShortcut) accessUntil.setText(R.string.several_days)
        accessUntil.setOnClickListener {
            if (isShortcut) {
                if (days() == null) draft = draft.copy(end = DraftEnd.Days(2, TemporaryAccessRules.DEFAULT_END_MINUTE, true)) else render()
                return@setOnClickListener chooseDays()
            }
            if (until() == null) draft = draft.copy(end = DraftEnd.Until(
                TemporaryAccessRules.nextOccurrence(DayOfWeek.SUNDAY, TemporaryAccessRules.DEFAULT_END_MINUTE, System.currentTimeMillis()), true))
            else render()
            chooseDay()
        }
        accessWeekday.isVisible = isShortcut
        accessWeekday.setOnClickListener {
            render()   // the chip is only checked once a day is chosen
            chooseWeekday()
        }
        accessUntilDay.setOnClickListener { if (weekday() != null) chooseWeekday() else if (isShortcut) chooseDays() else chooseDay() }
        accessUntilHour.setOnClickListener {
            weekday()?.let { w -> return@setOnClickListener pickTime(w.minuteOfDay) { draft = draft.copy(end = w.copy(minuteOfDay = it)) } }
            days()?.let { d -> return@setOnClickListener pickTime(d.minuteOfDay) { draft = draft.copy(end = d.copy(minuteOfDay = it)) } }
            val u = until() ?: return@setOnClickListener
            val at = Instant.ofEpochMilli(u.endMillis).atZone(ZoneId.systemDefault())
            pickTime(at.hour * 60 + at.minute) { draft = draft.copy(end = u.copy(endMillis = at.toLocalDate().atMinute(it))) }
        }
        accessExceptNight.setOnClickListener {
            weekday()?.let { draft = draft.copy(end = it.copy(exceptNight = accessExceptNight.isChecked)) }
            days()?.let { draft = draft.copy(end = it.copy(exceptNight = accessExceptNight.isChecked)) }
            until()?.let { draft = draft.copy(end = it.copy(exceptNight = accessExceptNight.isChecked)) }
        }
        // The group keeps at least one of the two checked.
        listOf(accessVibrates, accessRings).forEach { chip ->
            chip.setOnClickListener { draft = draft.copy(vibrates = accessVibrates.isChecked, rings = accessRings.isChecked) }
        }
        accessMore.setOnClickListener { model.more = !model.more; render() }
        accessCalls.setOnClickListener { draft = draft.copy(calls = accessCalls.isChecked) }
        accessMessages.setOnClickListener { draft = draft.copy(messages = accessMessages.isChecked) }
        accessReminder.setOnClickListener { draft = draft.copy(reminder = accessReminder.isChecked) }
        accessReminderDuration.setText(draft.reminderDuration?.toString())
        accessReminderFrequency.setText(draft.reminderFrequency?.toString())
        accessReminderDuration.doAfterTextChanged { model.draft = draft.copy(reminderDuration = it.toString().toIntOrNull()); renderReminder() }
        accessReminderFrequency.doAfterTextChanged { model.draft = draft.copy(reminderFrequency = it.toString().toIntOrNull()); renderReminder() }
        // The text put there by the display is not something typed.
        accessGroupName.doAfterTextChanged { if (it.toString() != groupName()) draft = draft.copy(groupName = it.toString()) }
        accessAfter.setOnClickListener {
            val values = listOf(null, AfterMaximum.CONTINUE, AfterMaximum.STOP)
            choose(values.map { getString(afterLabel(it)) }, values.indexOf(draft.afterMaximum)) { draft = draft.copy(afterMaximum = values[it]) }
        }
        accessStart.setOnClickListener { chooseStart() }
        accessKeep.setOnClickListener { model.tick = accessKeep.isChecked }
        accessSave.setOnClickListener { save() }
        accessPlus30.setOnClickListener { extend(AccessExtension.Minutes(30)) }
        accessPlus60.setOnClickListener { extend(AccessExtension.Minutes(60)) }
        accessPlusDay.setOnClickListener { extend(AccessExtension.Days(1)) }
    }

    private fun choose(labels: List<String>, checked: Int, onChosen: (Int) -> Unit) {
        MaterialAlertDialogBuilder(requireContext()).setSingleChoiceItems(labels.toTypedArray(), checked) { dialog, i ->
            dialog.dismiss()
            onChosen(i)
        }.show()
    }

    /** The chosen "until" end, or the one the edited access already has. */
    private fun until(): DraftEnd.Until? = when (val e = draft.end) {
        is DraftEnd.Until -> e
        null -> access?.takeIf { it.untilDay }?.let { DraftEnd.Until(it.endMillis!!, it.exceptNight) }
        else -> null
    }

    /** The number of days of a shortcut, which has no date. */
    private fun days(): DraftEnd.Days? = draft.end as? DraftEnd.Days

    private fun weekday(): DraftEnd.Weekday? = draft.end as? DraftEnd.Weekday

    private fun chooseWeekday() {
        val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
        val week = (0L..6L).map { first.plus(it) }
        val w = weekday()
        choose(week.map { AccessLabels.weekday(it) }, week.indexOf(w?.day)) { i ->
            draft = draft.copy(end = w?.copy(day = week[i]) ?: DraftEnd.Weekday(week[i], TemporaryAccessRules.DEFAULT_END_MINUTE, true))
        }
    }

    private fun chooseDays() {
        val d = days() ?: return
        val picker = NumberPicker(requireContext()).apply {
            minValue = 0
            maxValue = maxOf(MAX_DAYS, d.days)
            displayedValues = Array(maxValue + 1) { AccessLabels.days(requireContext(), it) }
            wrapSelectorWheel = false
            value = d.days
        }
        MaterialAlertDialogBuilder(requireContext()).setView(picker)
            .setPositiveButton(android.R.string.ok) { _, _ -> draft = draft.copy(end = d.copy(days = picker.value)) }
            .setNegativeButton(R.string.btn_cancel, null).show()
    }

    private fun chooseDay() {
        val u = until() ?: return
        val at = Instant.ofEpochMilli(u.endMillis).atZone(ZoneId.systemDefault())
        pickDay(at.toLocalDate()) { draft = draft.copy(end = u.copy(endMillis = it.atMinute(at.hour * 60 + at.minute))) }
    }

    private fun chooseStart() {
        choose(listOf(getString(R.string.start_now), getString(R.string.start_choose)), if (draft.startMillis == null) 0 else 1) { i ->
            if (i == 0) { draft = draft.copy(startMillis = null); return@choose }
            val at = Instant.ofEpochMilli(draft.startMillis ?: (System.currentTimeMillis() + 3_600_000L)).atZone(ZoneId.systemDefault())
            pickDay(at.toLocalDate()) { day -> pickTime(at.hour * 60 + at.minute) { draft = draft.copy(startMillis = day.atMinute(it)) } }
        }
    }

    private fun afterLabel(a: AfterMaximum?) = when (a) {
        null -> R.string.after_default
        AfterMaximum.CONTINUE -> R.string.after_continue
        AfterMaximum.STOP -> R.string.after_stop
    }

    private fun build(now: Long) = AccessForm.build(draft, now, store.nightHours, UUID.randomUUID().toString(), access)

    // --- display

    private fun render() {
        val b = _binding ?: return
        val now = System.currentTimeMillis()
        val a = access
        val built = build(now)
        renderPeople()
        b.accessGroupBox.isVisible = canBeNamed()
        if (b.accessGroupName.text.toString() != groupName()) b.accessGroupName.setText(groupName())
        val u = until()
        val chip = when (val e = draft.end) {
            is DraftEnd.After -> when (e.minutes) { 30 -> b.accessM30; 60 -> b.accessH1; 120 -> b.accessH2; 240 -> b.accessH4; else -> null }
            is DraftEnd.Until, is DraftEnd.Days -> b.accessUntil
            is DraftEnd.Weekday -> b.accessWeekday
            DraftEnd.Tonight -> b.accessTonight
            DraftEnd.Never -> b.accessNever
            null -> when {
                a?.untilNight == true -> b.accessTonight
                a?.untilDay == true -> b.accessUntil
                a?.endMillis == null -> b.accessNever
                else -> null
            }
        }
        if (chip == null) b.accessDuration.clearCheck() else b.accessDuration.check(chip.id)
        val d = days()
        val w = weekday()
        b.accessUntilBox.isVisible = u != null || d != null || w != null
        w?.let {
            b.accessUntilDay.text = AccessLabels.weekday(it.day)
            b.accessUntilHour.text = AccessLabels.clock(requireContext(), it.minuteOfDay)
            b.accessExceptNight.isChecked = it.exceptNight
        }
        d?.let {
            b.accessUntilDay.text = AccessLabels.days(requireContext(), it.days)
            b.accessUntilHour.text = AccessLabels.clock(requireContext(), it.minuteOfDay)
            b.accessExceptNight.isChecked = it.exceptNight
        }
        u?.let {
            val at = Instant.ofEpochMilli(it.endMillis).atZone(ZoneId.systemDefault())
            b.accessUntilDay.text = AccessLabels.day(requireContext(), it.endMillis)
            b.accessUntilHour.text = AccessLabels.clock(requireContext(), at.hour * 60 + at.minute)
            b.accessExceptNight.isChecked = it.exceptNight
        }
        val tonight = built.untilNight
        b.accessEnd.isVisible = u == null && d == null && w == null && built.endMillis != null && (!isShortcut || tonight || chip == null)
        b.accessEnd.text = if (isShortcut && !tonight) (draft.end as? DraftEnd.After)?.let { AccessLabels.duration(requireContext(), it.minutes) }
            else AccessLabels.until(requireContext(), built.endMillis, now)
        // Checked before unchecked: the group refuses to be left empty.
        if (draft.vibrates) b.accessVibrates.isChecked = true
        if (draft.rings) b.accessRings.isChecked = true
        b.accessVibrates.isChecked = draft.vibrates
        b.accessRings.isChecked = draft.rings

        b.accessMore.setIconResource(if (model.more) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down)
        b.accessMoreBox.isVisible = model.more
        b.accessCalls.isChecked = draft.calls
        b.accessMessages.isChecked = draft.messages
        b.accessReminder.isEnabled = draft.messages
        b.accessReminder.isChecked = draft.reminder && draft.messages
        renderReminder()
        renderGroups()
        val started = a != null && TemporaryAuthorizationPolicy.isActive(a, now)
        b.accessStart.isVisible = !isShortcut && !started
        b.accessStart.text = getString(R.string.start_value,
            draft.startMillis?.let { AccessLabels.moment(requireContext(), it, now) } ?: getString(R.string.start_now_lower))

        b.accessKeep.isVisible = if (isShortcut) editedId == null else !hasShortcut()
        b.accessKeep.isChecked = model.tick
        b.accessKeep.setText(if (isShortcut) R.string.shortcut_activate_too else R.string.access_keep)
        val changesOnly = isShortcut || (a != null && TemporaryAccessRules.isCurrent(a, now))
        b.accessSave.setText(if (changesOnly) R.string.btn_save else R.string.access_activate)
        b.accessExtendBox.isVisible = a != null && !(TemporaryAccessRules.isCurrent(a, now) && a.endMillis == null)
    }

    private fun renderGroups() = with(binding) {
        val scope = draft.discussions
        accessAllGroups.isChecked = scope.all
        accessInGroups.isVisible = draft.messages && draft.people.isNotEmpty() && !scope.all
        accessInGroups.isChecked = scope.people
        accessPaceBox.isVisible = draft.messages && (scope.hasGroups || (accessInGroups.isVisible && scope.people))
        // Nothing tells the app that a group is muted: say it each time.
        accessGroupNote.isVisible = scope.hasGroups
        if (!scope.hasGroups) return@with
        val apps = scope.chosen.map { it.app }.toSet().singleOrNull()
            ?.let(::appName) ?: getString(R.string.whatsapp_or_telegram)
        val seen = seenGroups()
        val unknown = scope.chosen.filter { it.id == null && TypedNames.seenAs(it, seen) == null }
        accessGroupNote.text = (listOf(resources.getQuantityString(R.plurals.group_not_muted, if (scope.all) 2 else scope.chosen.size, apps)) +
            unknown.map { getString(R.string.group_not_seen, it.name) }).joinToString("\n")
    }

    private fun canBeNamed() = !draft.everyone && draft.people.size >= PeopleGroups.MIN_PEOPLE

    private val formerPeople: List<AccessPerson> get() = if (editedId == null) emptyList() else model.initial?.people.orEmpty()

    /** What was typed, else the name of these people; someone added to a group being edited leaves it its name. */
    private fun groupName(): String = draft.groupName
        ?: PeopleGroups.nameOf(store.groups, draft.people) ?: PeopleGroups.nameOf(store.groups, formerPeople) ?: ""

    /** Before the access itself, so that the log already has the name. */
    private fun saveGroupName() {
        if (!canBeNamed()) return
        val groups = store.groups
        val used = store.all().map { it.people } + store.shortcuts().map { it.people }
        val named = PeopleGroups.named(groups, draft.people, formerPeople, groupName(), used)
        if (named != groups) store.groups = named
    }

    private fun renderReminder() = with(binding) {
        accessReminderBox.isVisible = draft.reminder && draft.messages
        accessReminderCount.text = AccessForm.alertCount(draft.reminderDuration, draft.reminderFrequency)
            ?.let { resources.getQuantityString(R.plurals.reminder_count, it, it) } ?: getString(R.string.error_reminder)
        accessAfter.text = getString(R.string.after_value, getString(afterLabel(draft.afterMaximum)))
    }

    private fun renderPeople() {
        val group = binding.accessPeople
        group.removeAllViews()
        fun chip(label: String, checked: Boolean, onClick: () -> Unit) = (layoutInflater.inflate(R.layout.item_person_chip, group, false) as Chip).apply {
            text = label
            isChecked = checked
            setOnClickListener { onClick() }
            group.addView(this)
        }
        chip(getString(R.string.everyone), draft.everyone) { draft = draft.copy(everyone = !draft.everyone, people = emptyList()) }
        val chosen = draft.people.map(::key).toSet()
        model.offered.forEach { p ->
            chip(AccessLabels.names(requireContext(), listOf(p), false), key(p) in chosen) {
                if (key(p) in chosen) draft = draft.copy(people = draft.people.filterNot { key(it) == key(p) }) else addPerson(p)
            }
        }
        if (!draft.discussions.all) model.offeredGroups.forEach { d ->
            val isChosen = draft.discussions.chosen.any { it.isSame(d) }
            chip(d.name, isChosen) {
                if (isChosen) changeGroups { it.copy(chosen = it.chosen.filterNot(d::isSame)) } else addGroup(d)
            }.apply {
                setChipIconResource(R.drawable.ic_group)
                isChipIconVisible = true
                chipIconTint = textColors
                chipIconSize = 18 * resources.displayMetrics.density
                iconStartPadding = 6 * resources.displayMetrics.density
            }
        }
        chip(getString(R.string.choose_group), false) { renderPeople(); chooseGroup() }
        chip(getString(R.string.other_contact), false) {
            renderPeople()
            MaterialAlertDialogBuilder(requireContext())
                .setItems(arrayOf(getString(R.string.choice_from_contacts), getString(R.string.choice_manual))) { _, i ->
                    if (i == 1) typePerson() else pickFromContacts()
                }.show()
        }
    }

    private fun pickFromContacts() {
        val granted = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (granted) pickContact.launch(null) else askContacts.launch(Manifest.permission.READ_CONTACTS)
    }

    private fun typePerson() = askNameAndNumber(R.string.other_contact, "", "", R.string.btn_add) { name, number ->
        val valid = (name.isNotEmpty() || number.isNotEmpty()) && (number.isEmpty() || number.count(Char::isDigit) >= 4)
        if (valid) addPerson(AccessPerson(name, listOf(number).filter { it.isNotEmpty() }))
        else Toast.makeText(requireContext(), R.string.error_name_or_number, Toast.LENGTH_LONG).show()
        valid
    }

    private fun hasShortcut() = access?.shortcutId?.let { id -> store.shortcuts().any { it.id == id } } == true

    // --- saving

    private fun save() {
        val now = System.currentTimeMillis()
        val built = build(now)
        AccessForm.validate(draft, built, now)?.let { return showError(it) }
        saveGroupName()
        if (isShortcut) saveShortcut(built, now) else {
            if (model.tick && !hasShortcut()) {
                val shortcut = AccessForm.shortcutFrom(built, UUID.randomUUID().toString())
                store.saveShortcuts(store.shortcuts() + shortcut)
                store.upsert(built.copy(shortcutId = shortcut.id))
            } else store.upsert(built)
        }
        parentFragmentManager.popBackStack()
    }

    private fun saveShortcut(built: TemporaryAuthorization, now: Long) {
        val all = store.shortcuts()
        val old = all.firstOrNull { it.id == editedId }
        val apps = if (draft.messages && !old?.apps.isNullOrEmpty()) old!!.apps else built.apps
        val shortcut = AccessForm.shortcut(draft, built.copy(apps = apps), old?.id ?: UUID.randomUUID().toString())
        store.saveShortcuts(if (old == null) all + shortcut else all.map { if (it.id == old.id) shortcut else it })
        if (old == null && model.tick) {
            store.save(TemporaryAccessRules.tap(store.all(), shortcut, now, UUID.randomUUID().toString(), store.nightHours))
        }
    }

    /** The buttons at the very bottom: they act at once, with the other changes made in the panel. */
    private fun extend(by: AccessExtension) {
        val now = System.currentTimeMillis()
        val extended = TemporaryAccessRules.extend(access ?: return, by, now)
        val kept = draft.copy(end = null, startMillis = extended.startMillis.takeIf { it > now })
        val built = AccessForm.build(kept, now, store.nightHours, extended.id, extended)
        AccessForm.validate(kept, built, now)?.let { return showError(it) }
        saveGroupName()
        store.upsert(built)
        parentFragmentManager.popBackStack()
    }

    private fun showError(e: DraftError) = Toast.makeText(requireContext(), when (e) {
        DraftError.NOBODY -> R.string.error_nobody
        DraftError.NOTHING_ALLOWED -> R.string.error_nothing_allowed
        DraftError.NUMBER_FOR_CALLS -> R.string.error_number_for_calls
        DraftError.REMINDER -> R.string.error_reminder
        DraftError.DATES -> R.string.error_dates
    }, Toast.LENGTH_LONG).show()

    companion object {
        private const val ARG_SHORTCUT = "shortcut"
        private const val ARG_ID = "id"
        private const val ARG_NAME = "name"
        private const val MAX_DAYS = 60
        private const val ARG_NUMBER = "number"

        fun forAccess(id: String? = null) = with(false, id)
        fun forShortcut(id: String? = null) = with(true, id)
        fun forShare(name: String, number: String) = with(false, null).apply {
            requireArguments().putString(ARG_NAME, name)
            requireArguments().putString(ARG_NUMBER, number)
        }

        private fun with(shortcut: Boolean, id: String?) = AccessFragment().apply {
            arguments = Bundle().apply { putBoolean(ARG_SHORTCUT, shortcut); putString(ARG_ID, id) }
        }
    }
}
