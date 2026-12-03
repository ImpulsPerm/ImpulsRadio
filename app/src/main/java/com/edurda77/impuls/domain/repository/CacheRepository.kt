package com.edurda77.impuls.domain.repository

import com.edurda77.impuls.domain.model.Province
import com.edurda77.impuls.domain.model.RadioStation
import com.edurda77.impuls.domain.utils.DataError
import com.edurda77.impuls.domain.utils.ResultWork
import kotlinx.coroutines.flow.Flow

interface CacheRepository {
    suspend fun insertRadio(
        radioStation: RadioStation
    ): ResultWork<Unit, DataError.LocalDataError>

    fun getAllData(): Flow<ResultWork<List<RadioStation>, DataError.LocalDataError>>

    suspend fun insertProvince(name: String, id: Int): ResultWork<Unit, DataError.LocalDataError>
    suspend fun clearCacheProvinces(): ResultWork<Unit, DataError.LocalDataError>
    suspend fun getAllProvinces(): ResultWork<List<Province>, DataError.LocalDataError>
    suspend fun insertRadioOfProvince(
        radioStation: RadioStation
    ): ResultWork<Unit, DataError.LocalDataError>

    suspend fun getRadiosByProvince(id: Int): ResultWork<List<RadioStation>, DataError.LocalDataError>
    suspend fun clearCacheRadiosByProvince(id: Int): ResultWork<Unit, DataError.LocalDataError>
}
