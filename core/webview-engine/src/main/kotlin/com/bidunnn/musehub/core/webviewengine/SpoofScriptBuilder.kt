package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.common.SupportedRegion
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object SpoofScriptBuilder {
    private val json = Json
    private fun jsStr(v: String): String = json.encodeToString(v)
    private fun jsList(v: List<String>): String = json.encodeToString(v)

    fun timezoneSyncPrompt(ianaTimezone: String): String = "change my timezone to ${ianaTimezone.trim()}"

    fun jitteredCoords(region: SupportedRegion, seed: Long): Pair<Double, Double> {
        val rng = Random(seed)
        val dLat = (rng.nextDouble() - 0.5) * 0.04
        val dLng = (rng.nextDouble() - 0.5) * 0.04
        return (region.latitude + dLat).coerceIn(-89.9, 89.9) to (region.longitude + dLng).coerceIn(-179.9, 179.9)
    }

    fun build(config: SpoofConfig, region: SupportedRegion, sessionSeed: Long, nowEpochMs: Long = System.currentTimeMillis()): String {
        if (!config.enabled) return ""
        val cleanUa = config.userAgent.replace("; wv", "")
        val tzOffsetMinutes = runCatching {
            ZoneId.of(region.ianaTimezone).rules.getOffset(Instant.ofEpochMilli(nowEpochMs)).totalSeconds / -60
        }.getOrDefault(0)
        val (lat, lng) = jitteredCoords(region, sessionSeed)
        val primaryLang = region.languages.firstOrNull() ?: "en-US"
        val langsJson = jsList(region.languages)
        val tzJson = jsStr(region.ianaTimezone)
        val uaJson = jsStr(cleanUa)
        val platJson = jsStr(config.platform)
        val chPlatJson = jsStr(config.chPlatform)
        val chMobile = config.chMobile
        val chromeMajor = Regex("Chrome/(\\d+)").find(cleanUa)?.groupValues?.getOrNull(1) ?: "138"
        val androidVer = Regex("Android\\s+([0-9.]+)").find(cleanUa)?.groupValues?.getOrNull(1) ?: "15.0.0"
        val desktop = config.devicePreset == DevicePresetKind.DESKTOP_CHROME || !config.chMobile
        val uaModel = if (desktop) "" else "Pixel 9 Pro"
        val uaPlatformVersion = if (desktop) "" else androidVer
        val uaFullVersion = "$chromeMajor.0.0.0"
        val uaArch = if (desktop) "x86" else "arm64"
        val uaBitness = if (desktop) "64" else "64"
        val brandsJson = "[{brand:\"Not)A;Brand\",version:\"24\"},{brand:\"Chromium\",version:${jsStr(chromeMajor)}},{brand:\"Google Chrome\",version:${jsStr(chromeMajor)}}]"

        val sb = StringBuilder()
        sb.append("(function(){if(window.__mhSpoofed)return;window.__mhSpoofed=true;")
        sb.append("if(window.__mhTunnelVerified===undefined){window.__mhTunnelVerified=false;}")
        sb.append("function def(o,k,v){try{Object.defineProperty(o,k,{get:function(){return v;},configurable:true});}catch(e){}}")
        sb.append("def(navigator,\"userAgent\",$uaJson);")
        sb.append("def(navigator,\"platform\",$platJson);")
        sb.append("def(navigator,\"vendor\",\"Google Inc.\");")
        sb.append("def(navigator,\"hardwareConcurrency\",${config.hardwareConcurrency});")
        sb.append("def(navigator,\"deviceMemory\",${config.deviceMemoryGb});")
        sb.append("def(screen,\"width\",${config.screenWidth});def(screen,\"height\",${config.screenHeight});")
        sb.append("def(window,\"devicePixelRatio\",${config.devicePixelRatio});")
        sb.append("var brands=$brandsJson;")
        sb.append("var fullBrands=[{brand:\"Not)A;Brand\",version:\"24.0.0.0\"},{brand:\"Chromium\",version:${jsStr(uaFullVersion)}},{brand:\"Google Chrome\",version:${jsStr(uaFullVersion)}}];")
        sb.append("var uad={brands:brands,mobile:$chMobile,platform:$chPlatJson,getHighEntropyValues:function(hints){var o={architecture:${jsStr(uaArch)},bitness:${jsStr(uaBitness)},brands:brands,fullVersionList:fullBrands,mobile:$chMobile,model:${jsStr(uaModel)},platform:$chPlatJson,platformVersion:${jsStr(uaPlatformVersion)},uaFullVersion:${jsStr(uaFullVersion)},wow64:false};return Promise.resolve(o);}};")
        sb.append("def(navigator,\"userAgentData\",uad);")
        if (config.spoofLanguage) {
            sb.append("def(navigator,\"language\",${jsStr(primaryLang)});")
            sb.append("def(navigator,\"languages\",$langsJson);")
        }
        if (config.spoofTimezone) {
            sb.append("var _ro=Intl.DateTimeFormat.prototype.resolvedOptions;")
            sb.append("Intl.DateTimeFormat.prototype.resolvedOptions=function(){var r=_ro.call(this);r.timeZone=$tzJson;return r;};")
            sb.append("Date.prototype.getTimezoneOffset=function(){return $tzOffsetMinutes;};")
        }
        if (config.spoofGeolocation) {
            sb.append("var _geo={coords:{latitude:$lat,longitude:$lng,accuracy:28,altitude:null,altitudeAccuracy:null,heading:null,speed:null},timestamp:Date.now()};")
            sb.append("if(navigator.geolocation){navigator.geolocation.getCurrentPosition=function(ok){ok(_geo);};navigator.geolocation.watchPosition=function(ok){ok(_geo);return 1;};}")
        }
        if (config.webRtcRelayOnly) {
            sb.append("var _PC=window.RTCPeerConnection||window.webkitRTCPeerConnection;")
            sb.append("if(_PC){var _relayOnly=${config.webRtcRelayOnly};")
            sb.append("var _Wrapped=function(c,o){")
            sb.append("var cfg=Object.assign({},c);")
            sb.append("if(_relayOnly && window.__mhTunnelVerified!==true){cfg.iceTransportPolicy=\"relay\";}")
            sb.append("var pc=new _PC(cfg,o);")
            sb.append("if(_relayOnly && window.__mhTunnelVerified===true){")
            sb.append("var _skipHost=function(ev){try{var line=String((ev&&ev.candidate&&ev.candidate.candidate)||\"\");return line.indexOf(\"typ host\")>=0;}catch(e){return false;}};")
            sb.append("var _origAdd=pc.addEventListener;")
            sb.append("pc.addEventListener=function(t,fn,o2){if(t===\"icecandidate\"){var w=function(ev){if(!_skipHost(ev)){fn.call(this,ev);}};return _origAdd.call(pc,t,w,o2);}return _origAdd.call(pc,t,fn,o2);};")
            sb.append("try{Object.defineProperty(pc,\"onicecandidate\",{configurable:true,get:function(){return pc.__mhIceFn;},set:function(fn){pc.__mhIceFn=(fn&&function(ev){if(!_skipHost(ev)){fn.call(pc,ev);}})||null;}});}catch(e){}")
            sb.append("}")
            sb.append("if(window.__mhDiag){")
            sb.append("pc.addEventListener(\"iceconnectionstatechange\",function(){try{var s=pc.iceConnectionState;if(s===\"failed\"||s===\"disconnected\"){window.__mhDiag({kind:\"webrtc_state\",host:location.host,detail:s});}}catch(e){}});")
            sb.append("pc.addEventListener(\"connectionstatechange\",function(){try{var s=pc.connectionState;if(s===\"failed\"||s===\"disconnected\"){window.__mhDiag({kind:\"webrtc_state\",host:location.host,detail:s});}}catch(e){}});")
            sb.append("pc.addEventListener(\"icecandidateerror\",function(ev){try{window.__mhDiag({kind:\"webrtc_state\",host:location.host,detail:\"ice_error \"+ev.errorCode});}catch(e){}});")
            sb.append("}")
            sb.append("return pc;};")
            sb.append("_Wrapped.prototype=_PC.prototype;")
            sb.append("try{_Wrapped.generateCertificate=_PC.generateCertificate;}catch(e){}")
            sb.append("window.RTCPeerConnection=_Wrapped;}")
        }
        if (config.canvasNoiseEnabled) {
            val n = ((sessionSeed % 3L) + 1L).toInt()
            sb.append("window.__mhCanvasNoise=$n;var _td=HTMLCanvasElement.prototype.toDataURL;HTMLCanvasElement.prototype.toDataURL=function(){try{var c=this.getContext(\"2d\");if(c){var d=c.getImageData(0,0,1,1);d.data[0]=(d.data[0]+$n)%255;c.putImageData(d,0,0);}}catch(e){}return _td.apply(this,arguments);};")
        }
        sb.append("})();")
        return sb.toString()
    }
}
