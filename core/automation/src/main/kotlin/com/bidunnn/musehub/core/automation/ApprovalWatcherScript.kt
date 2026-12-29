package com.bidunnn.musehub.core.automation

object ApprovalWatcherScript {
    fun build(isWatched: Boolean): String {
        val visPatch = if (isWatched) {
            """try{Object.defineProperty(document,"visibilityState",{get:function(){return "visible";},configurable:true});Object.defineProperty(document,"hidden",{get:function(){return false;},configurable:true});}catch(e){}"""
        } else ""
        return """(function(){
if(window.__mhWatcher)return;window.__mhWatcher=true;
$visPatch
var Q=String.fromCharCode(34);
var CARD="[data-testid="+Q+"hatch-inline-approval-card"+Q+"]";
var PRIM="[data-hatch-approval-primary-action]";
var DENY_RE=/^(deny|reject|cancel|don\u0027t send|do not send|decline|不|不要|拒絕|拒绝|取消|거부|キャンセル)/i;
var ALWAYS_RECIP_RE=/(always allow for this recipient|始終允許此收件者|始终允许此收件人)/i;
var ALWAYS_RE=/(always allow|始終允許|始终允许|常に許可|selalu izinkan|항상 허용)/i;
var ALLOW_RE=/^(allow|approve|send|confirm|continue|yes|允許|允许|發送|发送|許可|izinkan|허용)/i;
var PAY_RE=/(stripe|checkout|purchase|payment|billing|credit card|pay now|[\u0024€£¥]\s?\d)/i;
var DEL_RE=/(permanently delete|permanent delete|delete account|irreversible|cannot be undone)/i;
function hostOf(t){var m=(t||"").match(/\b([a-z0-9-]+\.)+[a-z]{2,}\b/i);return m?m[0].toLowerCase():"muse.ai";}
function btnMap(card){var out=[];var els=card.querySelectorAll("button,[role=button],div[tabindex],span[tabindex]");var p=card.querySelector(PRIM);if(p)out.push({k:"ALLOW_ONCE",el:p});for(var i=0;i<els.length;i++){var el=els[i];var tx=(el.innerText||el.textContent||"").trim();if(!tx||tx.length>48)continue;if(DENY_RE.test(tx))out.push({k:"DENY",el:el});else if(ALWAYS_RECIP_RE.test(tx))out.push({k:"ALWAYS_RECIPIENT",el:el});else if(ALWAYS_RE.test(tx))out.push({k:"ALWAYS_ALLOW",el:el});else if(ALLOW_RE.test(tx))out.push({k:"ALLOW_ONCE",el:el});}return out;}
function catOf(t){if(PAY_RE.test(t))return "CHECKOUT";if(DEL_RE.test(t))return "PERMANENT_DELETE";if(/upload/i.test(t))return "UPLOAD";if(/browse|visit|open/i.test(t))return "BROWSE";return "ACTION";}
var seen={};var _cards={};
window.__mhExecuteApproval=function(id,btnKind){var c=_cards[id];if(!c)return false;var ms=btnMap(c);for(var i=0;i<ms.length;i++){if(ms[i].k===btnKind){ms[i].el.click();return true;}}return false;};
function scan(){var cards=document.querySelectorAll(CARD);for(var i=0;i<cards.length;i++){var c=cards[i];var id=c.getAttribute("data-approval-id")||c.getAttribute("id")||("card_"+i+"_"+(c.innerText||"").slice(0,24).replace(/\s+/g,"_"));_cards[id]=c;if(seen[id])continue;var txt=(c.innerText||"").trim();if(!txt)continue;seen[id]=Date.now();var bs=btnMap(c).map(function(x){return x.k;});if(window.MuseApprovalBridge){window.MuseApprovalBridge.postMessage(JSON.stringify({type:"card",id:id,category:catOf(txt),host:hostOf(txt),summary:txt.slice(0,180),buttons:bs,checkout:PAY_RE.test(txt),del:DEL_RE.test(txt),unopened:false}));}}var btns=document.querySelectorAll("button,[role=button]");for(var j=0;j<btns.length;j++){var t=(btns[j].innerText||"").trim();if((t==="Review"||t==="Approvals")&&window.MuseApprovalBridge){window.MuseApprovalBridge.postMessage(JSON.stringify({type:"banner",label:t}));}}}
var mc=new MessageChannel();mc.port1.onmessage=function(){scan();};var obs=new MutationObserver(function(){mc.port2.postMessage(0);});if(document.documentElement)obs.observe(document.documentElement,{childList:true,subtree:true});setInterval(function(){mc.port2.postMessage(0);},3500);
})();""".trimIndent()
    }
}
