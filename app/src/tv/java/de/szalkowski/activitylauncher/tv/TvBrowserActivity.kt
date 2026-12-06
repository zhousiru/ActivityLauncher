package de.szalkowski.activitylauncher.tv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.BaseAdapter
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.szalkowski.activitylauncher.R
import de.szalkowski.activitylauncher.databinding.TvBrowserBinding
import de.szalkowski.activitylauncher.databinding.TvRowBinding
import de.szalkowski.activitylauncher.domain.model.ActivityName
import de.szalkowski.activitylauncher.domain.model.LaunchRequest
import de.szalkowski.activitylauncher.domain.model.LaunchSource
import de.szalkowski.activitylauncher.domain.model.MyPackageInfo
import de.szalkowski.activitylauncher.domain.settings.SettingsRepository
import de.szalkowski.activitylauncher.domain.usecase.launcher.LaunchActivityUseCase
import de.szalkowski.activitylauncher.presentation.common.DisclaimerDialogFragment
import de.szalkowski.activitylauncher.presentation.packages.PackageListViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class TvBrowserActivity : AppCompatActivity() {
    @Inject lateinit var launchActivity: LaunchActivityUseCase

    @Inject lateinit var settings: SettingsRepository

    private val model: PackageListViewModel by viewModels()
    private lateinit var binding: TvBrowserBinding
    private val packages = TvRows<MyPackageInfo>({ it.name }, { it.packageName })
    private val activities = TvRows<ActivityName>({ it.name }, { it.fullCls })
    private var packageName: String? = null
    private var restoreActivity: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = TvBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)
        packageName = savedInstanceState?.getString("package")
        restoreActivity = savedInstanceState?.getString("activity")
        binding.developerOptions.setOnClickListener { showDeveloperOptions() }
        binding.packages.adapter = packages
        binding.activities.adapter = activities
        binding.activities.emptyView = binding.empty
        val backToPackages =
            object : OnBackPressedCallback(false) {
                override fun handleOnBackPressed() {
                    binding.packages.requestFocus()
                }
            }
        onBackPressedDispatcher.addCallback(this, backToPackages)
        binding.activities.setOnFocusChangeListener { _, focused -> backToPackages.isEnabled = focused }

        binding.packages.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    showPackage(position)
                }

                override fun onNothingSelected(parent: AdapterView<*>) = Unit
            }
        binding.packages.setOnItemClickListener { _, _, position, _ ->
            showPackage(position)
            binding.activities.requestFocus()
        }
        binding.activities.setOnItemClickListener { _, _, position, _ ->
            val activity = activities.getItem(position)
            val selectedPackage = packageName ?: return@setOnItemClickListener
            val intent = Intent().setComponent(ComponentName(selectedPackage, activity.fullCls))
            launchActivity(LaunchRequest(intent, name = activity.name, source = LaunchSource.PRIMARY), this)
        }
        binding.search.addTextChangedListener { model.filter(it.toString()) }
        binding.search.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            val keyboard = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            keyboard.hideSoftInputFromWindow(binding.search.windowToken, 0)
            binding.packages.requestFocus()
            true
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    model.packages.collect { results ->
                        // The phone view shows placeholders. On TV they would move focus mid-search.
                        val ready = results.filter { it.isFullyLoaded }
                        val index = ready.indexOfFirst { it.packageName == packageName }.coerceAtLeast(0)
                        packages.submit(ready)
                        if (ready.isNotEmpty()) {
                            if (binding.packages.selectedItemPosition != index) binding.packages.setSelection(index)
                            showPackage(index)
                        } else {
                            activities.submit(emptyList())
                            binding.heading.setText(R.string.title_fragment_activity_list)
                        }
                    }
                }
                launch {
                    model.isSearching.collect { searching ->
                        binding.empty.setText(if (searching) R.string.dialog_progress_loading else R.string.tv_empty)
                    }
                }
            }
        }
        if (savedInstanceState == null) {
            binding.packages.requestFocus()
            if (!settings.disclaimerAccepted) DisclaimerDialogFragment().show(supportFragmentManager, "disclaimer")
        }
    }

    private fun showPackage(position: Int) {
        if (position !in 0 until packages.count) return
        val selected = packages.getItem(position)
        val previous = restoreActivity ?: (binding.activities.selectedItem as? ActivityName)?.fullCls
        val changed = packageName != selected.packageName
        packageName = selected.packageName
        binding.heading.text = selected.name
        binding.packages.setItemChecked(position, true)
        if (activities.submit(selected.browserActivities())) {
            val index = if (changed) 0 else activities.items.indexOfFirst { it.fullCls == previous }.coerceAtLeast(0)
            binding.activities.setSelection(index)
        }
        restoreActivity = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val destination =
            when {
                event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && binding.packages.hasFocus() && activities.count > 0 -> binding.activities
                event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT && binding.activities.hasFocus() -> binding.packages
                else -> return super.dispatchKeyEvent(event)
            }
        if (event.action == KeyEvent.ACTION_DOWN) destination.requestFocus()
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("package", packageName)
        outState.putString("activity", (binding.activities.selectedItem as? ActivityName)?.fullCls)
    }
}

internal fun MyPackageInfo.browserActivities(): List<ActivityName> =
    (listOfNotNull(defaultActivityName) + activityNames).distinctBy { it.fullCls }

private class TvRows<T>(val title: (T) -> String, val subtitle: (T) -> String) : BaseAdapter() {
    var items: List<T> = emptyList()
        private set

    fun submit(rows: List<T>): Boolean {
        if (items == rows) return false
        items = rows
        notifyDataSetChanged()
        return true
    }

    override fun getCount() = items.size

    override fun getItem(position: Int) = items[position]

    override fun getItemId(position: Int) = position.toLong()

    override fun getView(
        position: Int,
        convertView: View?,
        parent: ViewGroup,
    ): View {
        val row = convertView?.let(TvRowBinding::bind) ?: TvRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        val item = getItem(position)
        row.title.text = title(item)
        row.subtitle.text = subtitle(item)
        return row.root
    }
}
