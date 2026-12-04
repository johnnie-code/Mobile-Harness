package com.jarves.mh.ui

/** UI events only; verification and transfer remain in the existing updater. */
internal enum class UpdateEvent { DOWNLOAD, VERIFIED, CANCEL_DOWNLOAD, DOWNLOAD_FAILED, NEED_PERMISSION, INSTALL, INSTALL_RETURNED }
internal object UpdateTransitions {
    fun next(status: AppUpdateStatus?, event: UpdateEvent): AppUpdateStatus? = when (event) {
        UpdateEvent.DOWNLOAD -> if (status in setOf(AppUpdateStatus.AVAILABLE, AppUpdateStatus.ERROR)) AppUpdateStatus.DOWNLOADING else status
        UpdateEvent.VERIFIED -> if (status == AppUpdateStatus.DOWNLOADING) AppUpdateStatus.READY else status
        UpdateEvent.CANCEL_DOWNLOAD -> if (status == AppUpdateStatus.DOWNLOADING) AppUpdateStatus.AVAILABLE else status
        UpdateEvent.DOWNLOAD_FAILED -> if (status == AppUpdateStatus.DOWNLOADING) AppUpdateStatus.ERROR else status
        UpdateEvent.NEED_PERMISSION -> if (status == AppUpdateStatus.READY) AppUpdateStatus.PERMISSION_REQUIRED else status
        UpdateEvent.INSTALL -> if (status in setOf(AppUpdateStatus.READY, AppUpdateStatus.PERMISSION_REQUIRED)) AppUpdateStatus.INSTALLING else status
        UpdateEvent.INSTALL_RETURNED -> if (status in setOf(AppUpdateStatus.INSTALLING, AppUpdateStatus.PERMISSION_REQUIRED)) AppUpdateStatus.READY else status
    }
}
