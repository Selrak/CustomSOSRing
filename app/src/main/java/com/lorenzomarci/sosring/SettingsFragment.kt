package com.lorenzomarci.sosring

import android.content.DialogInterface
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.lorenzomarci.sosring.databinding.FragmentSettingsBinding

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private lateinit var prefs: PrefsManager
    private var pendingExportPassword: String? = null

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) exportConfig(uri)
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) importConfig(uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = PrefsManager(requireContext())
        setupAppearance()
        setupVolumeSlider()
        CallAlertSettingsUi.bind(binding.callAlertSettings.root, prefs)
        setupSoundType()
        setupNight()
        binding.btnLog.setOnClickListener { (activity as? MainActivity)?.open(EventLogFragment()) }
        binding.btnPrivacy.setOnClickListener { (activity as? MainActivity)?.open(PrivacyFragment()) }
        setupBackup()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setupAppearance() {
        val swatches = mapOf(
            AppPalette.INDACO to binding.swatchIndaco,
            AppPalette.TEAL to binding.swatchTeal,
            AppPalette.ARGILLA to binding.swatchArgilla,
            AppPalette.ARDESIA to binding.swatchArdesia
        )
        val density = resources.displayMetrics.density
        val selectedWidth = (3 * density).toInt()
        val defaultWidth = (1 * density).toInt()
        val selectedColor = ThemeManager.color(requireContext(), com.google.android.material.R.attr.colorPrimary)
        val defaultColor = ThemeManager.color(requireContext(), com.google.android.material.R.attr.colorOutline)

        swatches.forEach { (palette, card) ->
            val selected = palette == prefs.themePalette
            card.isChecked = selected
            card.strokeWidth = if (selected) selectedWidth else defaultWidth
            card.strokeColor = if (selected) selectedColor else defaultColor
            card.setOnClickListener {
                if (palette != prefs.themePalette) {
                    prefs.themePalette = palette
                    requireActivity().recreate()
                }
            }
        }

        val checkedMode = when (prefs.themeMode) {
            AppCompatDelegate.MODE_NIGHT_NO -> R.id.btnModeLight
            AppCompatDelegate.MODE_NIGHT_YES -> R.id.btnModeDark
            else -> R.id.btnModeSystem
        }
        binding.toggleThemeMode.check(checkedMode)
        binding.toggleThemeMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnModeLight -> AppCompatDelegate.MODE_NIGHT_NO
                R.id.btnModeDark -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            if (mode != prefs.themeMode) {
                prefs.themeMode = mode
                ThemeManager.applyNightMode(mode)
            }
        }
    }

    private fun setupVolumeSlider() {
        binding.sliderCallRamp.setMinSeparationValue(CallVolumeRampPolicy.STEP_PERCENT.toFloat())
        bindCallVolume()
        binding.sliderVolume.addOnChangeListener { _, value, _ ->
            prefs.volumePercent = value.toInt()
            renderCallVolume()
            CallAlertSettingsUi.refreshVolume(binding.callAlertSettings.root, prefs)
        }
        binding.sliderCallRamp.addOnChangeListener { slider, _, fromUser ->
            if (!fromUser) return@addOnChangeListener
            prefs.callRamp = CallVolumeRamp(slider.values[0].toInt(), slider.values[1].toInt())
            renderCallVolume()
        }
        binding.switchCallRamp.setOnCheckedChangeListener { _, enabled ->
            prefs.callRampEnabled = enabled
            renderCallVolume()
            CallAlertSettingsUi.refreshVolume(binding.callAlertSettings.root, prefs)
        }
    }

    private fun bindCallVolume() {
        val ramp = prefs.callRamp
        binding.sliderVolume.value = prefs.volumePercent.toFloat()
        binding.sliderCallRamp.values = listOf(ramp.startPercent.toFloat(), ramp.endPercent.toFloat())
        binding.switchCallRamp.isChecked = prefs.callRampEnabled
        renderCallVolume()
    }

    private fun renderCallVolume() {
        val rampEnabled = prefs.callRampEnabled
        val ramp = prefs.callRamp
        binding.tvVolumeValue.text = if (rampEnabled) {
            getString(R.string.call_ramp_value, ramp.startPercent, ramp.endPercent)
        } else {
            "${prefs.volumePercent}%"
        }
        binding.tvCallRampHint.text = getString(R.string.call_ramp_hint, CallVolumeRampPolicy.DURATION_MS / 1000)
        binding.tvCallRampHint.visibility = if (rampEnabled) View.VISIBLE else View.GONE
        binding.sliderCallRamp.visibility = if (rampEnabled) View.VISIBLE else View.GONE
        binding.sliderVolume.visibility = if (rampEnabled) View.GONE else View.VISIBLE
    }

    private fun setupSoundType() {
        when (prefs.overrideSoundType) {
            PrefsManager.SOUND_TYPE_NOTIFICATION -> binding.rbNotification.isChecked = true
            else -> binding.rbRingtone.isChecked = true
        }

        binding.rgSoundType.setOnCheckedChangeListener { _, checkedId ->
            prefs.overrideSoundType = when (checkedId) {
                R.id.rbNotification -> PrefsManager.SOUND_TYPE_NOTIFICATION
                else -> PrefsManager.SOUND_TYPE_RINGTONE
            }
        }
    }

    private fun setupNight() {
        val store = TemporaryAuthorizationStore(requireContext())
        fun show() {
            binding.btnNightStart.text = getString(R.string.night_from, AccessLabels.clock(requireContext(), store.nightHours.startMinute))
            binding.btnNightEnd.text = getString(R.string.night_to, AccessLabels.clock(requireContext(), store.nightHours.endMinute))
        }
        show()
        binding.btnNightStart.setOnClickListener {
            pickTime(store.nightHours.startMinute) { store.nightHours = store.nightHours.copy(startMinute = it); show() }
        }
        binding.btnNightEnd.setOnClickListener {
            pickTime(store.nightHours.endMinute) { store.nightHours = store.nightHours.copy(endMinute = it); show() }
        }
    }

    private fun setupBackup() {
        binding.btnExportConfig.setOnClickListener {
            promptExportPassword { password ->
                pendingExportPassword = password
                val timestamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                    .format(java.util.Date())
                exportLauncher.launch("sosring-backup-$timestamp.json")
            }
        }

        binding.btnImportConfig.setOnClickListener {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.backup_import_confirm_title)
                .setMessage(R.string.backup_import_confirm)
                .setPositiveButton(R.string.btn_continue) { _, _ ->
                    importLauncher.launch(arrayOf("application/json", "*/*"))
                }
                .setNegativeButton(R.string.btn_cancel, null)
                .show()
        }
    }

    private fun exportConfig(uri: android.net.Uri) {
        val password = pendingExportPassword
        pendingExportPassword = null
        if (password.isNullOrEmpty()) return
        try {
            val config = ConfigExporter.buildConfig(
                volumePercent = prefs.volumePercent,
                overrideSoundType = prefs.overrideSoundType,
                messageVolumePercent = prefs.messageVolumePercent,
                messageSoundEnabled = prefs.messageSoundEnabled,
                messageSoundType = prefs.messageSoundType,
                contacts = prefs.getContacts(),
                callAlertMode = prefs.callAlertMode,
                repeatCallWindowMinutes = prefs.repeatCallWindowMinutes,
                escalateCallVolume = prefs.escalateCallVolume,
                callRampEnabled = prefs.callRampEnabled,
                callRamp = prefs.callRamp
            )
            val envelope = ConfigCrypto.encrypt(ConfigExporter.export(config), password)
            requireContext().contentResolver.openOutputStream(uri)?.use { os ->
                os.write(envelope.toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(requireContext(), getString(R.string.backup_export_success), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), getString(R.string.backup_export_failed, e.message ?: "unknown"), Toast.LENGTH_LONG).show()
        }
    }

    private fun promptExportPassword(onConfirmed: (String) -> Unit) {
        val ctx = requireContext()
        val pad = (24 * resources.displayMetrics.density).toInt()
        val passField = TextInputEditText(ctx).apply {
            hint = getString(R.string.backup_password_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val confirmField = TextInputEditText(ctx).apply {
            hint = getString(R.string.backup_password_confirm_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(passField)
            addView(confirmField)
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.backup_export_confirm_title)
            .setMessage(R.string.backup_export_confirm)
            .setView(container)
            .setPositiveButton(R.string.backup_export, null)
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val p = passField.text?.toString().orEmpty()
            val c = confirmField.text?.toString().orEmpty()
            when {
                p.isEmpty() -> Toast.makeText(ctx, R.string.backup_password_empty, Toast.LENGTH_SHORT).show()
                p != c -> Toast.makeText(ctx, R.string.backup_password_mismatch, Toast.LENGTH_SHORT).show()
                else -> {
                    dialog.dismiss()
                    onConfirmed(p)
                }
            }
        }
    }

    private fun promptImportPassword(onEntered: (String) -> Unit) {
        val ctx = requireContext()
        val pad = (24 * resources.displayMetrics.density).toInt()
        val passField = TextInputEditText(ctx).apply {
            hint = getString(R.string.backup_password_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(passField)
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.backup_import_password_title)
            .setMessage(R.string.backup_import_password_message)
            .setView(container)
            .setPositiveButton(R.string.btn_save) { _, _ -> onEntered(passField.text?.toString().orEmpty()) }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun importConfig(uri: android.net.Uri) {
        try {
            val text = requireContext().contentResolver.openInputStream(uri)?.use { isr ->
                isr.bufferedReader(Charsets.UTF_8).readText()
            } ?: return

            if (!ConfigCrypto.isEncryptedEnvelope(text)) {
                Toast.makeText(requireContext(), getString(R.string.backup_import_legacy_rejected), Toast.LENGTH_LONG).show()
                return
            }

            promptImportPassword { password ->
                Thread {
                    val plaintext = ConfigCrypto.decrypt(text, password)
                    val config = plaintext?.let { ConfigExporter.import(it) }
                    activity?.runOnUiThread {
                        if (_binding == null) return@runOnUiThread
                        when {
                            plaintext == null -> Toast.makeText(requireContext(), getString(R.string.backup_import_wrong_password), Toast.LENGTH_LONG).show()
                            config == null -> Toast.makeText(requireContext(), getString(R.string.backup_import_failed), Toast.LENGTH_LONG).show()
                            else -> applyImportedConfig(config)
                        }
                    }
                }.start()
            }
        } catch (e: Exception) {
            Toast.makeText(requireContext(), getString(R.string.backup_import_failed), Toast.LENGTH_LONG).show()
        }
    }

    private fun applyImportedConfig(config: AppConfig) {
        prefs.volumePercent = config.volumePercent
        prefs.overrideSoundType = config.overrideSoundType
        prefs.messageVolumePercent = config.messageVolumePercent
        prefs.messageSoundEnabled = config.messageSoundEnabled
        prefs.messageSoundType = config.messageSoundType
        prefs.callAlertMode = config.callAlertMode
        prefs.repeatCallWindowMinutes = config.repeatCallWindowMinutes
        prefs.escalateCallVolume = config.escalateCallVolume
        config.callRampEnabled?.let { prefs.callRampEnabled = it }
        config.callRamp?.let { prefs.callRamp = it }
        if (config.callRampEnabled != null) prefs.callRampPromptPending = false
        bindCallVolume()
        CallAlertSettingsUi.bind(binding.callAlertSettings.root, prefs)
        prefs.saveContacts(config.contacts)

        Toast.makeText(requireContext(), getString(R.string.backup_import_success), Toast.LENGTH_SHORT).show()

        if (prefs.monitoringSetUp) {
            CallMonitorService.stop(requireContext())
            CallMonitorService.start(requireContext())
        }
    }
}
