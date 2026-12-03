package com.edurda77.impuls.data.handler

import com.edurda77.impuls.domain.utils.DataError
import com.edurda77.impuls.domain.utils.ResultWork
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import kotlin.coroutines.cancellation.CancellationException

suspend fun <D> handleResponse(data: suspend () -> D): ResultWork<D, DataError.Network> {
    return try {
        ResultWork.Success(data())
    } catch (e: ResponseException) {
        when (e.response.status.value) {
            in 400..499 -> ResultWork.Error(DataError.Network.BAD_REQUEST)
            in 500..599 -> ResultWork.Error(DataError.Network.SERVER_ERROR)
            else -> ResultWork.Error(DataError.Network.UNKNOWN)
        }
    } catch (e: UnknownHostException) {
        e.printStackTrace()
        ResultWork.Error(DataError.Network.NO_INTERNET)
    } catch (e: UnresolvedAddressException) {
        e.printStackTrace()
        ResultWork.Error(DataError.Network.NO_INTERNET)
    } catch (e: HttpRequestTimeoutException) {
        e.printStackTrace()
        ResultWork.Error(DataError.Network.NO_INTERNET)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.printStackTrace()
        ResultWork.Error(DataError.Network.UNKNOWN)
    }
}
