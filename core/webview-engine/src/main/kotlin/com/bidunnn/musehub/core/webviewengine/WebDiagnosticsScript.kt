package com.bidunnn.musehub.core.webviewengine

object WebDiagnosticsScript {
    fun build(): String {
        return ("(function(){" +
            "if(window.__mhDiagWrapped)return;window.__mhDiagWrapped=true;" +
            "window.__mhDiag=function(payload){try{if(window.MuseDiagBridge){window.MuseDiagBridge.postMessage(JSON.stringify(payload));}}catch(e){}};" +
            "var _WS=window.WebSocket;" +
            "if(_WS){" +
            "var _K={CONNECTING:_WS.CONNECTING,OPEN:_WS.OPEN,CLOSING:_WS.CLOSING,CLOSED:_WS.CLOSED};" +
            "function _h(u){try{var a=new URL(u,location.href);return a.hostname||\"unknown\";}catch(e){return \"unknown\";}}" +
            "var _W=function(url,protocols){var inst=new _WS(url,protocols);var host=_h(url);" +
            "inst.addEventListener(\"error\",function(){try{window.__mhDiag({kind:\"ws_error\",host:host,detail:\"error\"});}catch(e){}});" +
            "inst.addEventListener(\"close\",function(ev){try{window.__mhDiag({kind:\"ws_close\",host:host,detail:\"close \"+ev.code});}catch(e){}});" +
            "return inst;};" +
            "try{_W.prototype=_WS.prototype;}catch(e){}" +
            "try{for(var k in _K){_W[k]=_K[k];}}catch(e){}" +
            "window.WebSocket=_W;}" +
            "function _cat(n){if(!n)return \"Other\";var a=[\"TypeError\",\"ReferenceError\",\"SyntaxError\",\"RangeError\",\"NetworkError\",\"SecurityError\",\"NotAllowedError\",\"AbortError\",\"QuotaExceededError\"];for(var i=0;i<a.length;i++){if(n.indexOf(a[i])>=0)return a[i];}return \"Other\";}" +
            "window.addEventListener(\"error\",function(ev){try{var n=(ev.error&&ev.error.name)||\"\";window.__mhDiag({kind:\"js_error\",host:location.hostname,detail:_cat(n)});}catch(e){}});" +
            "window.addEventListener(\"unhandledrejection\",function(ev){try{var n=(ev.reason&&ev.reason.name)||\"\";window.__mhDiag({kind:\"js_error\",host:location.hostname,detail:_cat(n)});}catch(e){}});" +
            "})()")
    }
}
