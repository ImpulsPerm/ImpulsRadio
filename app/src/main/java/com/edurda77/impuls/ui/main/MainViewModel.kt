package com.edurda77.impuls.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.edurda77.impuls.domain.model.WebSocketMessage
import com.edurda77.impuls.domain.repository.CacheRepository
import com.edurda77.impuls.domain.repository.DataStoreRepository
import com.edurda77.impuls.domain.repository.RadioPlayerRepository
import com.edurda77.impuls.domain.repository.RemoteRepository
import com.edurda77.impuls.domain.repository.ServiceRepository
import com.edurda77.impuls.domain.repository.WebSocketRepository
import com.edurda77.impuls.domain.usecase.DeleteLikeUseCase
import com.edurda77.impuls.domain.usecase.LikeUseCase
import com.edurda77.impuls.domain.utils.READ_ERROR_TRACK
import com.edurda77.impuls.domain.utils.ResultWork
import com.edurda77.impuls.ui.main.MainEvent.*
import com.edurda77.impuls.ui.uikit.asUiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds


@HiltViewModel
class MainViewModel @Inject constructor(
    private val radioPlayerRepository: RadioPlayerRepository,
    private val dataStoreRepository: DataStoreRepository,
    private val cacheRepository: CacheRepository,
    private val serviceRepository: ServiceRepository,
    private val likeUseCase: LikeUseCase,
    private val deleteLikeUseCase: DeleteLikeUseCase,
    private val remoteRepository: RemoteRepository,
    private val webSocketRepository: WebSocketRepository
) : ViewModel() {

    private val _state = MutableStateFlow(MainState())
    val state = _state.asStateFlow()

    private val _eventFlow = Channel<MainEvent>()
    val eventFlow = _eventFlow.receiveAsFlow()

    init {
        getRadioUrl()
        getRadioName()
        getRadioId()
        getMetaData()
        getSessionId()
        getLastRadios()
        checkIsPlayed()
        checkEnableInternet()
        updateSongs()
    }

    private fun loadLastSongs(radioId: Int?) {
        viewModelScope.launch {
            radioId?.let { id ->
                when (val result = remoteRepository.getLastSongsByRadio(id)) {
                    is ResultWork.Error -> {
                        //_eventFlow.send(OnError(result.error.asUiText()))
                    }

                    is ResultWork.Success -> {
                        _state.update { currentState ->
                            currentState.copy(lastSongs = result.data)
                        }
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

    private fun checkIsPlayed() {
        viewModelScope.launch {
            dataStoreRepository.readIsPlay().collect { isServicePlay ->
                _state.update { currentState ->
                    currentState.copy(isPlayed = isServicePlay)
                }
            }
        }
    }

    fun onEvent(mainAction: MainAction) {
        when (mainAction) {
            is MainAction.OnPlay -> {
                _state.update { currentState ->
                    currentState.copy(
                        radioName = mainAction.radioStation.name,
                        radioUrl = mainAction.radioStation.url,
                        radioId = mainAction.radioStation.id,
                        track = "",
                        isPlayed = true
                    )
                }
                viewModelScope.launch {
                    dataStoreRepository.setRadioUrl(mainAction.radioStation.url)
                    dataStoreRepository.setRadioName(mainAction.radioStation.name)
                    dataStoreRepository.setRadioId(mainAction.radioStation.id)
                    loadLastSongs(mainAction.radioStation.id)
                    val audioSession = radioPlayerRepository.onStart(
                        title = mainAction.radioStation.name,
                        radioUrl = mainAction.radioStation.url
                    )
                    cacheRepository.insertRadio(
                        radioStation = mainAction.radioStation
                    )
                    if (audioSession > 0) {
                        _state.update { currentState ->
                            currentState.copy(sessionId = audioSession)
                        }
                    }
                    fetchMetaData(mainAction.radioStation.url)
                }
            }

            MainAction.OnStop -> {
                radioPlayerRepository.stopRadio()
                _state.update { currentState ->
                    currentState.copy(isPlayed = false)
                }
            }

            is MainAction.SetLike -> {
                if (state.value.lastLike == null) {
                    setLike(mainAction.isLike)
                } else {
                    if (state.value.lastLike!!.song != state.value.track) {
                        setLike(mainAction.isLike)
                    } else {
                        state.value.lastLike?.let { like ->
                            if (mainAction.isLike && like.isLiked) {
                                deleteLike(like.id)
                            }
                            if (!mainAction.isLike && !like.isLiked) {
                                deleteLike(like.id)
                            }
                            if (mainAction.isLike && !like.isLiked) {
                                deleteLike(like.id)
                                setLike(true)
                            }
                            if (!mainAction.isLike && like.isLiked) {
                                deleteLike(like.id)
                                setLike(false)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun getLastRadios() {
        viewModelScope.launch {
            cacheRepository.getAllData().collect { collector ->
                when (collector) {
                    is ResultWork.Error -> {
                        // Ошибки чтения локального кэша не спамят пользователю в UI
                    }

                    is ResultWork.Success -> {
                        _state.update { currentState ->
                            currentState.copy(lastRadio = collector.data.takeLast(2))
                        }
                    }
                }
            }
        }
    }

    private fun getSessionId() {
        viewModelScope.launch {
            dataStoreRepository.readSessionId().collect { session ->
                _state.update { currentState ->
                    currentState.copy(sessionId = session)
                }
            }
        }
    }

    private suspend fun fetchMetaData(currentUrl: String) {
        if (currentUrl.isNotBlank()) {
            when (val result = radioPlayerRepository.getMetaData(currentUrl)) {
                is ResultWork.Error -> {
                    _state.update { currentState ->
                        currentState.copy(track = READ_ERROR_TRACK)
                    }
                }

                is ResultWork.Success -> {
                    _state.update { currentState ->
                        currentState.copy(track = result.data)
                    }
                }
            }
        }
    }

    private fun getMetaData() {
        viewModelScope.launch {
            while (true) {
                val currentUrl = _state.value.radioUrl
                if (_state.value.isPlayed && currentUrl.isNotBlank()) {
                    fetchMetaData(currentUrl)
                }
                delay(5000.milliseconds)
            }
        }
    }

    private fun getRadioName() {
        viewModelScope.launch {
            dataStoreRepository.readRadioName().collect { name ->
                _state.update { currentState ->
                    currentState.copy(radioName = name)
                }
            }
        }
    }

    private fun getRadioUrl() {
        viewModelScope.launch {
            dataStoreRepository.readRadioUrl().collect { url ->
                _state.update { currentState ->
                    currentState.copy(
                        radioUrl = url,
                        isShowButton = url.isNotBlank()
                    )
                }
            }
        }
    }

    private fun getRadioId() {
        viewModelScope.launch {
            dataStoreRepository.readRadioId().collect { id ->
                _state.update { currentState ->
                    currentState.copy(radioId = id)
                }
                loadLastSongs(id)
            }
        }
    }

    private fun setLike(isLike: Boolean) {
        viewModelScope.launch {
            _state.update { currentState ->
                currentState.copy(loadingLike = true)
            }
            when (val result = likeUseCase.invoke(
                song = state.value.track,
                isLike = isLike
            )) {
                is ResultWork.Error -> {
                    _eventFlow.send(OnError(result.error.asUiText()))
                    _state.update { currentState ->
                        currentState.copy(loadingLike = false)
                    }
                }

                is ResultWork.Success -> {
                    _state.update { currentState ->
                        currentState.copy(
                            lastLike = result.data,
                            isLiked = result.data.isLiked,
                            loadingLike = false
                        )
                    }
                }
            }
        }
    }

    private fun deleteLike(likeId: Int) {
        _state.update { currentState ->
            currentState.copy(loadingLike = true)
        }
        viewModelScope.launch {
            when (val result = deleteLikeUseCase.invoke(
                likeId.toLong()
            )) {
                is ResultWork.Error -> {
                    _eventFlow.send(OnError(result.error.asUiText()))
                    _state.update { currentState ->
                        currentState.copy(loadingLike = false)
                    }
                }

                is ResultWork.Success -> {
                    _state.update { currentState ->
                        currentState.copy(
                            lastLike = null,
                            isLiked = false,
                            loadingLike = false
                        )
                    }
                }
            }
        }
    }

    private fun updateSongs() {
        viewModelScope.launch {
            webSocketRepository.getStateStream().collect { collector ->
                when (collector) {
                    is ResultWork.Error -> {
                        // Фоновые сбои WebSocket не затапливают UI Снекбарами
                    }

                    is ResultWork.Success -> {
                        state.value.radioId?.let { id ->
                            when (val result = collector.data) {
                                is WebSocketMessage.SongAdd -> {
                                    val rightSongs =
                                        result.songs.filter { song -> song.radioId == id }
                                    _state.update { currentState ->
                                        currentState.copy(
                                            lastSongs = (rightSongs + currentState.lastSongs).take(10)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
