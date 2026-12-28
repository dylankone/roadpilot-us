package com.roadpilot.us.auto

import androidx.car.app.CarAppService
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

/**
 * Android Auto entry point for RoadPilot US.
 * Uses ALLOW_ALL_HOSTS_VALIDATOR so sideloaded APK builds can run when
 * Unknown Sources is enabled in Android Auto Developer Settings.
 */
class RoadPilotCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = RoadPilotCarSession()
}
