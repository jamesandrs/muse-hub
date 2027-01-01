package com.bidunnn.musehub.core.webviewengine

object WebDiagnosticsScript {
    fun build(): String {
        return ("(function(){" +
            "if(window.__mhDiagWrapped)return;window.__mhDiagWrapped=true;" +
            "window.__mhDiag=function(payload){try{if(window.MuseDiagBridge){window.MuseDiagBridge.postMessage(JSON.stringify(payload));}}catch(e){}};" +
            "function _h(u){try{var a=new URL(u,location.href);return a.hostname||\"unknown\";}catch(e){return \"unknown\";}}" +
            "function _rp(u){try{var a=new URL(u,location.href);return a.protocol+\"//\"+a.host+a.pathname;}catch(e){return \"unknown\";}}" +
            "function _cat(n){if(!n)return \"Other\";var a=[\"TypeError\",\"ReferenceError\",\"SyntaxError\",\"RangeError\",\"NetworkError\",\"SecurityError\",\"NotAllowedError\",\"AbortError\",\"QuotaExceededError\"];for(var i=0;i<a.length;i++){if(n.indexOf(a[i])>=0)return a[i];}return \"Other\";}" +
            "var _WS=window.WebSocket;" +
            "if(_WS){" +
            "var _K={CONNECTING:_WS.CONNECTING,OPEN:_WS.OPEN,CLOSING:_WS.CLOSING,CLOSED:_WS.CLOSED};" +
            "var _W=function(url,protocols){var inst=new _WS(url,protocols);var host=_h(url);var path=_rp(url);" +
            "inst.addEventListener(\"error\",function(){try{window.__mhDiag({kind:\"ws_error\",host:host,detail:\"state \"+inst.readyState,readyState:inst.readyState,sourcePath:path,resourceType:\"websocket\"});}catch(e){}});" +
            "inst.addEventListener(\"close\",function(ev){try{window.__mhDiag({kind:\"ws_close\",host:host,detail:\"close \"+ev.code+\" clean \"+!!ev.wasClean,wsCloseCode:ev.code,wasClean:!!ev.wasClean,sourcePath:path,resourceType:\"websocket\"});}catch(e){}});" +
            "return inst;};" +
            "try{_W.prototype=_WS.prototype;}catch(e){}" +
            "try{for(var k in _K){_W[k]=_K[k];}}catch(e){}" +
            "window.WebSocket=_W;}" +
            "var _F=window.fetch;" +
            "if(_F){" +
            "window.fetch=function(input,init){" +
            "var url=\"\";var method=\"GET\";try{url=typeof input===\"string\"?input:((input&&input.url)||\"\");method=(init&&init.method)||(input&&input.method)||\"GET\";}catch(e){}" +
            "try{var p=_F.apply(this,arguments);return p.then(function(res){" +
            "try{if(res&&res.status>=400){window.__mhDiag({kind:\"fetch_error\",host:_h(url),detail:\"HTTP \"+res.status,httpStatus:res.status,httpMethod:String(method).toUpperCase(),sourcePath:_rp(url),resourceType:\"fetch\"});}}catch(e){}" +
            "return res;},function(err){try{window.__mhDiag({kind:\"fetch_error\",host:_h(url),detail:_cat(err&&err.name),errName:(err&&err.name)||\"Error\",httpMethod:String(method).toUpperCase(),sourcePath:_rp(url),resourceType:\"fetch\"});}catch(e){}throw err;});" +
            "}catch(e){return _F.apply(this,arguments);}}" +
            "}" +
            "window.addEventListener(\"error\",function(ev){try{" +
            "if(ev&&ev.target&&ev.target!==window){var t=ev.target.tagName?ev.target.tagName.toLowerCase():\"unknown\";var src=ev.target.src||ev.target.href||\"\";window.__mhDiag({kind:\"fetch_error\",host:_h(src),detail:\"resource_load\",resourceType:t,sourcePath:_rp(src)});return;}" +
            "var n=(ev&&ev.error&&ev.error.name)||\"\";window.__mhDiag({kind:\"js_error\",host:location.hostname,detail:_cat(n),errName:n||\"Error\",sourcePath:_rp(ev&&ev.filename?ev.filename:location.href),lineNumber:(ev&&ev.lineno)||0});" +
            "}catch(e){}},true);" +
            "window.addEventListener(\"unhandledrejection\",function(ev){try{var r=ev&&ev.reason;var n=(r&&r.name)||\"\";window.__mhDiag({kind:\"unhandledrejection\",host:location.hostname,detail:_cat(n),errName:n||\"Error\"});}catch(e){}});" +
            "try{var _C=console.error;console.error=function(){try{var s=\"\";for(var i=0;i<arguments.length;i++){var a=arguments[i];if(typeof a===\"string\"){s+=a+\" \";}else if(a&&a.name){s+=a.name+\" \";}}window.__mhDiag({kind:\"console_error\",host:location.hostname,detail:_cat(s),consoleLevel:\"ERROR\",sourcePath:_rp(location.href)});}catch(e){}return _C.apply(console,arguments);};}catch(e){}" +
            "})()")
    }
}
