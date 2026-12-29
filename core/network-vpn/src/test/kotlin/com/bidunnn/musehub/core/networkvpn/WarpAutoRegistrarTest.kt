package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WarpAutoRegistrarTest {
    @Test fun parsesCloudflareRegResponseAndBuildsWgQuickConf() {
        val sample = """{"id":"dev-123","config":{"peers":[{"public_key":"bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo=","endpoint":{"host":"engage.cloudflareclient.com:0"}}],"interface":{"addresses":{"v4":"172.16.0.2","v6":"2606:4700:110::2"}}}}"""
        val reg = (WarpAutoRegistrar.parseRegistrationResponse(sample, "PRIV_KEY==") as AppResult.Success).value
        assertEquals("dev-123", reg.deviceId)
        assertEquals("engage.cloudflareclient.com:2408", reg.endpoint)
        val conf = reg.toWgQuickConfig()
        assertTrue(conf.contains("PrivateKey = PRIV_KEY=="))
        assertTrue(conf.contains("Address = 172.16.0.2/32, 2606:4700:110::2/128"))
        assertTrue(conf.contains("PublicKey = bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo="))
        assertTrue(conf.contains("Endpoint = engage.cloudflareclient.com:2408"))
    }
}
