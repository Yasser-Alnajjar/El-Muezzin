package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegistrationTest {
    @Test fun reportsOnFirstLaunchAndAfterAnUpdateOnly() {
        assertTrue(Registration.needsReport(null, "1.0.29"))
        assertTrue(Registration.needsReport("1.0.28", "1.0.29"))
        assertFalse(Registration.needsReport("1.0.29", "1.0.29"))
    }

    @Test fun payloadHasOnlyTheThreeFields() {
        assertEquals(
            """{"installationId":"3f2b8c1e-9a4d-4e6b-8c7a-1d2e3f4a5b6c","appVersion":"1.0.29","platform":"android"}""",
            Registration.payload("3f2b8c1e-9a4d-4e6b-8c7a-1d2e3f4a5b6c", "1.0.29")
        )
    }

    @Test fun onlySuccessStatusesCountAsRegistered() {
        assertTrue(Registration.succeeded(200))
        assertTrue(Registration.succeeded(201))
        assertFalse(Registration.succeeded(400))
        assertFalse(Registration.succeeded(429))
        assertFalse(Registration.succeeded(500))
    }
}
