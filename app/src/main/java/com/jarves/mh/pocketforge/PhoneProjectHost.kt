package com.jarves.mh.pocketforge

import android.app.Application
import com.jarves.mh.ui.MainViewModel

/** One process-lifetime owner shared by the activity and the explicitly started phone service. */
object PhoneProjectHost {
    private var model: MainViewModel? = null
    @Synchronized fun get(application: Application): MainViewModel =
        model ?: MainViewModel(application).also { model = it }
}
