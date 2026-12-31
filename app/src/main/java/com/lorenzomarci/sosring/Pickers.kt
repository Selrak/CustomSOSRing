package com.lorenzomarci.sosring

import android.content.DialogInterface
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** A clock time, in minutes of the day. */
fun Fragment.pickTime(minuteOfDay: Int, onPicked: (Int) -> Unit) {
    val picker = MaterialTimePicker.Builder()
        .setTimeFormat(if (DateFormat.is24HourFormat(requireContext())) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H)
        .setHour(minuteOfDay / 60).setMinute(minuteOfDay % 60).build()
    picker.addOnPositiveButtonClickListener { onPicked(picker.hour * 60 + picker.minute) }
    picker.show(childFragmentManager, "time")
}

/** A day, today or later. */
fun Fragment.pickDay(initial: LocalDate, onPicked: (LocalDate) -> Unit) {
    // The Material calendar counts in UTC days.
    val today = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val picker = MaterialDatePicker.Builder.datePicker()
        .setSelection(maxOf(today, initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()))
        .setCalendarConstraints(CalendarConstraints.Builder().setStart(today).setValidator(DateValidatorPointForward.from(today)).build())
        .build()
    picker.addOnPositiveButtonClickListener { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
    picker.show(childFragmentManager, "day")
}

fun LocalDate.atMinute(minuteOfDay: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
    atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(zone).toInstant().toEpochMilli()

/** One number is taken as is; several are all checked, to keep the wanted ones. */
fun Fragment.chooseNumbers(name: String, options: List<ContactPhoneOption>, onChosen: (List<ContactPhoneOption>) -> Unit) {
    if (options.size <= 1) return onChosen(options)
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
    dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
        val selected = options.filterIndexed { i, _ -> checked[i] }
        if (selected.isEmpty()) {
            Toast.makeText(requireContext(), R.string.contact_numbers_none_selected, Toast.LENGTH_SHORT).show()
        } else {
            dialog.dismiss()
            onChosen(selected)
        }
    }
}

/** Name and number typed by hand. [onDone] returns false to keep the dialog open. */
fun Fragment.askNameAndNumber(title: Int, name: String, number: String, button: Int, onDone: (String, String) -> Boolean) {
    val view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_number, null)
    val nameField = view.findViewById<EditText>(R.id.etDialogName).apply { setText(name) }
    val numberField = view.findViewById<EditText>(R.id.etDialogNumber).apply { setText(number) }
    val dialog = MaterialAlertDialogBuilder(requireContext()).setTitle(title).setView(view)
        .setPositiveButton(button, null).setNegativeButton(R.string.btn_cancel, null).show()
    dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
        if (onDone(nameField.text.toString().trim(), numberField.text.toString().trim())) dialog.dismiss()
    }
}
