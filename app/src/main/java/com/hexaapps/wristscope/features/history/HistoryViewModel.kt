package com.hexaapps.wristscope.features.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hexaapps.wristscope.data.repositories.ExportRepository
import com.hexaapps.wristscope.data.repositories.SessionRepository
import com.hexaapps.wristscope.domain.models.HistoryPoint
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import com.hexaapps.wristscope.domain.usecases.ExportFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HistoryState(
    val filter: InstrumentType? = null,
    /** Null while loading. */
    val sessions: List<MeasurementSession>? = null,
)

class HistoryViewModel(repository: SessionRepository, private val activeIds: () -> Set<Long>) : ViewModel() {
    private val filter = MutableStateFlow<InstrumentType?>(null)

    val state: StateFlow<HistoryState> = combine(repository.sessions, filter) { sessions, type ->
        val active = activeIds()
        HistoryState(type, sessions.filter { it.id !in active && (type == null || it.type == type) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryState())

    fun nextFilter() {
        val options = listOf(null) + InstrumentType.entries
        filter.value = options[(options.indexOf(filter.value) + 1) % options.size]
    }
}

data class SummaryState(
    val session: MeasurementSession? = null,
    val points: List<HistoryPoint> = emptyList(),
    val exportResult: String? = null,
    val exporting: Boolean = false,
    val deleted: Boolean = false,
)

class SummaryViewModel(
    private val id: Long,
    private val repository: SessionRepository,
    private val exports: ExportRepository,
) : ViewModel() {
    private val local = MutableStateFlow(SummaryState())
    val state: StateFlow<SummaryState> = combine(repository.session(id), local) { session, extra ->
        extra.copy(session = session)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SummaryState())

    init {
        viewModelScope.launch { local.value = local.value.copy(points = repository.points(id)) }
    }

    fun export(format: ExportFormat) {
        if (local.value.exporting) return
        local.value = local.value.copy(exporting = true, exportResult = null)
        viewModelScope.launch {
            val result = try {
                "Saved to ${exports.export(id, format)}"
            } catch (e: java.io.IOException) {
                "Export failed: ${e.message}"
            }
            local.value = local.value.copy(exporting = false, exportResult = result)
        }
    }

    fun delete() {
        viewModelScope.launch {
            repository.delete(id)
            local.value = local.value.copy(deleted = true)
        }
    }
}
