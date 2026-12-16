package com.fengkao.timetable.ui.profile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fengkao.timetable.data.remote.LegalDocumentRepository
import com.fengkao.timetable.data.remote.NoticeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class LicenseState(val loading: Boolean = false, val text: String = "", val error: String? = null)

internal data class DocLoadState(
    val loading: Boolean = false,
    val title: String = "",
    val text: String = "",
    val sourceLabel: String = "",
    val error: String? = null,
    val empty: Boolean = false,
)

internal class ProfileInfoViewModel(app: Application) : AndroidViewModel(app) {
    private val _licenses = MutableStateFlow(LicenseState())
    val licenses = _licenses.asStateFlow()

    private val _privacy = MutableStateFlow(DocLoadState())
    val privacy = _privacy.asStateFlow()

    private val _disclaimer = MutableStateFlow(DocLoadState())
    val disclaimer = _disclaimer.asStateFlow()

    private val _announcement = MutableStateFlow(DocLoadState())
    val announcement = _announcement.asStateFlow()

    fun loadLicenses() {
        if (_licenses.value.loading || _licenses.value.text.isNotBlank()) return
        _licenses.value = LicenseState(loading = true)
        viewModelScope.launch {
            _licenses.value = try {
                val text = withContext(Dispatchers.IO) {
                    getApplication<Application>().assets.open("THIRD_PARTY_NOTICES.txt").bufferedReader().use { it.readText() }
                }
                LicenseState(text = text)
            } catch (_: java.io.IOException) {
                LicenseState(error = "开源许可读取失败，请重试")
            }
        }
    }

    fun loadPrivacy(force: Boolean = false) {
        if (_privacy.value.loading || (!force && _privacy.value.text.isNotBlank())) return
        _privacy.value = _privacy.value.copy(loading = true, error = null)
        viewModelScope.launch {
            _privacy.value = runCatching {
                LegalDocumentRepository.loadPrivacy(getApplication())
            }.fold(
                onSuccess = { (doc, fromRemote) ->
                    DocLoadState(
                        title = doc.title,
                        text = doc.text,
                        sourceLabel = if (fromRemote) "来自坚果云同步" else "来自内置副本",
                    )
                },
                onFailure = {
                    DocLoadState(error = "隐私说明读取失败，请重试")
                },
            )
        }
    }

    fun loadDisclaimer(force: Boolean = false) {
        if (_disclaimer.value.loading || (!force && _disclaimer.value.text.isNotBlank())) return
        _disclaimer.value = _disclaimer.value.copy(loading = true, error = null)
        viewModelScope.launch {
            _disclaimer.value = runCatching {
                LegalDocumentRepository.loadDisclaimer(getApplication())
            }.fold(
                onSuccess = { (doc, fromRemote) ->
                    DocLoadState(
                        title = doc.title,
                        text = doc.text,
                        sourceLabel = if (fromRemote) "来自坚果云同步" else "来自内置副本",
                    )
                },
                onFailure = {
                    DocLoadState(error = "免责与使用说明读取失败，请重试")
                },
            )
        }
    }

    fun loadAnnouncement(force: Boolean = false) {
        if (_announcement.value.loading || (!force && (_announcement.value.text.isNotBlank() || _announcement.value.empty))) return
        _announcement.value = _announcement.value.copy(loading = true, error = null)
        viewModelScope.launch {
            _announcement.value = runCatching {
                NoticeSource.fetch()
            }.fold(
                onSuccess = { notice ->
                    if (notice == null) {
                        DocLoadState(
                            title = "最新公告",
                            sourceLabel = "坚果云 notice.txt",
                            empty = true,
                        )
                    } else {
                        DocLoadState(
                            title = notice.title,
                            text = notice.text,
                            sourceLabel = "来自坚果云同步",
                        )
                    }
                },
                onFailure = {
                    DocLoadState(error = "公告读取失败，请检查网络后重试")
                },
            )
        }
    }
}
