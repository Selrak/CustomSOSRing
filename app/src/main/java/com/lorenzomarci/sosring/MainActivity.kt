package com.lorenzomarci.sosring

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.core.view.GravityCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lorenzomarci.sosring.databinding.ActivityMainBinding

class MainActivity : BaseActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager
    private lateinit var toggle: ActionBarDrawerToggle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)

        setSupportActionBar(binding.toolbar)
        toggle = ActionBarDrawerToggle(
            this, binding.drawerLayout, binding.toolbar,
            R.string.nav_home, R.string.nav_home
        )
        binding.drawerLayout.addDrawerListener(toggle)
        toggle.syncState()

        binding.navigationView.setNavigationItemSelectedListener { menuItem ->
            when (menuItem.itemId) {
                R.id.nav_home -> loadFragment(HomeFragment(), getString(R.string.nav_home))
                R.id.nav_temporary -> loadFragment(TemporaryAuthorizationsFragment(), getString(R.string.nav_temporary))
                R.id.nav_settings -> loadFragment(SettingsFragment(), getString(R.string.nav_settings))
                R.id.nav_privacy -> loadFragment(PrivacyFragment(), getString(R.string.nav_privacy))
            }
            menuItem.isChecked = true
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            true
        }

        if (savedInstanceState == null) {
            loadFragment(HomeFragment(), getString(R.string.nav_home))
            binding.navigationView.setCheckedItem(R.id.nav_home)
        }

        handleTemporaryIntent(intent)
        if (prefs.callRampPromptPending) showCallRampPrompt()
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
        handleTemporaryIntent(intent)
    }

    /** Lot 4: opened from a share, show the temporary access form prefilled. Saving stays a user action. */
    private fun handleTemporaryIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_TEMPORARY, false) != true) return
        val name = intent.getStringExtra(EXTRA_PREFILL_NAME)
        val number = intent.getStringExtra(EXTRA_PREFILL_NUMBER)
        intent.removeExtra(EXTRA_OPEN_TEMPORARY)
        loadFragment(TemporaryAuthorizationsFragment.withPrefill(name ?: "", number ?: ""), getString(R.string.nav_temporary))
        binding.navigationView.setCheckedItem(R.id.nav_temporary)
    }

    companion object {
        const val EXTRA_OPEN_TEMPORARY = "fr.selrak.appelsurgents.OPEN_TEMPORARY"
        const val EXTRA_PREFILL_NAME = "fr.selrak.appelsurgents.PREFILL_NAME"
        const val EXTRA_PREFILL_NUMBER = "fr.selrak.appelsurgents.PREFILL_NUMBER"
    }

    private fun loadFragment(fragment: androidx.fragment.app.Fragment, title: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
        supportActionBar?.title = title
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
        } else {
            val current = supportFragmentManager.findFragmentById(R.id.fragmentContainer)
            if (current !is HomeFragment) {
                loadFragment(HomeFragment(), getString(R.string.nav_home))
                binding.navigationView.setCheckedItem(R.id.nav_home)
            } else {
                super.onBackPressed()
            }
        }
    }
}
