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
) {
    fun hasSelectors(): Boolean =
        weeklyPercentSelectors.isNotEmpty() || bonusTextSelectors.isNotEmpty() || resetAttrSelectors.isNotEmpty()
}

object QuotaUsageProbeScript {
    fun build(selectors: QuotaProbeSelectors = QuotaProbeSelectors()): String {
        val hook = jsQuote(selectors.globalHookProperty)
        val pctSel = selectors.weeklyPercentSelectors.joinToString(",") { jsQuote(it) }
        val bonusSel = selectors.bonusTextSelectors.joinToString(",") { jsQuote(it) }
        val resetSel = selectors.resetAttrSelectors.joinToString(",") { jsQuote(it) }
        return """(function(){
if(!(location.protocol==='https:'&&(location.hostname==='muse.ai'||location.hostname.endsWith('.muse.ai'))))return null;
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
if(rel){
var cands=[rel.getAttribute('data-reset-at'),rel.getAttribute('datetime')];
for(var c=0;c<cands.length;c++){var raw=(cands[c]||'').trim();if(raw&&/^\d{4}-\d{2}-\d{2}T.*(Z|[+-]\d{2}:\d{2})/.test(raw)){out.resetAtIso=raw;break;}}
if(out.resetAtIso)break;
}
}
// Generic rendered Usage fallback: "Additional tokens" block with
// "5% used (946M tokens left)" and optional "Never expires".
var bodyText=(document.body&&document.body.innerText)?document.body.innerText:'';
if(bodyText){
var lines=bodyText.split(/\r?\n/);
var trimmed=[];
for(var li=0;li<lines.length;li++){var t=lines[li].trim();if(t)trimmed.push(t);}
var addIdx=-1;
for(var ai=0;ai<trimmed.length;ai++){if(/additional\s+tokens/i.test(trimmed[ai])){addIdx=ai;break;}}
if(addIdx>=0){
var addText=trimmed.slice(addIdx,addIdx+8).join('\n');
var addUsed=addText.match(/(\d{1,3})\s*%\s*used\b/i);
if(addUsed){var au=parseInt(addUsed[1],10);if(au>=0&&au<=100){out.bonusUsedPercent=au;out.bonusPercentRemaining=100-au;}}
else{var addRem=addText.match(/(\d{1,3})\s*%\s*(?:remaining|left)\b/i);if(addRem){var ar=parseInt(addRem[1],10);if(ar>=0&&ar<=100)out.bonusPercentRemaining=ar;}}
var leftMatch=addText.match(/\(([^)]*(?:left|tokens?)[^)]*)\)/i)||addText.match(/([0-9][0-9.,]*\s*[KMB]?\s*(?:tokens left|tokens remaining|token left))/i);
if(leftMatch)out.bonusLeftText=leftMatch[1].trim();
if(/never\s+expires/i.test(addText))out.bonusNeverExpires=true;
if(out.bonusLeftText||out.bonusPercentRemaining!=null)out.bonusRawText=addText.trim();
}
if(out.weeklyFreePercent==null){
var before=addIdx>=0?trimmed.slice(0,addIdx).join('\n'):bodyText;
var wu=before.match(/(\d{1,3})\s*%\s*used\b/i);
if(wu){var w=parseInt(wu[1],10);if(w>=0&&w<=100)out.weeklyFreePercent=100-w;}
else{var wr=before.match(/(\d{1,3})\s*%\s*(?:remaining|left)\b/i);if(wr){var w2=parseInt(wr[1],10);if(w2>=0&&w2<=100)out.weeklyFreePercent=w2;}}
}
}
if(Object.keys(out).length===0)return null;
return JSON.stringify(out);
}catch(e){return null;}
})()"""
    }

