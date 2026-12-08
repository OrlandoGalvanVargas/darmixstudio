package com.darmix.darmixstudio

import android.app.Application
import com.darmix.darmixstudio.audio.Exporter
import com.darmix.darmixstudio.audio.StudioEngine
import com.darmix.darmixstudio.data.CalibrationStore
import com.darmix.darmixstudio.data.ProjectRepository

class DarmixStudioApp : Application() {

    lateinit var repository: ProjectRepository
        private set
    lateinit var calibration: CalibrationStore
        private set
    lateinit var engine: StudioEngine
        private set
    lateinit var exporter: Exporter
        private set

    override fun onCreate() {
        super.onCreate()
        repository = ProjectRepository(this)
        calibration = CalibrationStore(this)
        engine = StudioEngine(this, calibration)
        exporter = Exporter(this)
    }
}
