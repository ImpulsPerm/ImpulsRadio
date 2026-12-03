package com.edurda77.impuls.ui.provinces

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.edurda77.impuls.domain.repository.ServiceRepository
import com.edurda77.impuls.domain.usecase.ProvincesUseCase
import com.edurda77.impuls.domain.utils.ResultWork
import com.edurda77.impuls.ui.uikit.asUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds


@HiltViewModel
class ProvincesViewModel @Inject constructor(
    private val provincesUseCase: ProvincesUseCase,
    private val serviceRepository: ServiceRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ProvinceState())
    val state = _state.asStateFlow()

    init {
        getProvinces(false)
        checkEnableInternet()
    }

    fun onEvent(event: ProvinceEvent) {
        when (event) {
            ProvinceEvent.OnRefresh -> {
                if (state.value.isEnableInternet) {
                    _state.update { currentState ->
                        currentState.copy(isLoading = true)
                    }
                    viewModelScope.launch {
                        delay(1000.milliseconds)
                        getProvinces(true)
                    }
                }
            }

            ProvinceEvent.OnMessageShown -> {
                _state.update { currentState ->
                    currentState.copy(message = null)
                }
            }
        }
    }

    private fun getProvinces(isRefresh: Boolean) {
        _state.update { currentState ->
            currentState.copy(isLoading = true)
        }
        viewModelScope.launch {
            when (val result = provincesUseCase.invoke(isRefresh)) {
                is ResultWork.Error -> {
                    _state.update { currentState ->
                        currentState.copy(
                            isLoading = false,
                            message = result.error.asUiText()
                        )
                    }
                }
                is ResultWork.Success -> {
                    _state.update { currentState ->
                        currentState.copy(
                            isLoading = false,
                            provinces = result.data
                        )
                    }
                }
            }
        }
    }

    private fun checkEnableInternet() {
        viewModelScope.launch {
            serviceRepository.isConnected.collect { collector ->
                _state.update { currentState ->
                    currentState.copy(isEnableInternet = collector)
                }
            }
        }
    }
}
