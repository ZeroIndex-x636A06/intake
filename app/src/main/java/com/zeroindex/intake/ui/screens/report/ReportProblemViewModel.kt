package com.zeroindex.intake.ui.screens.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.report.ReportRepository
import com.zeroindex.intake.domain.report.IssueReport
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class ReportProblemViewModel @Inject constructor(private val repo: ReportRepository) : ViewModel() {
    val configured: Boolean get() = repo.configured
    val sent: StateFlow<Set<String>> get() = repo.sent
    fun submit(report: IssueReport) { viewModelScope.launch { repo.submit(report) } }
}
