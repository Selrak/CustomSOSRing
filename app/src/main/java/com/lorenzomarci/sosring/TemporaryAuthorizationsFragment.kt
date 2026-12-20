package com.lorenzomarci.sosring

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.ContactsContract
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Date
import java.util.UUID

/** Lot 4: list, create and revoke temporary authorizations. */
class TemporaryAuthorizationsFragment : Fragment() {

    private lateinit var store: TemporaryAuthorizationStore
    private var dialogView: View? = null

    // Same flow as SOS Ring's VIP import: pick a contact, then all its numbers or a choice of them.
    private val pickContact = registerForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        uri ?: return@registerForActivityResult
        val (name, options) = PickedContactReader.read(requireContext(), uri)
        when (options.size) {
            0 -> showCreateDialog(name, null)   // WhatsApp needs only the name
            1 -> showCreateDialog(name, options.single().number)
            else -> chooseNumbers(name, options)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_temporary, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        store = TemporaryAuthorizationStore(requireContext())
        view.findViewById<View>(R.id.tempAdd).setOnClickListener { showAddChoice() }
        arguments?.let { args ->
            if (args.containsKey(ARG_NAME) || args.containsKey(ARG_NUMBER)) {
                showCreateDialog(args.getString(ARG_NAME), args.getString(ARG_NUMBER))
                arguments = null
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val root = view ?: return
        val now = System.currentTimeMillis()
        val all = TemporaryAuthorizationForm.prune(store.all(), now).also(store::save)
        val list = root.findViewById<LinearLayout>(R.id.tempList)
        list.removeAllViews()
        root.findViewById<View>(R.id.tempEmpty).visibility = if (all.isEmpty()) View.VISIBLE else View.GONE
        TemporaryAuthorizationForm.sortForDisplay(all, now).forEach { list.addView(card(it, now)) }
    }

    private fun card(a: TemporaryAuthorization, now: Long): View {
        val ctx = requireContext()
        val active = TemporaryAuthorizationPolicy.isActive(a, now)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 24)
        }
        val title = TextView(ctx).apply {
            text = (listOfNotNull(a.name.ifBlank { null }) + a.numbers).joinToString(" · ")
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(title)
        }
        if (!active) {
            // Ended or revoked: a small trash icon removes the card at once (else it goes after 24 h).
            header.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                setIconResource(R.drawable.ic_trash)
                contentDescription = getString(R.string.temp_delete)
                setOnClickListener {
                    store.delete(a.id)
                    refresh()
                }
            })
        }
        box.addView(header)
        val status = when {
            a.revoked -> getString(R.string.temp_revoked)
            !active -> getString(R.string.temp_ended)
            a.endMillis == null -> getString(R.string.temp_no_end)
            else -> getString(R.string.temp_until, DateFormat.getTimeFormat(ctx).format(Date(a.endMillis)))
        }
        val details = buildList {
            add(status)
            if (a.apps.isNotEmpty()) add(a.apps.joinToString(" + ") { appLabel(it) } + " : " + getString(
                if (a.messageAlert == TemporaryMessageAlert.VIBRATE_ONLY) R.string.temp_vibrate_only else R.string.temp_message_sound))
            if (a.callMode != TemporaryCallMode.NONE) add(getString(R.string.temp_calls_label) + " : " + getString(
                if (a.callMode == TemporaryCallMode.VIBRATE_ONLY) R.string.temp_vibrate_only else R.string.temp_calls_ring))
            a.escalation?.let { add(getString(R.string.temp_card_reminder) + " : " +
                getString(R.string.temp_escalation_count, EscalationPlan.alertCount(it))) }
        }
        box.addView(TextView(ctx).apply { text = details.joinToString("\n") })
        if (active) {
            box.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = getString(R.string.temp_revoke)
                setOnClickListener {
                    store.revoke(a.id)
                    if (store.pendingEscalation?.authorizationId == a.id) TemporaryEscalation.cancel(ctx, "authorization revoked")
                    refresh()
                }
            })
        }
        return MaterialCardView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = 24 }
            alpha = if (active) 1f else 0.6f
            addView(box)
        }
    }

    private fun appLabel(app: MessageApp) = when (app) {
        MessageApp.WHATSAPP -> getString(R.string.message_app_whatsapp)
        MessageApp.SMS -> getString(R.string.temp_sms)
        MessageApp.TELEGRAM -> getString(R.string.message_app_telegram)
    }

    private fun showAddChoice() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.temp_new_title)
            .setItems(arrayOf(getString(R.string.choice_from_contacts), getString(R.string.choice_manual))) { _, which ->
                if (which == 0) pickFromContacts() else showCreateDialog()
            }
            .show()
    }

    private fun pickFromContacts() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.READ_CONTACTS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestContacts.launch(android.Manifest.permission.READ_CONTACTS)
            return
        }
        pickContact.launch(null)
    }

    private val requestContacts = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pickContact.launch(null)
    }

    /** Several numbers: all checked, like SOS Ring's VIP import; the authorization covers those kept. */
    private fun chooseNumbers(name: String, options: List<ContactPhoneOption>) {
        val checked = BooleanArray(options.size) { true }
        val labels = options.map {
            if (it.label.isBlank()) it.number else getString(R.string.contact_number_option, it.label, it.number)
        }.toTypedArray()
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.contact_numbers_title, name))
            .setMultiChoiceItems(labels, checked) { _, which, selected -> checked[which] = selected }
            .setPositiveButton(R.string.btn_add, null)
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val selected = options.filterIndexed { i, _ -> checked[i] }
            if (selected.isEmpty()) {
                Toast.makeText(requireContext(), R.string.contact_numbers_none_selected, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            dialog.dismiss()
            showCreateDialog(name, selected.joinToString(", ") { it.number })
        }
    }

    private fun showCreateDialog(prefillName: String? = null, prefillNumber: String? = null) {
        val ctx = requireContext()
        val v = layoutInflater.inflate(R.layout.dialog_temporary_authorization, null)
        dialogView = v
        prefillName?.let { v.findViewById<EditText>(R.id.tempName).setText(it) }
        prefillNumber?.let { v.findViewById<EditText>(R.id.tempNumber).setText(it) }
        val escalation = v.findViewById<MaterialSwitch>(R.id.tempEscalation)
        val box = v.findViewById<View>(R.id.tempEscalationBox)
        val duration = v.findViewById<EditText>(R.id.tempEscalationDuration)
        val frequency = v.findViewById<EditText>(R.id.tempEscalationFrequency)
        val count = v.findViewById<TextView>(R.id.tempEscalationCount)
        fun updateCount() {
            val n = TemporaryAuthorizationForm.alertCount(duration.text.toString().toIntOrNull(), frequency.text.toString().toIntOrNull())
            count.text = if (n == null) getString(R.string.temp_escalation_invalid) else getString(R.string.temp_escalation_count, n)
        }
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = updateCount()
        }
        duration.addTextChangedListener(watcher)
        frequency.addTextChangedListener(watcher)
        updateCount()
        escalation.setOnCheckedChangeListener { _, on -> box.visibility = if (on) View.VISIBLE else View.GONE }

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.temp_new_title)
            .setView(v)
            .setPositiveButton(R.string.temp_save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val draft = readDraft(v)
                val errors = TemporaryAuthorizationForm.validate(draft)
                if (errors.isNotEmpty()) {
                    Toast.makeText(ctx, errors.joinToString("\n") { errorText(it) }, Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                store.upsert(TemporaryAuthorizationForm.build(draft, System.currentTimeMillis(), UUID.randomUUID().toString()))
                dialog.dismiss()
                refresh()
            }
        }
        dialog.setOnDismissListener { dialogView = null }
        dialog.show()
    }

    private fun readDraft(v: View): TemporaryAuthorizationDraft {
        val apps = buildSet {
            if (v.findViewById<CheckBox>(R.id.tempWhatsApp).isChecked) add(MessageApp.WHATSAPP)
            if (v.findViewById<CheckBox>(R.id.tempSms).isChecked) add(MessageApp.SMS)
        }
        val duration = when (v.findViewById<ChipGroup>(R.id.tempDuration).checkedChipId) {
            R.id.tempH1 -> TemporaryDuration.H1
            R.id.tempH2 -> TemporaryDuration.H2
            R.id.tempH4 -> TemporaryDuration.H4
            R.id.tempEndless -> TemporaryDuration.ENDLESS
            else -> TemporaryDuration.M30
        }
        val calls = when (v.findViewById<RadioGroup>(R.id.tempCalls).checkedRadioButtonId) {
            R.id.tempCallsRing -> TemporaryCallMode.RING_AND_VIBRATE
            R.id.tempCallsVibrate -> TemporaryCallMode.VIBRATE_ONLY
            else -> TemporaryCallMode.NONE
        }
        val after = when (v.findViewById<RadioGroup>(R.id.tempAfter).checkedRadioButtonId) {
            R.id.tempAfterContinue -> AfterMaximum.CONTINUE
            R.id.tempAfterStop -> AfterMaximum.STOP
            else -> null
        }
        return TemporaryAuthorizationDraft(
            name = v.findViewById<EditText>(R.id.tempName).text.toString(),
            number = v.findViewById<EditText>(R.id.tempNumber).text.toString(),
            apps = apps,
            duration = duration,
            messageAlert = if (v.findViewById<RadioGroup>(R.id.tempMessage).checkedRadioButtonId == R.id.tempMessageVibrate)
                TemporaryMessageAlert.VIBRATE_ONLY else TemporaryMessageAlert.SOUND_AND_VIBRATE,
            callMode = calls,
            escalationOn = v.findViewById<MaterialSwitch>(R.id.tempEscalation).isChecked,
            escalationDurationMinutes = v.findViewById<EditText>(R.id.tempEscalationDuration).text.toString().toIntOrNull(),
            escalationFrequencyMinutes = v.findViewById<EditText>(R.id.tempEscalationFrequency).text.toString().toIntOrNull(),
            afterMaximum = after
        )
    }

    private fun errorText(e: DraftError) = getString(when (e) {
        DraftError.NAME_OR_NUMBER -> R.string.temp_error_name_or_number
        DraftError.NO_APP -> R.string.temp_error_no_app
        DraftError.NUMBER_FOR_SMS_OR_CALLS -> R.string.temp_error_number
        DraftError.ESCALATION_VALUES -> R.string.temp_escalation_invalid
    })

    companion object {
        const val ARG_NAME = "name"
        const val ARG_NUMBER = "number"

        fun withPrefill(name: String?, number: String?) = TemporaryAuthorizationsFragment().apply {
            arguments = Bundle().apply {
                name?.let { putString(ARG_NAME, it) }
                number?.let { putString(ARG_NUMBER, it) }
            }
        }
    }
}
