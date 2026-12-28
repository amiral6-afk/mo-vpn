package com.v2ray.ang.ui.account

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.ui.base.BaseViewModel
import com.v2ray.ang.util.QRCodeDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Encodes the subscription URI off the main thread; owns the generated bitmap. */
class SubscriptionQrViewModel(application: Application) : BaseViewModel(application) {

    private val _qrCode = MutableStateFlow<Bitmap?>(null)
    val qrCode: StateFlow<Bitmap?> = _qrCode.asStateFlow()

    private var job: Job? = null

    fun generate(url: String) {
        job?.cancel()
        _qrCode.value = null
        if (url.isEmpty()) return
        job = viewModelScope.launch {
            _qrCode.value = withContext(Dispatchers.Default) { QRCodeDecoder.createQRCode(url) }
        }
    }
}
