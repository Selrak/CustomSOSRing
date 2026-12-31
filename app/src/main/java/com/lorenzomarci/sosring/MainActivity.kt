package com.lorenzomarci.sosring

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lorenzomarci.sosring.databinding.ActivityMainBinding

/** One home screen; the settings and the panel of an access open over it. */
class MainActivity : BaseActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = PrefsManager(this)
        setSupportActionBar(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
        supportFragmentManager.addOnBackStackChangedListener(::updateToolbar)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.fragmentContainer, HomeFragment()).commitNow()
        }
        updateToolbar()
        if (savedInstanceState == null) { handleShare(intent); handleShowAccess(intent) }
        if (prefs.callRampPromptPending) showCallRampPrompt()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.menuSettings).isVisible = supportFragmentManager.backStackEntryCount == 0
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != R.id.menuSettings) return super.onOptionsItemSelected(item)
        open(SettingsFragment())
        return true
    }

    fun open(fragment: Fragment) {
        supportFragmentManager.beginTransaction().replace(R.id.fragmentContainer, fragment).addToBackStack(null).commit()
    }

    private fun updateToolbar() {
        val home = supportFragmentManager.backStackEntryCount == 0
        supportActionBar?.setDisplayHomeAsUpEnabled(!home)
        supportActionBar?.title = when (val f = supportFragmentManager.findFragmentById(R.id.fragmentContainer)) {
            is SettingsFragment -> getString(R.string.settings)
            is EventLogFragment -> getString(R.string.log_title)
            is PrivacyFragment -> getString(R.string.privacy_title)
            is AccessFragment -> getString(f.titleRes)
            else -> getString(R.string.app_name)
        }
        invalidateOptionsMenu()
    }

    private fun showCallRampPrompt() {
        val ramp = prefs.callRamp
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.call_ramp_prompt_title)
            .setMessage(getString(R.string.call_ramp_prompt_message, ramp.startPercent, ramp.endPercent,
                CallVolumeRampPolicy.DURATION_MS / 1000))
            .setCancelable(false)
            .setPositiveButton(R.string.call_ramp_prompt_enable) { _, _ -> chooseCallRamp(true) }
            .setNegativeButton(R.string.call_ramp_prompt_keep) { _, _ -> chooseCallRamp(false) }
            .show()
    }

    private fun chooseCallRamp(enabled: Boolean) {
        prefs.callRampEnabled = enabled
        prefs.callRampPromptPending = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
        handleShowAccess(intent)
    }

    /** Opened from a share: the panel, prefilled. Activating stays a user action. */
    private fun handleShare(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_TEMPORARY, false) != true) return
        intent.removeExtra(EXTRA_OPEN_TEMPORARY)
        open(AccessFragment.forShare(intent.getStringExtra(EXTRA_PREFILL_NAME).orEmpty(), intent.getStringExtra(EXTRA_PREFILL_NUMBER).orEmpty()))
    }

    /** The access touched in the notification, until the home screen has made it blink. */
    var accessToShow: String? = null

    private fun handleShowAccess(intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_SHOW_ACCESS) ?: return
        intent.removeExtra(EXTRA_SHOW_ACCESS)
        val panel = supportFragmentManager.findFragmentById(R.id.fragmentContainer) as? AccessFragment
        if (panel?.hasChanges != true) return showAccess(id)
        MaterialAlertDialogBuilder(this).setMessage(R.string.discard_changes)
            .setPositiveButton(R.string.discard) { _, _ -> showAccess(id) }
            .setNegativeButton(R.string.keep_editing, null).show()
    }

    private fun showAccess(id: String) {
        accessToShow = id
        supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
    }

    companion object {
        const val EXTRA_SHOW_ACCESS = "fr.selrak.appelsurgents.SHOW_ACCESS"
        const val EXTRA_OPEN_TEMPORARY = "fr.selrak.appelsurgents.OPEN_TEMPORARY"
        const val EXTRA_PREFILL_NAME = "fr.selrak.appelsurgents.PREFILL_NAME"
        const val EXTRA_PREFILL_NUMBER = "fr.selrak.appelsurgents.PREFILL_NUMBER"
    }
}
