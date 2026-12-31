package com.bidunnn.musehub.core.webviewengine

/**
 * Pluggable selectors for passive `https://muse.ai` Usage DOM extraction.
 *
 * UNVERIFIED_LIVE_DOM: Real `muse.ai` Usage DOM selectors and structured payload keys
 * have not yet been confirmed against a live authenticated capture. Defaults stay
 * empty/conservative so unmatched reads return `null` (rendered as `—`, never fake numbers).
 */
data class QuotaProbeSelectors(
    val globalHookProperty: String = "__MUSE_HUB_QUOTA_HOOK__",
    val weeklyPercentSelectors: List<String> = emptyList(),
    val bonusTextSelectors: List<String> = emptyList(),
    val resetAttrSelectors: List<String> = emptyList(),
)

object QuotaUsageProbeScript {
    fun build(selectors: QuotaProbeSelectors = QuotaProbeSelectors()): String {
        val hook = jsQuote(selectors.globalHookProperty)
        val pctSel = selectors.weeklyPercentSelectors.joinToString(",") { jsQuote(it) }
        val bonusSel = selectors.bonusTextSelectors.joinToString(",") { jsQuote(it) }
        val resetSel = selectors.resetAttrSelectors.joinToString(",") { jsQuote(it) }
        return """(function(){
if(location.origin!=='https://muse.ai')return null;
try{
var hook=window[$hook];
if(typeof hook==='function'){var v=hook();if(v&&typeof v==='object')return JSON.stringify(v);}
if(hook&&typeof hook==='object'){return JSON.stringify(hook);}
var out={};
var ps=[$pctSel];
for(var i=0;i<ps.length;i++){
var el=document.querySelector(ps[i]);
if(el&&el.textContent){var m=el.textContent.match(/\b(100|[1-9]?\d)\s*%/);if(m){out.weeklyFreePercent=Number(m[1]);break;}}
}
var bs=[$bonusSel];
for(var j=0;j<bs.length;j++){
var bel=document.querySelector(bs[j]);
if(bel&&bel.textContent&&bel.textContent.trim()){out.bonusRawText=bel.textContent.trim();break;}
}
var rs=[$resetSel];
for(var k=0;k<rs.length;k++){
var rel=document.querySelector(rs[k]);
if(rel){var raw=rel.getAttribute('datetime')||rel.getAttribute('data-reset-at')||'';if(raw.trim()){out.resetAtIso=raw.trim();break;}}
}
if(Object.keys(out).length===0)return null;
return JSON.stringify(out);
}catch(e){return null;}
})()"""
    }

    private fun jsQuote(value: String): String =
        "\"" + value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r") + "\""
}

sealed interface QuotaRefreshResult {
    data object Requested : QuotaRefreshResult
    data class Skipped(val reason: String) : QuotaRefreshResult
}

object QuotaProbeGuard {
    fun canProbe(
        isWarm: Boolean,
        isSleeping: Boolean,
        isVoiceCallActive: Boolean,
        isStreamingReply: Boolean,
        isDownloading: Boolean,
        currentUrl: String,
    ): QuotaRefreshResult = when {
        isSleeping -> QuotaRefreshResult.Skipped("Account is sleeping — wake to refresh")
        !isWarm -> QuotaRefreshResult.Skipped("Open account first to refresh quota")
        isVoiceCallActive -> QuotaRefreshResult.Skipped("Paused during active voice call")
        isStreamingReply -> QuotaRefreshResult.Skipped("Paused while reply is streaming")
        isDownloading -> QuotaRefreshResult.Skipped("Paused during active download")
        !currentUrl.startsWith("https://muse.ai") -> QuotaRefreshResult.Skipped("Quota only reads on muse.ai")
        else -> QuotaRefreshResult.Requested
    }
}
