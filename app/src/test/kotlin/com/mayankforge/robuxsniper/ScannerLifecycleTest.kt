package com.mayankforge.robuxsniper

import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Looper
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import com.mayankforge.robuxsniper.core.FailureKind
import com.mayankforge.robuxsniper.core.FetchResult
import com.mayankforge.robuxsniper.scan.PauseReason
import com.mayankforge.robuxsniper.scan.ScanWorker
import com.mayankforge.robuxsniper.scan.ScannerController
import com.mayankforge.robuxsniper.scan.ScannerService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class ScannerLifecycleTest {
    private val c get() = testApp.container

    private fun eventually(what: String, condition: () -> Boolean) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("Did not happen: $what")
    }

    private fun backgroundWork() = WorkManager.getInstance(testApp).getWorkInfosForUniqueWork(ScannerController.WORK_NAME).get()

    @Test fun `start saves the choice schedules background checks and starts the service`() = runBlocking {
        c.controller.start()
        assertTrue(c.settings.current().scanningEnabled)
        assertEquals(WorkInfo.State.ENQUEUED, backgroundWork().single().state)
        assertEquals(ScannerService::class.java.name, shadowOf(testApp).nextStartedService.component!!.className)
    }

    @Test fun `service goes to the foreground scans and stops when scanning is switched off`() {
        runBlocking { c.controller.start() }
        val controller = Robolectric.buildService(ScannerService::class.java).create().startCommand(0, 1)
        val service = shadowOf(controller.get())
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, controller.get().foregroundServiceType)
        assertTrue(c.controller.live.value)
        eventually("first scan") { testApp.source.calls == 1 }
        runBlocking { c.controller.stop() }
        eventually("service stops itself") { service.isStoppedBySelf }
        controller.destroy()
        assertFalse(c.controller.live.value)
        assertEquals(WorkInfo.State.CANCELLED, backgroundWork().single().state)
    }

    @Test fun `status notification names the cheapest listing that passes the filters`() {
        allowNotifications()
        testApp.source.next = success(offer("login", "0.0030").copy(deliveryMethod = "LoginMethod"), offer("a", "0.0040"))
        runBlocking { c.controller.start() }
        val controller = Robolectric.buildService(ScannerService::class.java).create().startCommand(0, 1)
        eventually("status text") { posted.any { it.extras.getCharSequence("android.text").toString().startsWith("Cheapest €0.00400 of 2 listings") } }
        controller.destroy()
    }

    @Test fun `stop button in the notification switches scanning off`() {
        runBlocking { c.controller.start() }
        Robolectric.buildService(ScannerService::class.java, Intent(ScannerService.ACTION_STOP)).create().startCommand(0, 1)
        eventually("scanning off") { runBlocking { !c.settings.current().scanningEnabled } }
    }

    @Test fun `android time limit pauses live scanning but keeps background checks`() {
        runBlocking { c.controller.start() }
        val controller = Robolectric.buildService(ScannerService::class.java).create().startCommand(0, 1)
        controller.get().onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        controller.destroy()
        assertEquals(PauseReason.TIME_LIMIT, c.controller.paused.value)
        assertTrue(runBlocking { c.settings.current().scanningEnabled })
        assertEquals(WorkInfo.State.ENQUEUED, backgroundWork().single().state)
    }

    private fun runWorker() = runBlocking { TestListenableWorkerBuilder<ScanWorker>(testApp).build().doWork() }

    @Test fun `background check scans only when scanning is on and not live`() {
        assertEquals(ListenableWorker.Result.success(), runWorker())
        assertEquals(0, testApp.source.calls)
        runBlocking { c.settings.update { it.copy(scanningEnabled = true) } }
        runWorker()
        assertEquals(1, testApp.source.calls)
        c.controller.onServiceStarted()
        runWorker()
        assertEquals(1, testApp.source.calls)
    }

    @Test fun `repeated refusals switch the scanner off`() {
        allowNotifications()
        runBlocking {
            c.settings.update { it.copy(scanningEnabled = true) }
            testApp.source.next = FetchResult.Failure(FailureKind.BLOCKED, "refused")
            c.engine.scan()
            val dao = c.database.dao()
            dao.saveScanState(dao.currentScanState()!!.copy(failures = 3))
            assertTrue(c.controller.stopIfBlocked())
            assertFalse(c.settings.current().scanningEnabled)
        }
        assertNull(c.controller.paused.value)
        assertTrue(posted.any { it.extras.getString("android.title") == "Scanner stopped" })
    }
}
