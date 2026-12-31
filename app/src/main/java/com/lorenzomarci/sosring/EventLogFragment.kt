package com.lorenzomarci.sosring

import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lorenzomarci.sosring.databinding.FragmentEventLogBinding
import com.lorenzomarci.sosring.databinding.ItemLogEventBinding

/** The event log: the essential or everything, latest first; export and erase. */
class EventLogFragment : Fragment() {
    private var _binding: FragmentEventLogBinding? = null
    private val binding get() = _binding!!
    private var events: List<LogEvent> = emptyList()
    private val rows = Rows()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentEventLogBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.logList.adapter = rows
        binding.logView.setOnCheckedStateChangeListener { _, _ -> show() }
        binding.logExport.setOnClickListener { export() }
        binding.logClear.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext()).setMessage(R.string.log_clear_confirm)
                .setPositiveButton(R.string.log_clear) { _, _ -> EventLog.clear(requireContext()) { load() } }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun load() {
        EventLog.read(context ?: return) { events = it; show() }
    }

    private fun show() {
        val b = _binding ?: return
        val shown = if (b.logAll.isChecked) events else events.filter(EventLogPolicy::isEssential)
        rows.show(shown.asReversed())
        b.logEmpty.isVisible = shown.isEmpty()
        b.logExport.isEnabled = events.isNotEmpty()
        b.logClear.isEnabled = events.isNotEmpty()
    }

    /** Always the whole log, whatever is shown. */
    private fun export() {
        val app = requireContext().applicationContext
        EventLog.export(app, EventLogLabels.export(requireContext(), events)) { file ->
            if (!isResumed) return@export
            if (file == null) {
                Toast.makeText(app, R.string.log_export_failed, Toast.LENGTH_LONG).show()
                return@export
            }
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) }, null))
        }
    }

    /** A day, then its events. */
    private class Rows : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var items: List<Any> = emptyList()
        private var now = 0L

        fun show(events: List<LogEvent>) {
            now = System.currentTimeMillis()
            items = buildList {
                var previous: LogEvent? = null
                for (e in events) {
                    if (previous?.let { TemporaryAccessRules.daysBetween(e.at, it.at) } != 0) add(e.at)
                    add(e)
                    previous = e
                }
            }
            @Suppress("NotifyDataSetChanged")
            notifyDataSetChanged()
        }

        override fun getItemCount() = items.size
        override fun getItemViewType(position: Int) = if (items[position] is LogEvent) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(if (viewType == 1) R.layout.item_log_event else R.layout.item_log_day, parent, false)
            return object : RecyclerView.ViewHolder(view) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val context = holder.itemView.context
            when (val item = items[position]) {
                is LogEvent -> ItemLogEventBinding.bind(holder.itemView).run {
                    logTime.text = EventLogLabels.time(context, item.at)
                    logTitle.text = EventLogLabels.title(context, item)
                    logDetail.text = EventLogLabels.detail(context, item)
                    logDetail.isVisible = logDetail.text.isNotEmpty()
                }
                is Long -> (holder.itemView as TextView).text = EventLogLabels.day(context, item, now)
            }
        }
    }
}