    fun buildServerActionProbe(): String = """(function(){
var st=window.__mhQuota;
if(!st){st={running:false,result:null,runId:0};window.__mhQuota=st;}
if(st.running){return JSON.stringify({ok:true,pending:true});}
if(st.result){var r=st.result;st.result=null;return JSON.stringify(r);}
if(!(location.protocol==='https:'&&(location.hostname==='muse.ai'||location.hostname.endsWith('.muse.ai')))){return JSON.stringify({ok:false,pending:false,stage:'wrong_origin'});}
st.running=true;
var runId=(st.runId||0)+1;st.runId=runId;
var watchdog=setTimeout(function(){if(st.running&&st.runId===runId){st.running=false;st.result={ok:false,pending:false,stage:'js_timeout'};}},12000);
var finish=function(res){if(st.runId!==runId)return;clearTimeout(watchdog);st.running=false;st.result=res;};
(async function(){
var stage='js_error';var scriptsScanned=0;var hasAction=false;var hasPreload=false;
try{
var auth=await fetch('/api/auth/check',{method:'POST',credentials:'include',cache:'no-store'});
if(auth.status===401||auth.status===403){finish({ok:false,pending:false,stage:'auth_check',httpStatus:auth.status});return;}
var actionRe=/createServerReference\)?\("([0-9a-f]{32,64})"[^)]*"fetchSubscriptionAction"\)/;
var preloadRe=/\.A\((\d+)\)\.then\(\(\{preloadHatchSettingsData\b/;
var action=null;var preloadId=null;
var scan=function(txt){if(!txt)return;var m=txt.match(actionRe);if(m&&!action){action=m[1];}if(!preloadId){var p=txt.match(preloadRe);if(p){preloadId=p[1];}}};
var scripts=Array.prototype.slice.call(document.querySelectorAll('script[src*="/_next/static/"]'));
for(var i=0;i<scripts.length;i++){
try{var r=await fetch(scripts[i].src,{cache:'force-cache'});if(r&&r.ok){scan(await r.text());scriptsScanned++;}}catch(e){}
if(action)break;
}
if(!action&&preloadId){
try{
if(globalThis.TURBOPACK&&typeof globalThis.TURBOPACK.push==='function'){
var captured=null;
globalThis.TURBOPACK.push(function(id){captured=id;});
if(captured&&typeof captured.A==='function'){
var chunk=captured.A(Number(preloadId));
if(chunk&&typeof chunk.then==='function'){
var text=await chunk.then(function(m){return typeof m==='string'?m:'';});
scan(text);scriptsScanned++;
}
}
}
}catch(e){}
}
hasAction=!!action;hasPreload=!!preloadId;
if(!action){finish({ok:false,pending:false,stage:'action_not_found',scriptsScanned:scriptsScanned,hasAction:false,hasPreload:hasPreload});return;}
var resp=await fetch(location.pathname,{method:'POST',headers:{'Next-Action':action,'Accept':'text/x-component','Content-Type':'text/plain;charset=UTF-8'},credentials:'include',body:JSON.stringify([{includeAgreement:true}])});
if(!resp||!resp.ok){finish({ok:false,pending:false,stage:'http_error',httpStatus:resp?resp.status:0,scriptsScanned:scriptsScanned,hasAction:true});return;}
var bodyText=await resp.text();
var usage=null;var sub=null;
var walk=function(node,depth){
if(!node||depth>10||usage)return;
if(typeof node!=='object')return;
if(node.usage&&typeof node.usage==='object'&&!Array.isArray(node.usage)){usage=node.usage;sub=node;return;}
if(Array.isArray(node)){for(var i=0;i<node.length&&!usage;i++){walk(node[i],depth+1);}return;}
var keys=Object.keys(node);
for(var k=0;k<keys.length&&!usage;k++){walk(node[keys[k]],depth+1);}
};
var lines=bodyText.split('\n');
for(var li=0;li<lines.length&&!usage;li++){
var line=lines[li];if(!line)continue;
var idx=line.indexOf(':');
var payload=idx>=0?line.slice(idx+1):line;
payload=payload.trim();
if(!payload)continue;
var first=payload.charAt(0);
if(first!=='{'&&first!=='[')continue;
try{walk(JSON.parse(payload),0);}catch(e){}
}
if(!usage){finish({ok:false,pending:false,stage:'rsc_no_usage',scriptsScanned:scriptsScanned,hasAction:true});return;}
sub=sub||{};
var str=function(v){return typeof v==='string'&&v.trim()?v.trim():null;};
var num=function(v){return typeof v==='number'&&isFinite(v)?v:null;};
var bool=function(v){return typeof v==='boolean'?v:null;};
var state=String(usage.state||usage.quotaState||'');
var quotaStatus=String(usage.quotaStatus||usage.quota_status||'');
var unlimited=state==='UNLIMITED'||quotaStatus==='UNLIMITED';
var depleted=state==='DEPLETED'||quotaStatus==='DEPLETED';
var rawUsed=typeof usage.percentUsed==='number'?usage.percentUsed:(typeof usage.percent_used==='number'?usage.percent_used:null);
var used=unlimited?0:(depleted?100:(rawUsed!==null?Math.max(0,Math.min(100,Math.round(rawUsed))):null));
if(used===null){finish({ok:false,pending:false,stage:'rsc_no_usage',scriptsScanned:scriptsScanned,hasAction:true});return;}
var resetRaw=usage.resetsAt!=null?usage.resetsAt:(usage.resets_at!=null?usage.resets_at:null);
var topupTotal=num(sub.topupTotal!=null?sub.topupTotal:sub.topup_total);
if(topupTotal===null)topupTotal=num(usage.topupTotal!=null?usage.topupTotal:usage.topup_total);
var topupBalance=num(sub.topupBalance!=null?sub.topupBalance:sub.topup_balance);
if(topupBalance===null)topupBalance=num(usage.topupBalance!=null?usage.topupBalance:usage.topup_balance);
var topupRowValueLabel=str(sub.topupRowValueLabel!=null?sub.topupRowValueLabel:sub.topup_row_value_label);
if(!topupRowValueLabel)topupRowValueLabel=str(sub.extraValue!=null?sub.extraValue:sub.extra_value);
if(!topupRowValueLabel)topupRowValueLabel=str(usage.topupRowValueLabel!=null?usage.topupRowValueLabel:usage.topup_row_value_label);
if(!topupRowValueLabel)topupRowValueLabel=str(usage.extraValue!=null?usage.extraValue:usage.extra_value);
var topupRowLabel=str(sub.topupRowLabel!=null?sub.topupRowLabel:sub.topup_row_label);
if(!topupRowLabel)topupRowLabel=str(usage.topupRowLabel!=null?usage.topupRowLabel:usage.topup_row_label);
var topupNeverExpires=bool(sub.topupNeverExpires!=null?sub.topupNeverExpires:sub.topup_never_expires);
if(topupNeverExpires===null)topupNeverExpires=bool(sub.neverExpires!=null?sub.neverExpires:sub.never_expires);
if(topupNeverExpires===null)topupNeverExpires=bool(usage.topupNeverExpires!=null?usage.topupNeverExpires:usage.neverExpires);
if(topupNeverExpires===null&&topupRowValueLabel&&/never\s+expires/i.test(topupRowValueLabel))topupNeverExpires=true;
var topupFooter=str(sub.topupRowFooter!=null?sub.topupRowFooter:sub.topup_row_footer);
if(topupNeverExpires===null&&topupFooter&&/never\s+expires/i.test(topupFooter))topupNeverExpires=true;
var extraUsed=null;
if(topupRowValueLabel){var am=topupRowValueLabel.match(/(\d{1,3})\s*%\s*used\b/i);if(am){var au=parseInt(am[1],10);if(au>=0&&au<=100)extraUsed=au;}}
if(extraUsed===null&&topupTotal!==null&&topupTotal>0&&topupBalance!==null){extraUsed=Math.round(((topupTotal-topupBalance)/topupTotal)*100);}
var planLabel=str(sub.usageRowLabel!=null?sub.usageRowLabel:sub.usage_row_label);
if(!planLabel&&sub.tier&&(sub.tier.name||sub.tier.label))planLabel=str(sub.tier.name||sub.tier.label);
if(!planLabel&&usage.plan&&(usage.plan.label||usage.plan.name))planLabel=str(usage.plan.label||usage.plan.name);
var planValue=str(sub.usageRowValueLabel!=null?sub.usageRowValueLabel:sub.usage_row_value_label);
if(!planValue&&usage.planValue!=null)planValue=String(usage.planValue);
if(!planValue&&usage.plan_value!=null)planValue=String(usage.plan_value);
var extraValue=topupRowValueLabel||str(sub.extraValue!=null?sub.extraValue:sub.extra_value)||str(usage.extraValue!=null?usage.extraValue:usage.extra_value);
var resetText=str(sub.statusSubtitle!=null?sub.statusSubtitle:sub.status_subtitle);
if(!resetText)resetText=str(sub.usageRowFooter!=null?sub.usageRowFooter:sub.usage_row_footer);
if(!resetText&&usage.resetText!=null)resetText=String(usage.resetText);
if(!resetText&&usage.reset_text!=null)resetText=String(usage.reset_text);
var candidateKeys=[];
var seenKeys={};
var typeOf=function(v){if(v===null)return 'null';if(Array.isArray(v))return 'array';return typeof v;};
var addKeys=function(obj,prefix){
if(!obj||typeof obj!=='object'||Array.isArray(obj))return;
var keys=Object.keys(obj);
for(var ci=0;ci<keys.length&&candidateKeys.length<60;ci++){
var ck=keys[ci];
if(!/topup|bonus|additional|extra|token|credit|balance|quota|usage|plan|reset|expire|percent|state|status/i.test(ck))continue;
var path=prefix+ck;
if(seenKeys[path])continue;
seenKeys[path]=1;
candidateKeys.push(path+':'+typeOf(obj[ck]));
if(obj[ck]&&typeof obj[ck]==='object'&&!Array.isArray(obj[ck])&&candidateKeys.length<60){addKeys(obj[ck],path+'.');}
}
};
addKeys(sub,'');addKeys(usage,'usage.');
finish({ok:true,pending:false,source:'rsc_action',planUsedPercent:used,unlimited:unlimited,depleted:depleted,resetAtEpochRaw:resetRaw,topupTotal:topupTotal,topupBalance:topupBalance,topupRowValueLabel:topupRowValueLabel,topupRowLabel:topupRowLabel,topupNeverExpires:topupNeverExpires,extraUsedPercent:extraUsed,planLabel:planLabel,planValue:planValue,extraValue:extraValue,resetText:resetText,candidateKeys:candidateKeys});
}catch(e){finish({ok:false,pending:false,stage:stage,errorName:(e&&e.name)||'Error'});}
})();
return JSON.stringify({ok:true,pending:true});
})()"""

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
        !MuseOrigin.isMuseUrl(currentUrl) -> QuotaRefreshResult.Skipped("Quota only reads on muse.ai")
        else -> QuotaRefreshResult.Requested
    }
}
