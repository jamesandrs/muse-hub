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
var DENY_RE=/^(deny|reject|cancel|don\u0027t send|do not send|decline|tolak|batal|不|不要|拒絕|拒绝|取消|거부|キャンセル)/i;
var ALWAYS_RECIP_RE=/(always allow for this recipient|selalu izinkan penerima|始終允許此收件者|始终允许此收件人)/i;
var ALWAYS_RE=/(always allow|always send|always approve|selalu izinkan|始終允許|始终允许|常に許可|항상 허용)/i;
var ALLOW_RE=/^(allow|approve|send|confirm|continue|yes|izinkan|kirim|setuju|允許|允许|發送|发送|許可|허용)/i;
var BANNER_RE=/\b(Review|Needs review|Approvals|perlu ditinjau)\b/i;
var PAY_RE=/(stripe|checkout|purchase|payment|billing|credit card|pay now|[\u0024€£¥]\s?\d)/i;
var DEL_RE=/(permanently delete|permanent delete|delete account|irreversible|cannot be undone)/i;
function hostOf(t){var m=(t||"").match(/\b([a-z0-9-]+\.)+[a-z]{2,}\b/i);return m?m[0].toLowerCase():"muse.ai";}
function fireClick(el){try{el.scrollIntoView({block:"nearest"});}catch(e){}var ev=["pointerdown","mousedown","pointerup","mouseup"];for(var i=0;i<ev.length;i++){try{el.dispatchEvent(new MouseEvent(ev[i],{bubbles:true,cancelable:true,view:window}));}catch(e){}}try{el.click();}catch(e){}}
function btnMap(card){var out=[];var els=card.querySelectorAll("button,[role=button],div[tabindex],span[tabindex],div,span");var p=card.querySelector(PRIM);if(p)out.push({k:"ALLOW_ONCE",el:p});for(var i=0;i<els.length;i++){var el=els[i];var tag=el.tagName;if((tag==="DIV"||tag==="SPAN")&&el.children.length>2)continue;if(tag==="DIV"||tag==="SPAN"){var cs=null;try{cs=window.getComputedStyle(el);}catch(e){}if(!el.hasAttribute("tabindex")&&el.getAttribute("role")!=="button"&&(!cs||cs.cursor!=="pointer"))continue;}var tx=((el.innerText||el.textContent||el.getAttribute("aria-label")||"")).trim();if(!tx||tx.length>48)continue;if(DENY_RE.test(tx))out.push({k:"DENY",el:el});else if(ALWAYS_RECIP_RE.test(tx))out.push({k:"ALWAYS_RECIPIENT",el:el});else if(ALWAYS_RE.test(tx))out.push({k:"ALWAYS_ALLOW",el:el});else if(ALLOW_RE.test(tx))out.push({k:"ALLOW_ONCE",el:el});}return out;}
function catOf(t){if(PAY_RE.test(t))return "CHECKOUT";if(DEL_RE.test(t))return "PERMANENT_DELETE";if(/upload|unggah/i.test(t))return "UPLOAD";if(/browse|visit|open/i.test(t))return "BROWSE";return "ACTION";}
var seen={};var _cards={};
window.__mhExecuteApproval=function(id,btnKind){var c=_cards[id];if(!c||!c.isConnected){scan();c=_cards[id];}if(!c)return false;var ms=btnMap(c);var pick=null;for(var i=0;i<ms.length;i++){if(ms[i].k===btnKind){pick=ms[i].el;break;}}if(!pick&&btnKind!=="DENY"){for(var j=0;j<ms.length;j++){if(ms[j].k==="ALLOW_ONCE"||ms[j].k==="ALWAYS_ALLOW"){pick=ms[j].el;break;}}}if(!pick)return false;fireClick(pick);setTimeout(function(){if(c.isConnected&&pick.isConnected){try{fireClick(pick);}catch(e){}}},350);return true;};
window.__mhRescan=function(){seen={};scan();};
window.__mhExpandBanner=function(label){var bs=document.querySelectorAll("button,[role=button]");for(var i=0;i<bs.length;i++){var t=((bs[i].innerText||bs[i].textContent||"")).trim();if(t&&t.length<=36&&(t===label||BANNER_RE.test(t))){fireClick(bs[i]);return true;}}return false;};
function scan(){var cards=document.querySelectorAll(CARD);for(var i=0;i<cards.length;i++){var c=cards[i];var id=c.getAttribute("data-approval-id")||c.getAttribute("id")||("card_"+i+"_"+(c.innerText||"").slice(0,24).replace(/\s+/g,"_"));_cards[id]=c;if(seen[id])continue;var txt=(c.innerText||"").trim();if(!txt)continue;seen[id]=Date.now();var bs=btnMap(c).map(function(x){return x.k;});if(window.MuseApprovalBridge){window.MuseApprovalBridge.postMessage(JSON.stringify({type:"card",id:id,category:catOf(txt),host:hostOf(txt),summary:txt.slice(0,180),buttons:bs,checkout:PAY_RE.test(txt),del:DEL_RE.test(txt),unopened:false}));}}var btns=document.querySelectorAll("button,[role=button]");for(var j=0;j<btns.length;j++){var t=((btns[j].innerText||"")).trim();if(t&&t.length<=36&&BANNER_RE.test(t)&&window.MuseApprovalBridge){window.MuseApprovalBridge.postMessage(JSON.stringify({type:"banner",label:t}));}}}
var mc=new MessageChannel();mc.port1.onmessage=function(){scan();};var obs=new MutationObserver(function(){mc.port2.postMessage(0);});if(document.documentElement)obs.observe(document.documentElement,{childList:true,subtree:true});setInterval(function(){mc.port2.postMessage(0);},2000);
})();""".trimIndent()
    }
}
